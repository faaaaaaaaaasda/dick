package net.negativesmp.core.origin;

import java.util.List;
import java.util.Map;

/** Crafting items, recipes, enchantments, armor sets, quests, achievements and server events, all as data. */
public record Content(List<Item> items, List<Recipe> recipes, List<Enchant> enchants, List<ArmorSet> sets,
                      List<Quest> quests, List<Achievement> achievements, List<Event> events) {

    public record Item(String id, String name, String kind, String desc, String color, Map<String, Object> extra) {
        public String str(String k) { return extra.get(k) instanceof String s ? s : ""; }
        public double num(String k) { return extra.get(k) instanceof Number n ? n.doubleValue() : 0; }
        public List<StatusSpec> effects() { return new EffectSpec("X", extra).statuses("effects"); }
    }

    public record Recipe(String id, String type, String output, int count, List<String> pattern, Map<String, String> key, List<String> ingredients) {}
    public record Enchant(String id, String name, String desc, String target, int maxLevel, double perLevel) {}
    public record ArmorSet(String id, String name, String desc, List<EffectSpec> bonus) {}
    public record Quest(String id, String period, String name, String counter, int target, int coins, int shards) {}
    public record Achievement(String id, String name, String desc, String counter, long target, int coins, int shards) {}
    public record Event(String id, String name, String desc, int minutes, Map<String, Double> multipliers, boolean spawnBoss) {}

    public Item item(String id) { for (Item i : items) if (i.id().equals(id)) return i; return null; }
}
