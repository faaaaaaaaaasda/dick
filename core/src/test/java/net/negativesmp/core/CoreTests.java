package net.negativesmp.core;

import java.util.*;

public final class CoreTests {
    static int passed, failed;
    static void check(boolean c, String name) { if (c) passed++; else { failed++; System.out.println("FAIL: " + name); } }
    static void eq(Object actual, Object expected, String name) { check(Objects.equals(actual, expected), name + " (expected " + expected + ", got " + actual + ")"); }

    static long[] t = {0};
    static ManaService svc(ManaConfig c) { return new ManaService(c, new WeaponLedger(() -> t[0]), () -> t[0]); }
    static ManaConfig loose() { ManaConfig c = new ManaConfig(); c.pairCooldownMs = 0; c.maxGainsPerWindow = 1000; c.minVictimAliveMs = 0; return c; }
    static PlayerProfile player() { return new PlayerProfile(UUID.randomUUID()); }
    static PlayerProfile withOrigin(ManaService s, String o) { PlayerProfile p = player(); s.setOrigin(p, o); return p; }
    static KillResult kill(ManaService s, PlayerProfile k, PlayerProfile v) { return s.recordKill(k, v, false, 999_999); }
    static long count(List<ManaEvent> ev, ManaEvent.Type ty) { return ev.stream().filter(e -> e.type() == ty).count(); }

    public static void main(String[] args) {
        json(); manaShield(); manaBounds(); permanentUnlocks(); weaponOnce(); antiFarm(); adminOps(); persistence(); audit(); cooldowns(); config();
        System.out.println(passed + " checks passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void json() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", "Quote \" and \\ and \n newline \u00e9");
        m.put("n", 3); m.put("d", 2.5); m.put("b", true); m.put("nil", null);
        m.put("list", List.of(1, 2, Map.of("k", "v")));
        m.put("empty", new LinkedHashMap<>());
        Object back = net.negativesmp.core.origin.Json.parse(net.negativesmp.core.origin.Json.write(m));
        Map<?, ?> r = (Map<?, ?>) back;
        eq(r.get("name"), m.get("name"), "json string round-trip with escapes");
        eq(((Number) r.get("n")).intValue(), 3, "json int"); eq(((Number) r.get("d")).doubleValue(), 2.5, "json double");
        eq(r.get("b"), true, "json bool"); eq(r.containsKey("nil"), true, "json null kept"); eq(((List<?>) r.get("list")).size(), 3, "json list");
        PlayerProfile p = player(); ManaService s = svc(loose()); s.setOrigin(p, "fire"); s.setMana(p, 6);
        PlayerProfile q = PlayerProfile.fromMap((Map<String, ?>) net.negativesmp.core.origin.Json.parse(net.negativesmp.core.origin.Json.write(p.toMap())));
        eq(q.mana(), 6, "profile survives JSON text"); eq(q.unlockedSlots("fire").size(), 6, "unlocks survive JSON text");
    }

    static void manaShield() {
        ManaService s = svc(loose());
        PlayerProfile k = player(), v = player(); v.setMana(5);
        KillResult r = s.recordKill(k, v, false, 999_999, true);
        eq(r.counted(), true, "shielded kill still counts for the killer");
        eq(k.mana(), 1, "killer still gains mana");
        eq(v.mana(), 5, "mana crystal prevents the victim's loss");
        eq(count(r.events(), ManaEvent.Type.MANA_SHIELDED), 1L, "shield event emitted so the crystal can be consumed");
        PlayerProfile v2 = player(); v2.setMana(5);
        s.recordKill(player(), v2, false, 999_999, false);
        eq(v2.mana(), 4, "without a crystal the loss applies");
        PlayerProfile v3 = player();
        eq(count(s.recordKill(player(), v3, false, 999_999, true).events(), ManaEvent.Type.MANA_SHIELDED), 0L, "no crystal is used when the victim has no mana to lose");
        ManaConfig strict = loose(); strict.symmetricAntiFarm = true; strict.blockSameIp = true; ManaService s2 = svc(strict);
        PlayerProfile v4 = player(); v4.setMana(3);
        eq(count(s2.recordKill(player(), v4, true, 999_999, true).events(), ManaEvent.Type.MANA_SHIELDED), 0L, "no crystal is used when the kill does not count");
    }

    static void manaBounds() {
        t[0] = 0; ManaService s = svc(loose());
        PlayerProfile a = withOrigin(s, "shadow");
        for (int i = 0; i < 15; i++) kill(s, a, player());
        eq(a.mana(), 10, "mana caps at 10");
        PlayerProfile v = player();
        kill(s, a, v);
        eq(v.mana(), 0, "mana never goes below 0");
        PlayerProfile b = player();
        for (int i = 0; i < 3; i++) kill(s, b, player());
        for (int i = 0; i < 5; i++) kill(s, player(), b);
        eq(b.mana(), 0, "repeated deaths floor at 0");
        eq(a.kills(), 16, "kill stat counts");
        eq(a.streak(), 16, "streak builds");
        eq(b.streak(), 0, "death resets streak");
    }

