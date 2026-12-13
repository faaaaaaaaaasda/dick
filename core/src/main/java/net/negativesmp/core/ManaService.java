package net.negativesmp.core;

import java.util.*;
import java.util.function.LongSupplier;

/**
 * Mana rules. Mana is never spent by using abilities: it only moves on kills/deaths (or admin commands)
 * and, when it rises, permanently unlocks ability slots for the player's current Origin and issues the weapon.
 */
public final class ManaService {
    public static final int SLOTS = 10;

    private final ManaConfig cfg;
    private final WeaponLedger ledger;
    private final LongSupplier clock;
    private final Map<String, Long> pairLast = new HashMap<>();
    private final Map<UUID, ArrayDeque<Long>> gains = new HashMap<>();

    public ManaService(ManaConfig cfg, WeaponLedger ledger, LongSupplier clock) {
        cfg.validate();
        this.cfg = cfg;
        this.ledger = ledger;
        this.clock = clock;
    }

    public ManaConfig config() { return cfg; }

    // ---------------------------------------------------------------- PvP

    public synchronized KillResult recordKill(PlayerProfile killer, PlayerProfile victim, boolean sameIp, long victimAliveMs) {
        return recordKill(killer, victim, sameIp, victimAliveMs, false);
    }

    /**
     * victimShielded means the victim carries a Mana Crystal. If a counted kill would cost them mana, the loss is
     * skipped and a MANA_SHIELDED event is emitted so the plugin can consume the crystal. The killer's gain is unchanged.
     */
    public synchronized KillResult recordKill(PlayerProfile killer, PlayerProfile victim, boolean sameIp, long victimAliveMs, boolean victimShielded) {
        List<ManaEvent> ev = new ArrayList<>();
        if (killer.id().equals(victim.id())) return new KillResult(false, KillResult.Reason.SELF, ev);
        long now = clock.getAsLong();
        KillResult.Reason reason = check(killer, victim, sameIp, victimAliveMs, now);
        victim.recordDeath();
        killer.recordKill();
        if (reason != KillResult.Reason.COUNTED) {
            if (!cfg.symmetricAntiFarm) lose(victim, cfg.deathLoss, ev);
            return new KillResult(false, reason, ev);
        }
        pairLast.put(killer.id() + ">" + victim.id(), now);
        gains.computeIfAbsent(killer.id(), k -> new ArrayDeque<>()).addLast(now);
        killer.recordRankedKill();
        gain(killer, cfg.killGain, ev);
        if (victimShielded && cfg.deathLoss > 0 && victim.mana() > cfg.min) ev.add(new ManaEvent(victim.id(), ManaEvent.Type.MANA_SHIELDED, victim.mana(), ""));
        else lose(victim, cfg.deathLoss, ev);
        return new KillResult(true, KillResult.Reason.COUNTED, ev);
    }

    private KillResult.Reason check(PlayerProfile killer, PlayerProfile victim, boolean sameIp, long victimAliveMs, long now) {
        if (sameIp && cfg.blockSameIp) return KillResult.Reason.SAME_IP;
        if (victimAliveMs < cfg.minVictimAliveMs) return KillResult.Reason.SPAWN_KILL;
        if (cfg.victimMustHaveMana && victim.mana() <= cfg.min) return KillResult.Reason.VICTIM_NO_MANA;
        Long last = pairLast.get(killer.id() + ">" + victim.id());
        if (last != null && now - last < cfg.pairCooldownMs) return KillResult.Reason.PAIR_COOLDOWN;
        ArrayDeque<Long> q = gains.get(killer.id());
        if (q != null) {
            while (!q.isEmpty() && now - q.peekFirst() >= cfg.gainWindowMs) q.removeFirst();
            if (q.size() >= cfg.maxGainsPerWindow) return KillResult.Reason.RATE_LIMIT;
        }
        return KillResult.Reason.COUNTED;
    }

    // ---------------------------------------------------------------- admin: mana

    public synchronized List<ManaEvent> giveMana(PlayerProfile p, int amount) {
        requirePositive(amount);
        List<ManaEvent> ev = new ArrayList<>();
        gain(p, amount, ev);
        return ev;
    }

    public synchronized List<ManaEvent> removeMana(PlayerProfile p, int amount) {
        requirePositive(amount);
        List<ManaEvent> ev = new ArrayList<>();
        lose(p, amount, ev);
        return ev;
    }

