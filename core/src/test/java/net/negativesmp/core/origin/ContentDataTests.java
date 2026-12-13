package net.negativesmp.core.origin;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;

public final class ContentDataTests {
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
    static List<BossDef> bosses() {
        List<String> pr = new ArrayList<>();
        return BossLoader.loadFile(Path.of("core/src/main/resources/bosses/bosses.json"), pr);
    }

    static List<String> mutate(Consumer<Map<String, Object>> change) throws Exception {
        Object root = Json.parse(Files.readString(Path.of("core/src/main/resources/content/content.json")));
        change.accept(m(root));
        List<String> pr = new ArrayList<>();
        Content c = ContentLoader.parse(root, "content.json", pr);
        pr.addAll(ContentValidator.validate(c, origins(), bosses()));
        return pr;
    }
    static boolean has(List<String> pr, String s) { return pr.stream().anyMatch(x -> x.contains(s)); }
    static Map<String, Object> item(Map<String, Object> r, String id) { for (Object o : l(r.get("items"))) if (id.equals(m(o).get("id"))) return m(o); throw new IllegalArgumentException(id); }
    static Map<String, Object> recipe(Map<String, Object> r, String id) { for (Object o : l(r.get("recipes"))) if (id.equals(m(o).get("id"))) return m(o); throw new IllegalArgumentException(id); }

    public static void main(String[] args) throws Exception {
        List<String> pr = new ArrayList<>();
        Content c = ContentLoader.loadFile(Path.of("core/src/main/resources/content/content.json"), pr);
        pr.addAll(ContentValidator.validate(c, origins(), bosses()));
        pr.forEach(p -> System.out.println("  problem: " + p));
        eq(pr.size(), 0, "real content data has no problems");
        eq(c.items().size(), 68, "68 items");
        eq(c.recipes().size(), 41, "41 recipes");
        eq(c.items().stream().filter(i -> i.kind().equals("FRAGMENT")).count(), 20L, "one fragment per Origin");
        eq(c.items().stream().filter(i -> i.kind().equals("RUNE")).count(), 20L, "one rune per Origin");
        eq(c.items().stream().filter(i -> i.kind().equals("BOSS_CORE")).count(), 6L, "one core per boss");
        eq(c.items().stream().filter(i -> i.kind().equals("ARMOR")).count(), 8L, "two armor sets of four");
        eq(c.quests().stream().filter(q -> q.period().equals("DAILY")).count() >= 8, true, "daily quest pool");
        eq(c.events().size(), 5, "5 events");
        eq(c.item("potion_fury").effects().size(), 2, "potion effects parse");

        eq(mutate(r -> { }).size(), 0, "unmodified content stays clean");
        check(has(mutate(r -> item(r, "mana_crystal").put("id", "negative_shard")), "duplicate id"), "rule: unique item ids");
        check(has(mutate(r -> item(r, "mana_crystal").put("kind", "GADGET")), "kind must be one of"), "rule: item kind");
        check(has(mutate(r -> item(r, "fragment_fire").put("origin", "nope")), "origin does not exist"), "rule: fragment origin");
        check(has(mutate(r -> item(r, "tome_vitality").put("enchant", "nope")), "enchant does not exist"), "rule: tome enchant");
        check(has(mutate(r -> m(l(item(r, "potion_fury").get("effects")).get(0)).put("dur", 999)), "duration must be 1 to 120"), "rule: potion duration");
        check(has(mutate(r -> item(r, "abyssal_blade").put("damage", 30)), "damage must be between 5 and 10"), "rule: crafted weapon damage");
        check(has(mutate(r -> l(r.get("items")).remove(item(r, "negative_plate_feet"))), "needs one piece for each"), "rule: complete armor sets");
        check(has(mutate(r -> m(l(m(l(r.get("sets")).get(0)).get("bonus")).get(0)).put("amount", 99)), "outside the allowed range"), "rule: set bonus range");
        check(has(mutate(r -> recipe(r, "mana_crystal").put("output", "ghost_item")), "output item"), "rule: recipe output exists");
        check(has(mutate(r -> m(recipe(r, "mana_crystal").get("key")).remove("D")), "key has no entry"), "rule: shaped key complete");
        check(has(mutate(r -> m(recipe(r, "mana_crystal").get("key")).put("Z", "DIAMOND")), "is not used in the pattern"), "rule: shaped key used");
        check(has(mutate(r -> recipe(r, "mana_crystal").put("pattern", List.of("SSSS"))), "1 to 3 characters"), "rule: pattern width");
        check(has(mutate(r -> m(recipe(r, "mana_crystal").get("key")).put("D", "item:ghost")), "not a known item"), "rule: ingredient item exists");
        check(has(mutate(r -> m(recipe(r, "mana_crystal").get("key")).put("D", "diamond")), "vanilla material name"), "rule: vanilla name format");
        check(has(mutate(r -> l(r.get("recipes")).remove(recipe(r, "mana_crystal"))), "has no recipe"), "rule: crafted items need recipes");
        check(has(mutate(r -> { Map<String, Object> x = new LinkedHashMap<>(recipe(r, "potion_fury")); x.put("id", "shard_dupe"); x.put("output", "negative_shard"); l(r.get("recipes")).add(x); }), "drop-only"), "rule: drop-only items cannot be crafted");
        check(has(mutate(r -> { Map<String, Object> x = new LinkedHashMap<>(recipe(r, "potion_fury")); x.put("id", "again"); l(r.get("recipes")).add(x); }), "same ingredients"), "rule: no duplicate recipes");
        check(has(mutate(r -> m(l(r.get("quests")).get(0)).put("counter", "teleports")), "unknown counter"), "rule: quest counter");
        check(has(mutate(r -> m(l(r.get("quests")).get(0)).put("coins", 5000)), "coins must be 0 to"), "rule: quest reward cap");
        check(has(mutate(r -> { for (int i = 0; i < 9; i++) l(r.get("quests")).remove(0); }), "daily quests"), "rule: daily pool size");
        check(has(mutate(r -> m(l(r.get("achievements")).get(0)).put("shards", 99)), "rewards are out of range"), "rule: achievement reward cap");
        check(has(mutate(r -> m(m(l(r.get("events")).get(0)).get("multipliers")).put("coins", 9.0)), "must be 1 to 3"), "rule: event multiplier cap");
        check(has(mutate(r -> m(m(l(r.get("events")).get(0)).get("multipliers")).put("mana", 2.0)), "unknown multiplier"), "rule: event multiplier names (no mana boosts)");
        check(has(mutate(r -> m(l(r.get("events")).get(0)).put("minutes", 600)), "minutes must be 10 to 120"), "rule: event length");

        System.out.println(passed + " checks passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