    static void permanentUnlocks() {
        ManaService s = svc(loose());
        PlayerProfile a = withOrigin(s, "fire");
        for (int i = 0; i < 3; i++) kill(s, a, player());
        eq(a.unlockedSlots("fire"), Set.of(1, 2, 3), "mana 3 unlocks slots 1-3");
        for (int i = 0; i < 5; i++) kill(s, player(), a);
        eq(a.mana(), 0, "mana dropped to 0");
        eq(a.unlockedSlots("fire"), Set.of(1, 2, 3), "unlocks survive losing mana");
        PlayerProfile noOrigin = player();
        kill(s, noOrigin, player());
        eq(noOrigin.mana(), 1, "mana accrues without an Origin");
        eq(noOrigin.unlockedSlots("fire").size(), 0, "no unlocks without an Origin");
        List<ManaEvent> ev = s.setOrigin(noOrigin, "ice");
        eq(count(ev, ManaEvent.Type.ABILITY_UNLOCKED), 1L, "assigning an Origin syncs unlocks to current mana");
    }

    static void weaponOnce() {
        ManaService s = svc(loose());
        PlayerProfile a = withOrigin(s, "void");
        List<ManaEvent> all = new ArrayList<>();
        for (int i = 0; i < 10; i++) all.addAll(kill(s, a, player()).events());
        eq(count(all, ManaEvent.Type.WEAPON_GRANTED), 1L, "weapon granted at 10/10");
        eq(count(all, ManaEvent.Type.MANA_MAX), 1L, "max-mana notification fires");
        for (int i = 0; i < 4; i++) kill(s, player(), a);
        List<ManaEvent> again = new ArrayList<>();
        for (int i = 0; i < 4; i++) again.addAll(kill(s, a, player()).events());
        eq(a.mana(), 10, "back at 10");
        eq(count(again, ManaEvent.Type.WEAPON_GRANTED), 0L, "weapon is not re-issued after regaining 10");
    }

    static void antiFarm() {
        ManaConfig c = new ManaConfig(); c.maxGainsPerWindow = 3; c.minVictimAliveMs = 60_000;
        t[0] = 0; ManaService s = svc(c);
        PlayerProfile a = withOrigin(s, "x"), b = player();
        b.setMana(5);
        eq(s.recordKill(a, b, false, 120_000).reason(), KillResult.Reason.COUNTED, "first kill counts");
        t[0] = 60_000;
        KillResult r = s.recordKill(a, b, false, 120_000);
        eq(r.reason(), KillResult.Reason.PAIR_COOLDOWN, "same pair blocked inside cooldown");
        eq(a.mana(), 1, "blocked kill gives no mana");
        eq(b.mana(), 4, "blocked kill (symmetric) costs victim nothing");
        t[0] = 31 * 60_000L;
        eq(s.recordKill(a, b, false, 120_000).reason(), KillResult.Reason.COUNTED, "pair counts again after cooldown");
        eq(s.recordKill(a, player(), true, 120_000).reason(), KillResult.Reason.SAME_IP, "same IP blocked");
        eq(s.recordKill(a, player(), false, 10_000).reason(), KillResult.Reason.SPAWN_KILL, "spawn kill blocked");
        eq(s.recordKill(a, player(), false, 120_000).reason(), KillResult.Reason.COUNTED, "third gain in window counts");
        eq(s.recordKill(a, player(), false, 120_000).reason(), KillResult.Reason.RATE_LIMIT, "fourth gain in window rate-limited");
        t[0] += 61 * 60_000L;
        eq(s.recordKill(a, player(), false, 120_000).reason(), KillResult.Reason.COUNTED, "rate limit clears after window");
        eq(s.recordKill(a, a, false, 999_999).reason(), KillResult.Reason.SELF, "self kill ignored");

        ManaConfig c2 = loose(); c2.victimMustHaveMana = true; ManaService s2 = svc(c2);
        eq(kill(s2, player(), player()).reason(), KillResult.Reason.VICTIM_NO_MANA, "0-mana victim does not feed killer when enabled");

        ManaConfig c3 = loose(); c3.symmetricAntiFarm = false; c3.blockSameIp = true; ManaService s3 = svc(c3);
        PlayerProfile v = player(); v.setMana(4);
        s3.recordKill(player(), v, true, 999_999);
        eq(v.mana(), 3, "non-symmetric mode still costs victim");
    }