    /** Sets mana (clamped to min..max). Raising it unlocks as a normal gain would; lowering never re-locks anything. */
    public synchronized List<ManaEvent> setMana(PlayerProfile p, int target) {
        int t = Math.max(cfg.min, Math.min(cfg.max, target));
        List<ManaEvent> ev = new ArrayList<>();
        if (t > p.mana()) gain(p, t - p.mana(), ev);
        else if (t < p.mana()) lose(p, p.mana() - t, ev);
        return ev;
    }

    public synchronized List<ManaEvent> resetMana(PlayerProfile p) { return setMana(p, cfg.min); }

    // ---------------------------------------------------------------- admin: origins

    public synchronized List<ManaEvent> setOrigin(PlayerProfile p, String originId) {
        if (originId == null || originId.isBlank()) throw new IllegalArgumentException("Origin id cannot be blank");
        p.setOrigin(originId);
        List<ManaEvent> ev = new ArrayList<>();
        progress(p, ev);
        return ev;
    }

    /** Clears the active Origin but keeps everything the player earned for it. */
    public synchronized void removeOrigin(PlayerProfile p) { p.setOrigin(null); }

    /** Clears the Origin AND what was earned for it: unlocks, weapon flag, and any live weapon is revoked. */
    public synchronized void resetOrigin(PlayerProfile p) {
        String o = p.origin();
        if (o == null) return;
        p.clearUnlocks(o);
        p.clearWeaponIssued(o);
        ledger.revoke(p.id(), o);
        p.setOrigin(null);
    }

    /** Admin: revokes every weapon the player owns and clears the once-only flags so weapons can be earned again. */
    public synchronized void resetWeapons(PlayerProfile p) {
        ledger.revokeAll(p.id());
        p.clearAllWeaponIssued();
    }

    // ---------------------------------------------------------------- admin: abilities

    public synchronized boolean unlockAbility(PlayerProfile p, int slot) {
        checkSlot(slot);
        return p.unlock(requireOrigin(p), slot);
    }

    public synchronized boolean lockAbility(PlayerProfile p, int slot) {
        checkSlot(slot);
        return p.lock(requireOrigin(p), slot);
    }

    public synchronized void resetAbilities(PlayerProfile p) { p.clearUnlocks(requireOrigin(p)); }

    public synchronized void giveAllAbilities(PlayerProfile p) {
        String o = requireOrigin(p);
        for (int s = 1; s <= SLOTS; s++) p.unlock(o, s);
    }

    // ---------------------------------------------------------------- internals

    private void gain(PlayerProfile p, int amount, List<ManaEvent> ev) {
        int before = p.mana();
        int after = Math.min(cfg.max, before + amount);
        if (after == before) return;
        p.setMana(after);
        ev.add(new ManaEvent(p.id(), ManaEvent.Type.MANA_GAINED, after, "+" + (after - before)));
        if (after == cfg.max) ev.add(new ManaEvent(p.id(), ManaEvent.Type.MANA_MAX, after, ""));
        progress(p, ev);
    }

    private void lose(PlayerProfile p, int amount, List<ManaEvent> ev) {
        int before = p.mana();
        int after = Math.max(cfg.min, before - amount);
        if (after == before) return;
        p.setMana(after);
        ev.add(new ManaEvent(p.id(), ManaEvent.Type.MANA_LOST, after, "-" + (before - after)));
    }

    /** Called only when mana rises or an Origin is assigned, so a drop in mana never takes anything away. */
    private void progress(PlayerProfile p, List<ManaEvent> ev) {
        String o = p.origin();
        if (o == null) return;
        for (int slot = 1; slot <= SLOTS; slot++) {
            if (p.mana() >= cfg.unlockAt[slot - 1] && p.unlock(o, slot)) {
                ev.add(new ManaEvent(p.id(), ManaEvent.Type.ABILITY_UNLOCKED, slot, o));
            }
        }
        if (p.mana() >= cfg.weaponMana) {
            ledger.issue(p, o).ifPresent(serial -> ev.add(new ManaEvent(p.id(), ManaEvent.Type.WEAPON_GRANTED, 0, serial)));
        }
    }

    private static String requireOrigin(PlayerProfile p) {
        if (p.origin() == null) throw new IllegalStateException("That player has no Origin yet. Assign one first with /negative origin set.");
        return p.origin();
    }

    private static void checkSlot(int s) {
        if (s < 1 || s > SLOTS) throw new IllegalArgumentException("Ability slot must be between 1 and " + SLOTS + " (got " + s + ")");
    }

    private static void requirePositive(int n) {
        if (n < 1) throw new IllegalArgumentException("Amount must be at least 1 (got " + n + ")");
    }
}
