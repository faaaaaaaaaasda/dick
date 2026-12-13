package net.negativesmp.core.origin;

import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;

public final class WeaponDataTests {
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
        Object root = Json.parse(java.nio.file.Files.readString(Path.of("core/src/main/resources/weapons/weapons.json")));
        change.accept(l(root));
        List<String> pr = new ArrayList<>();
        List<WeaponDef> w = WeaponLoader.parse(root, "weapons.json", pr);
        pr.addAll(WeaponValidator.validateAll(w, origins()));
        return pr;
    }
    static boolean has(List<String> pr, String s) { return pr.stream().anyMatch(x -> x.contains(s)); }

    public static void main(String[] args) throws Exception {
        List<String> pr = new ArrayList<>();
        List<WeaponDef> weapons = WeaponLoader.loadFile(Path.of("core/src/main/resources/weapons/weapons.json"), pr);
        pr.addAll(WeaponValidator.validateAll(weapons, origins()));
        pr.forEach(p -> System.out.println("  problem: " + p));
        eq(pr.size(), 0, "real weapon data has no problems");
        eq(weapons.size(), 20, "20 weapons");
        eq(weapons.stream().map(WeaponDef::origin).distinct().count(), 20L, "one weapon per Origin");
        eq(weapons.stream().map(WeaponDef::shape).distinct().count() >= 14, true, "at least 14 distinct shapes");
        eq(weapons.stream().map(WeaponDef::rarity).distinct().count(), 3L, "three rarities used");
        WeaponDef sb = weapons.get(0);
        eq(sb.statsLine(), "Damage 7 | Speed 1.8 | Umbral Rend (30s)", "weapon stats line");

        eq(mutate(w -> { }).size(), 0, "unmodified weapons stay clean");
        check(has(mutate(w -> l(w).remove(19)), "one weapon per Origin"), "rule: 20 weapons");
        check(has(mutate(w -> m(w.get(0)).put("damage", 20)), "damage 20"), "rule: damage range");
        check(has(mutate(w -> { m(w.get(0)).put("damage", 10); m(w.get(0)).put("attackSpeed", 1.9); }), "above the 14 limit"), "rule: dps limit");
        check(has(mutate(w -> m(m(w.get(0)).get("special")).put("cooldown", 5)), "must be between 20 and 120"), "rule: special cooldown");
        check(has(mutate(w -> m(w.get(1)).put("name", "Shadow Blade")), "duplicate weapon name"), "rule: unique names");
        check(has(mutate(w -> m(w.get(1)).put("origin", "shadow")), "already has a weapon"), "rule: one per Origin");
        check(has(mutate(w -> m(w.get(1)).put("rarity", "COMMON")), "rarity must be"), "rule: rarity");
        check(has(mutate(w -> m(w.get(1)).put("shape", "banana")), "shape must be"), "rule: shape");
        check(has(mutate(w -> m(m(w.get(1)).get("onHit")).put("chance", 0.9)), "on-hit chance"), "rule: on-hit chance");
        check(has(mutate(w -> { m(l(m(m(w.get(1)).get("special")).get("effects")).get(0)).put("dmg", 10); m(l(m(m(w.get(1)).get("special")).get("effects")).get(0)).put("ignite", 10); }), "above the cap"), "rule: special damage cap");
        check(has(mutate(w -> m(m(w.get(1)).get("special")).put("effects", new ArrayList<>(l(m(m(w.get(0)).get("special")).get("effects"))))), "identical"), "rule: unique specials");
        check(has(mutate(w -> m(w.get(1)).put("id", "other_id")), "Origin file lists weapon id"), "rule: matches Origin file");

        System.out.println(passed + " checks passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
