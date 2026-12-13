package net.negativesmp.core.origin;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;
import java.util.stream.Stream;

public final class OriginDataTests {
    static int passed, failed;
    static final Path DIR = Path.of("core/src/main/resources/origins");

    static void check(boolean c, String name) { if (c) passed++; else { failed++; System.out.println("FAIL: " + name); } }
    static void eq(Object a, Object b, String name) { check(Objects.equals(a, b), name + " (expected " + b + ", got " + a + ")"); }

    @SuppressWarnings("unchecked") static Map<String, Object> m(Object o) { return (Map<String, Object>) o; }
    @SuppressWarnings("unchecked") static List<Object> l(Object o) { return (List<Object>) o; }

    static List<String> mutate(String originId, Consumer<Map<String, Object>> change) throws Exception {
        List<String> pr = new ArrayList<>();
        List<OriginDef> all = new ArrayList<>();
        List<Path> files;
        try (Stream<Path> s = Files.list(DIR)) { files = s.filter(p -> p.toString().endsWith(".json")).sorted().toList(); }
        for (Path f : files) {
            Object root = Json.parse(Files.readString(f, StandardCharsets.UTF_8));
            if (f.getFileName().toString().equals(originId + ".json")) change.accept(m(root));
            OriginDef d = OriginLoader.parse(root, f.getFileName().toString(), pr);
            if (d != null) all.add(d);
        }
        pr.addAll(OriginValidator.validateAll(all, 20));
        return pr;
    }

    static Object deepCopy(Object o) {
        if (o instanceof Map<?, ?> mm) { Map<String, Object> c = new LinkedHashMap<>(); for (Map.Entry<?, ?> e : mm.entrySet()) c.put(String.valueOf(e.getKey()), deepCopy(e.getValue())); return c; }
        if (o instanceof List<?> ll) { List<Object> c = new ArrayList<>(); for (Object x : ll) c.add(deepCopy(x)); return c; }
        return o;
    }

    static boolean has(List<String> pr, String needle) { return pr.stream().anyMatch(s -> s.contains(needle)); }
    static Map<String, Object> ability(Map<String, Object> origin, int idx) { return m(l(origin.get("abilities")).get(idx)); }
    static Map<String, Object> effect(Map<String, Object> origin, int abilityIdx, int effectIdx) { return m(l(ability(origin, abilityIdx).get("effects")).get(effectIdx)); }