    static void adminOps() {
        ManaService s = svc(loose());
        PlayerProfile p = withOrigin(s, "storm");
        s.setMana(p, 7);
        eq(p.unlockedSlots("storm").size(), 7, "set 7 unlocks 7");
        s.setMana(p, 3);
        eq(p.unlockedSlots("storm").size(), 7, "set lower keeps unlocks");
        s.resetAbilities(p);
        eq(p.unlockedSlots("storm").size(), 0, "ability reset clears");
        s.giveMana(p, 1);
        eq(p.unlockedSlots("storm"), Set.of(1, 2, 3, 4), "next gain re-syncs to current mana (4)");
        s.giveAllAbilities(p);
        eq(p.unlockedSlots("storm").size(), 10, "giveall unlocks all 10");
        eq(s.lockAbility(p, 5), true, "lock slot 5");
        eq(p.isUnlocked("storm", 5), false, "slot 5 locked");
        eq(s.unlockAbility(p, 5), true, "unlock slot 5");
        s.setMana(p, 99);
        eq(p.mana(), 10, "set clamps to max");
        eq(count(s.resetMana(p), ManaEvent.Type.MANA_LOST), 1L, "reset mana drops to 0");
        eq(p.mana(), 0, "mana reset to 0");
        try { s.unlockAbility(p, 11); check(false, "slot 11 rejected"); } catch (IllegalArgumentException e) { check(e.getMessage().contains("between 1 and 10"), "slot error message"); }
        try { s.giveMana(p, 0); check(false, "zero amount rejected"); } catch (IllegalArgumentException e) { check(true, "zero amount rejected"); }
        try { s.unlockAbility(player(), 1); check(false, "no-origin unlock rejected"); } catch (IllegalStateException e) { check(e.getMessage().contains("no Origin"), "no-origin message"); }

        WeaponLedger ledger = new WeaponLedger(() -> t[0]);
        ManaService s2 = new ManaService(loose(), ledger, () -> t[0]);
        PlayerProfile q = player(); s2.setOrigin(q, "blood");
        String serial = s2.setMana(q, 10).stream().filter(e -> e.type() == ManaEvent.Type.WEAPON_GRANTED).findFirst().orElseThrow().detail();
        eq(ledger.validate(serial, q.id(), "blood"), WeaponLedger.Status.VALID, "granted weapon is valid");
        String fresh = ledger.reissue(q, "blood");
        eq(ledger.validate(serial, q.id(), "blood"), WeaponLedger.Status.REVOKED, "reissue revokes the old weapon");
        eq(ledger.validate(fresh, q.id(), "blood"), WeaponLedger.Status.VALID, "reissued weapon valid");
        eq(ledger.validate(fresh, q.id(), "ice"), WeaponLedger.Status.WRONG_ORIGIN, "weapon unusable under another Origin");
        eq(ledger.validate(fresh, UUID.randomUUID(), "blood"), WeaponLedger.Status.WRONG_OWNER, "weapon unusable by another player");
        eq(ledger.validate("forged", q.id(), "blood"), WeaponLedger.Status.UNKNOWN, "forged serial rejected");
        s2.setMana(q, 10);
        s2.resetWeapons(q);
        eq(q.weaponsIssued().isEmpty(), true, "resetWeapons clears once-only flags");
        eq(ledger.activeFor(q.id()).size(), 0, "resetWeapons revokes live weapons");
        s2.setOrigin(q, "blood");
        eq(ledger.activeFor(q.id()).size(), 1, "weapon can be earned again after resetWeapons");
        s2.resetOrigin(q);
        eq(ledger.validate(fresh, q.id(), "blood"), WeaponLedger.Status.REVOKED, "origin reset revokes weapon");
        eq(q.weaponIssuedFor("blood"), false, "origin reset clears weapon flag");
        eq(q.origin(), null, "origin reset clears origin");
    }

    static void persistence() {
        ManaService s = svc(loose());
        PlayerProfile p = withOrigin(s, "light");
        for (int i = 0; i < 10; i++) kill(s, p, player());
        kill(s, player(), p);
        PlayerProfile r = PlayerProfile.fromMap(p.toMap());
        eq(r.mana(), p.mana(), "mana round-trips");
        eq(r.origin(), "light", "origin round-trips");
        eq(r.unlockedSlots("light"), p.unlockedSlots("light"), "unlocks round-trip");
        eq(r.weaponIssuedFor("light"), true, "weapon flag round-trips");
        eq(r.rankedKills(), p.rankedKills(), "stats round-trip");
        eq(r.bestStreak(), p.bestStreak(), "best streak round-trips");

        WeaponLedger a = new WeaponLedger(() -> 5);
        String serial = a.issue(p, "other").orElseThrow();
        WeaponLedger b = new WeaponLedger(() -> 5);
        b.restore(a.snapshot());
        eq(b.validate(serial, p.id(), "other"), WeaponLedger.Status.VALID, "ledger round-trips");
    }

