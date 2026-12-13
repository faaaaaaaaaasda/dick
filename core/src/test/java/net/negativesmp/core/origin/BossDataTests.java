package net.negativesmp.core.origin;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;

public final class BossDataTests {
    static int passed, failed;
    static void check(boolean c, String n) { if (c) passed++; else { failed++; System.out.println("FAIL: " + n); } }
    static void eq(Object a, Object b, String n) { check(Objects.equals(a, b), n + " (expected " + b + ", got " + a + ")"); }
    @SuppressWarnings("unchecked") static Map<String, Object> m(Object o) { return (Map<String, Object>) o; }
    @SuppressWarnings("unchecked") static List<Object> l(Object o) { return (List<Object>) o; }

    static List<OriginDef> origins() {
        List<String> pr = new ArrayList<>();
        List<OriginDef> o = OriginLoader.loadDirectory(Path.of("core/src/main/resources/origins"), pr);
        if (!pr.isEmpty()) throw new IllegalStateException(pr.toString());
        return o;
    }

    static List<String> mutate(Consumer<List<Object>> change) throws Exception {
        Object root = Json.parse(Files.readString(Path.of("core/src/main/resources/bosses/bosses.json")));
        change.accept(l(root));
        List<String> pr = new ArrayList<>();
        List<BossDef> b = BossLoader.parse(root, "bosses.json", pr);
        pr.addAll(BossValidator.validateAll(b, origins()));
        return pr;
    }

    static boolean has(List<String> pr, String s) { return pr.stream().anyMatch(x -> x.contains(s)); }
    static Map<String, Object> ability(List<Object> bosses, int boss, int idx) { return m(l(m(bosses.get(boss)).get("abilities")).get(idx)); }

    public static void main(String[] args) throws Exception {
        List<String> pr = new ArrayList<>();
        List<BossDef> bosses = BossLoader.loadFile(Path.of("core/src/main/resources/bosses/bosses.json"), pr);
        pr.addAll(BossValidator.validateAll(bosses, origins()));
        pr.forEach(p -> System.out.println("  problem: " + p));
        eq(pr.size(), 0, "real boss data has no problems");
        eq(bosses.size(), 6, "6 bosses");
        eq(bosses.stream().flatMap(b -> b.abilities().stream()).count() >= 36, true, "at least 36 boss attacks");
        eq(bosses.stream().map(BossDef::entity).distinct().count(), 6L, "each boss is a different mob");
        for (BossDef b : bosses) {
            check(b.abilities().stream().anyMatch(a -> a.fromPhase() == 3), b.id() + " has a phase 3 attack");
            check(b.abilities().stream().map(a -> a.effect().type()).distinct().count() >= 4, b.id() + " has varied attacks");
            check(b.abilities().stream().allMatch(a -> a.telegraph() >= 0.8), b.id() + " warns before every attack");
        }

        eq(mutate(x -> { }).size(), 0, "unmodified boss data stays clean");
        check(has(mutate(x -> m(x.get(0)).put("health", 5000)), "must be between 300 and 1500"), "rule: health range");
        check(has(mutate(x -> m(x.get(0)).put("entity", "CREEPER")), "entity must be one of"), "rule: allowed mob");
        check(has(mutate(x -> m(x.get(0)).put("theme", "nope")), "not an Origin id"), "rule: theme is an Origin");
        check(has(mutate(x -> m(x.get(0)).put("phases", List.of(0.3, 0.6))), "descending health fractions"), "rule: phase order");
        check(has(mutate(x -> m(x.get(0)).put("phaseBuffs", List.of(List.of()))), "exactly 2 lists"), "rule: two phase buffs");
        check(has(mutate(x -> l(m(x.get(0)).get("abilities")).remove(5)), "at least 1 ability that only unlocks in phase 3"), "rule: phase 3 attack");
        check(has(mutate(x -> ability(x, 0, 0).put("type", "NUKE")), "unknown boss attack type"), "rule: attack type");
        check(has(mutate(x -> ability(x, 0, 0).put("dmg", 40)), "outside the allowed range"), "rule: attack parameter range");
        check(has(mutate(x -> ability(x, 0, 0).put("telegraph", 0.1)), "outside the allowed range"), "rule: minimum warning time");
        check(has(mutate(x -> ability(x, 0, 0).put("cooldown", 2)), "must be between 8 and 60"), "rule: cooldown");
        check(has(mutate(x -> ability(x, 0, 0).put("bogus", 1)), "unknown parameter"), "rule: unknown parameter");
        check(has(mutate(x -> ability(x, 0, 1).put("name", "Crushing Slam")), "used by another boss ability"), "rule: unique attack names");
        check(has(mutate(x -> { ability(x, 2, 2).put("tick_dmg", 2.5); ability(x, 2, 2).put("duration", 12); }), "zone total damage"), "rule: zone damage cap");
        check(has(mutate(x -> { ability(x, 3, 1).put("count", 8); ability(x, 3, 1).put("dmg", 8); }), "volley total damage"), "rule: volley damage cap");
        check(has(mutate(x -> m(x.get(0)).put("heartChance", 0.5)), "heartChance"), "rule: rare drop stays rare");
        check(has(mutate(x -> { m(x.get(0)).put("coinsMin", 900); m(x.get(0)).put("coinsMax", 100); }), "coins must satisfy"), "rule: coin range");
        check(has(mutate(x -> m(x.get(1)).put("name", "The Hollow King")), "duplicate name"), "rule: unique boss names");

        System.out.println(passed + " checks passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