    public static void main(String[] args) throws Exception {
        List<String> problems = new ArrayList<>();
        List<OriginDef> origins = OriginLoader.loadDirectory(DIR, problems);
        problems.addAll(OriginValidator.validateAll(origins, 20));
        problems.forEach(p -> System.out.println("  problem: " + p));
        eq(problems.size(), 0, "real data has no problems");

        eq(origins.size(), 20, "20 Origins");
        int abilities = origins.stream().mapToInt(o -> o.abilities().size()).sum();
        eq(abilities, 200, "200 abilities");
        eq(origins.stream().flatMap(o -> o.abilities().stream()).map(a -> a.name().toLowerCase()).distinct().count(), 200L, "200 distinct ability names");
        eq(origins.stream().map(OriginDef::weaponName).distinct().count(), 20L, "20 distinct weapons");
        for (OriginDef o : origins) {
            eq(o.abilities().size(), 10, o.id() + " has 10 abilities");
            check(o.abilities().stream().map(AbilityDef::cls).distinct().count() == 5, o.id() + " covers all five ability classes");
            check(o.abilities().get(9).cooldown() >= 90, o.id() + " ultimate has a long cooldown");
        }
        Map<String, String> required = Map.of("shadow", "Shadow Blade", "fire", "Infernal Sword", "ice", "Frozen Scythe", "storm", "Thunder Spear",
            "blood", "Blood Reaper", "void", "Void Dagger", "light", "Divine Blade", "dragon", "Dragon Greatsword");
        for (OriginDef o : origins) if (required.containsKey(o.id())) eq(o.weaponName(), required.get(o.id()), o.id() + " weapon matches the brief");
        eq(origins.stream().filter(o -> required.containsKey(o.id())).count(), 8L, "all 8 briefed Origins exist");

        AbilityDef strike = origins.stream().filter(o -> o.id().equals("shadow")).findFirst().orElseThrow().abilities().get(1);
        eq(strike.id(), "shadow_shadow_strike", "ability id");
        eq(strike.statsLine(), "Cooldown 8s | Dash dist 5 dmg 4", "generated stats line");
        AbilityDef eclipse = origins.stream().filter(o -> o.id().equals("shadow")).findFirst().orElseThrow().abilities().get(9);
        check(eclipse.statsLine().contains("Darkness I 5s"), "stats line shows statuses");

        // ---- every rule must be able to fire: break the data and expect the matching complaint
        eq(mutate("shadow", o -> { }).size(), 0, "unmodified data stays clean");
        check(has(mutate("shadow", o -> l(o.get("abilities")).remove(9)), "exactly 10 abilities"), "rule: 10 abilities");
        check(has(mutate("shadow", o -> effect(o, 1, 0).put("type", "NOPE")), "unknown effect type"), "rule: unknown effect type");
        check(has(mutate("shadow", o -> ability(o, 1).put("cooldown", 1)), "must be between 5 and 300"), "rule: cooldown floor");
        check(has(mutate("shadow", o -> effect(o, 1, 0).put("dmg", 30)), "outside the allowed range"), "rule: parameter range");
        check(has(mutate("shadow", o -> { ability(o, 1).put("cooldown", 5); effect(o, 1, 0).put("dmg", 8); }), "above the cap"), "rule: damage cap");
        check(has(mutate("shadow", o -> ability(o, 2).put("name", "Shadow Strike")), "used more than once"), "rule: unique names");
        check(has(mutate("shadow", o -> effect(o, 1, 0).put("bogus", 1)), "unknown parameter"), "rule: unknown parameter");
        check(has(mutate("shadow", o -> ability(o, 0).put("class", "OFFENSE")), "cannot use passive effect"), "rule: class vs effect kind");
        check(has(mutate("shadow", o -> o.put("weaknesses", new ArrayList<>())), "at least 2 weaknesses"), "rule: weaknesses required");
        check(has(mutate("shadow", o -> ability(o, 9).put("cooldown", 30)), "ultimate"), "rule: ultimate cooldown");
        check(has(mutate("shadow", o -> m(l(effect(o, 4, 0).get("status")).get(0)).put("dur", 20)), "at most 12"), "rule: status duration");
        check(has(mutate("shadow", o -> ability(o, 5).put("effects", deepCopy(ability(o, 1).get("effects")))), "identical effects"), "rule: duplicate effects");
        check(has(mutate("shadow", o -> m(m(l(o.get("weaknesses")).get(1)).get("effect")).put("mult", 0.5)), "not actually a drawback"), "rule: weakness must hurt");
        check(has(mutate("shadow", o -> effect(o, 3, 0).put("mult", 0.9)), "must help the player"), "rule: passive must help");
        check(has(mutate("shadow", o -> ability(o, 7).put("cooldown", 5)), "longer than 60% of the cooldown"), "rule: uptime cap");
        eq(mutate("ice", o -> ability(o, 4).put("class", "UTILITY")).size(), 0, "relabelling one of two DEFENSE abilities as UTILITY stays valid");
        check(has(mutate("fire", o -> ability(o, 4).put("class", "UTILITY")), "has no DEFENSE ability"), "rule: every class must be present");
        check(has(mutate("fire", o -> ability(o, 1).put("class", "MOVEMENT")), "marked MOVEMENT"), "rule: class label honest (movement)");
        check(has(mutate("fire", o -> ability(o, 2).put("class", "DEFENSE")), "marked DEFENSE"), "rule: class label honest (defense)");
        check(has(mutate("fire", o -> o.put("color", "red")), "color must look like"), "rule: colour format");
        check(has(mutate("fire", o -> m(o.get("weapon")).put("name", "Frozen Scythe")), "used by another Origin"), "rule: weapons unique");

        System.out.println(passed + " checks passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
