package net.negativesmp.core;

import java.util.Collection;
import java.util.Map;

/** Tunable rules for mana, ability unlocking and anti-farming. Loaded from config.yml by the plugin layer. */
public final class ManaConfig {
    public int min = 0;
    public int max = 10;
    public int killGain = 1;
    public int deathLoss = 1;
    /** Mana at which the exclusive weapon is issued (once per player per Origin). */
    public int weaponMana = 10;
    /** unlockAt[i] = mana needed to unlock ability slot i+1. Always exactly 10 entries. */
    public int[] unlockAt = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10};
    /** After a counted kill, the same killer->victim pair cannot count again for this long. */
    public long pairCooldownMs = 30L * 60_000L;
    /** A killer may gain mana at most maxGainsPerWindow times per gainWindowMs. */
    public int maxGainsPerWindow = 6;
    public long gainWindowMs = 60L * 60_000L;
    /** Victim must have been alive this long (since spawn/respawn/login) or the kill does not count. */
    public long minVictimAliveMs = 60_000L;
    public boolean blockSameIp = true;
    public boolean victimMustHaveMana = false;
    /** If true, a kill that does not count also costs the victim nothing. */
    public boolean symmetricAntiFarm = true;

    public void validate() {
        if (min < 0 || max <= min) {
            throw new IllegalArgumentException("mana.min must be >= 0 and mana.max must be greater than min (got min=" + min + ", max=" + max + ")");
        }
        if (killGain < 1) throw new IllegalArgumentException("mana.kill-gain must be at least 1 (got " + killGain + ")");
        if (deathLoss < 0) throw new IllegalArgumentException("mana.death-loss cannot be negative (got " + deathLoss + ")");
        if (weaponMana < min || weaponMana > max) {
            throw new IllegalArgumentException("mana.weapon-mana must be between min and max (got " + weaponMana + ")");
        }
        if (unlockAt == null || unlockAt.length != ManaService.SLOTS) {
            throw new IllegalArgumentException("mana.unlock-at must list exactly " + ManaService.SLOTS + " values, one per ability slot");
        }
        int prev = min;
        for (int i = 0; i < unlockAt.length; i++) {
            int t = unlockAt[i];
            if (t < min || t > max) {
                throw new IllegalArgumentException("mana.unlock-at slot " + (i + 1) + " is " + t + " but must be between " + min + " and " + max);
            }
            if (t < prev) {
                throw new IllegalArgumentException("mana.unlock-at must not decrease (slot " + (i + 1) + " is " + t + ", previous was " + prev + ")");
            }
            prev = t;
        }
        if (maxGainsPerWindow < 1) throw new IllegalArgumentException("anti-farm.max-gains-per-window must be at least 1");
        if (pairCooldownMs < 0 || gainWindowMs < 0 || minVictimAliveMs < 0) {
            throw new IllegalArgumentException("anti-farm durations cannot be negative");
        }
    }

    public static ManaConfig fromMap(Map<String, ?> raw) {
        Map<String, Object> m = new java.util.HashMap<>(raw);
        if (raw.get("anti-farm") instanceof Map<?, ?> nested) {
            for (Map.Entry<?, ?> e : nested.entrySet()) m.put(String.valueOf(e.getKey()), e.getValue());
        }
        ManaConfig c = new ManaConfig();
        c.min = intOf(m, "min", c.min);
        c.max = intOf(m, "max", c.max);
        c.killGain = intOf(m, "kill-gain", c.killGain);
        c.deathLoss = intOf(m, "death-loss", c.deathLoss);
        c.weaponMana = intOf(m, "weapon-mana", c.weaponMana);
        Object ua = m.get("unlock-at");
        if (ua instanceof Collection<?> col) {
            int[] arr = new int[col.size()];
            int i = 0;
            for (Object o : col) {
                if (!(o instanceof Number n)) {
                    throw new IllegalArgumentException("mana.unlock-at must contain only whole numbers (found '" + o + "')");
                }
                arr[i++] = n.intValue();
            }
            c.unlockAt = arr;
        }
        c.pairCooldownMs = msOf(m, "pair-cooldown-seconds", c.pairCooldownMs);
        c.gainWindowMs = msOf(m, "gain-window-seconds", c.gainWindowMs);
        c.minVictimAliveMs = msOf(m, "min-victim-alive-seconds", c.minVictimAliveMs);
        c.maxGainsPerWindow = intOf(m, "max-gains-per-window", c.maxGainsPerWindow);
        c.blockSameIp = boolOf(m, "block-same-ip", c.blockSameIp);
        c.victimMustHaveMana = boolOf(m, "victim-must-have-mana", c.victimMustHaveMana);
        c.symmetricAntiFarm = boolOf(m, "symmetric-anti-farm", c.symmetricAntiFarm);
        c.validate();
        return c;
    }

    private static int intOf(Map<String, ?> m, String k, int d) { Object o = m.get(k); return o instanceof Number n ? n.intValue() : d; }
    private static long msOf(Map<String, ?> m, String k, long d) { Object o = m.get(k); return o instanceof Number n ? n.longValue() * 1000L : d; }
    private static boolean boolOf(Map<String, ?> m, String k, boolean d) { Object o = m.get(k); return o instanceof Boolean b ? b : d; }
}