    static void audit() {
        WeaponLedger l = new WeaponLedger(() -> 0);
        PlayerProfile p = player(), other = player();
        String revokedSerial = l.issue(p, "ice").orElseThrow();
        String liveSerial = l.reissue(p, "ice");
        List<WeaponLedger.Sighting> found = List.of(
            new WeaponLedger.Sighting(liveSerial, null, null, "chest", false),
            new WeaponLedger.Sighting(revokedSerial, null, null, "chest A", false),
            new WeaponLedger.Sighting(revokedSerial, p.id(), "ice", "inventory", true),
            new WeaponLedger.Sighting(revokedSerial, null, null, "dropped item", false),
            new WeaponLedger.Sighting("forged", null, null, "chest B", false),
            new WeaponLedger.Sighting(liveSerial, other.id(), "ice", "thief inventory", false));
        // the first serial is revoked by the reissue above; liveSerial is the current weapon.
        List<WeaponLedger.Sighting> kill = l.audit(found);
        long destroyedLive = kill.stream().filter(x -> x.serial().equals(liveSerial)).count();
        check(kill.stream().filter(x -> x.serial().equals(revokedSerial)).count() == 3, "revoked serial: all 3 copies destroyed");
        check(kill.stream().anyMatch(x -> x.serial().equals("forged")), "forged serial destroyed");
        check(kill.stream().anyMatch(x -> x.where().equals("thief inventory")), "weapon held by non-owner destroyed");
        eq(destroyedLive, 1L, "only the non-owner copy of the live weapon is destroyed here");

        WeaponLedger l2 = new WeaponLedger(() -> 0);
        PlayerProfile q = player();
        String s2 = l2.issue(q, "ice").orElseThrow();
        List<WeaponLedger.Sighting> dupes = List.of(
            new WeaponLedger.Sighting(s2, null, null, "chest", false),
            new WeaponLedger.Sighting(s2, q.id(), "ice", "inventory", true),
            new WeaponLedger.Sighting(s2, null, null, "ender chest", false));
        List<WeaponLedger.Sighting> d = l2.audit(dupes);
        eq(d.size(), 2, "duplicated serial: two extra copies destroyed");
        check(d.stream().noneMatch(x -> x.where().equals("inventory")), "the copy in the owner's inventory is the one kept");
    }

    static void cooldowns() {
        t[0] = 0; CooldownTracker c = new CooldownTracker(() -> t[0]);
        UUID id = UUID.randomUUID();
        check(c.tryUse(id, "dash", 5000), "first use allowed");
        check(!c.tryUse(id, "dash", 5000), "second use blocked");
        eq(c.remainingMs(id, "dash"), 5000L, "remaining reported");
        check(c.ready(id, "other"), "keys independent");
        t[0] = 5000;
        check(c.ready(id, "dash"), "ready after expiry");
    }

    static void config() {
        ManaConfig c = ManaConfig.fromMap(Map.of("unlock-at", List.of(1, 1, 2, 3, 4, 5, 6, 7, 8, 9), "pair-cooldown-seconds", 10, "block-same-ip", false));
        eq(c.pairCooldownMs, 10_000L, "seconds parsed to ms");
        eq(c.blockSameIp, false, "bool parsed");
        eq(c.unlockAt[1], 1, "custom unlock table parsed");
        ManaConfig nested = ManaConfig.fromMap(Map.of("anti-farm", Map.of("max-gains-per-window", 2, "min-victim-alive-seconds", 5)));
        eq(nested.maxGainsPerWindow, 2, "nested anti-farm section parsed");
        eq(nested.minVictimAliveMs, 5000L, "nested anti-farm seconds parsed");
        try { ManaConfig.fromMap(Map.of("unlock-at", List.of(1, 2, 3))); check(false, "short table rejected"); } catch (IllegalArgumentException e) { check(e.getMessage().contains("exactly 10"), "short table message"); }
        try { ManaConfig.fromMap(Map.of("unlock-at", List.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 20))); check(false, "out of range rejected"); } catch (IllegalArgumentException e) { check(e.getMessage().contains("between"), "out-of-range message"); }
        try { ManaConfig.fromMap(Map.of("unlock-at", List.of(1, 2, 3, 4, 5, 6, 7, 8, 7, 9))); check(false, "decreasing rejected"); } catch (IllegalArgumentException e) { check(e.getMessage().contains("must not decrease"), "decreasing message"); }
        try { ManaConfig.fromMap(Map.of("max", 0)); check(false, "bad max rejected"); } catch (IllegalArgumentException e) { check(true, "bad max rejected"); }
    }
}
