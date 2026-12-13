package net.negativesmp.core.origin;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public final class ContentLoader {
    private ContentLoader() {}

    public static Content loadFile(Path file, List<String> problems) {
        try {
            return parse(Json.parse(Files.readString(file, StandardCharsets.UTF_8)), file.getFileName().toString(), problems);
        } catch (java.io.IOException | IllegalArgumentException ex) {
            problems.add(file.getFileName() + ": " + ex.getMessage());
            return new Content(List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
        }
    }

    public static Content parse(Object root, String file, List<String> pr) {
        if (!(root instanceof Map<?, ?> m)) { pr.add(file + ": top level must be an object"); return new Content(List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of()); }
        List<Content.Item> items = new ArrayList<>();
        for (Map<?, ?> o : maps(m, "items", file, pr)) {
            Map<String, Object> extra = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : o.entrySet()) {
                String k = String.valueOf(e.getKey());
                if (!List.of("id", "name", "kind", "desc", "color").contains(k)) extra.put(k, e.getValue());
            }
            items.add(new Content.Item(str(o, "id", file, pr), str(o, "name", file, pr), str(o, "kind", file, pr), str(o, "desc", file, pr), str(o, "color", file, pr), extra));
        }
        List<Content.Recipe> recipes = new ArrayList<>();
        for (Map<?, ?> o : maps(m, "recipes", file, pr)) {
            List<String> pattern = new ArrayList<>();
            if (o.get("pattern") instanceof List<?> pl) for (Object x : pl) pattern.add(String.valueOf(x));
            Map<String, String> key = new LinkedHashMap<>();
            if (o.get("key") instanceof Map<?, ?> km) for (Map.Entry<?, ?> e : km.entrySet()) key.put(String.valueOf(e.getKey()), String.valueOf(e.getValue()));
            List<String> ing = new ArrayList<>();
            if (o.get("ingredients") instanceof List<?> il) for (Object x : il) ing.add(String.valueOf(x));
            recipes.add(new Content.Recipe(str(o, "id", file, pr), str(o, "type", file, pr), str(o, "output", file, pr), (int) num(o, "count", file, pr), pattern, key, ing));
        }
        List<Content.Enchant> enchants = new ArrayList<>();
        for (Map<?, ?> o : maps(m, "enchants", file, pr)) enchants.add(new Content.Enchant(str(o, "id", file, pr), str(o, "name", file, pr), str(o, "desc", file, pr), str(o, "target", file, pr), (int) num(o, "maxLevel", file, pr), num(o, "perLevel", file, pr)));
        List<Content.ArmorSet> sets = new ArrayList<>();
        for (Map<?, ?> o : maps(m, "sets", file, pr)) {
            List<EffectSpec> bonus = new ArrayList<>();
            if (o.get("bonus") instanceof List<?> bl) {
                for (Object b : bl) {
                    if (!(b instanceof Map<?, ?> bm)) continue;
                    Map<String, Object> params = new LinkedHashMap<>();
                    for (Map.Entry<?, ?> e : bm.entrySet()) if (!"type".equals(e.getKey())) params.put(String.valueOf(e.getKey()), e.getValue());
                    bonus.add(new EffectSpec(String.valueOf(bm.get("type")), params));
                }
            }
            sets.add(new Content.ArmorSet(str(o, "id", file, pr), str(o, "name", file, pr), str(o, "desc", file, pr), bonus));
        }
        List<Content.Quest> quests = new ArrayList<>();
        for (Map<?, ?> o : maps(m, "quests", file, pr)) quests.add(new Content.Quest(str(o, "id", file, pr), str(o, "period", file, pr), str(o, "name", file, pr), str(o, "counter", file, pr), (int) num(o, "target", file, pr), (int) num(o, "coins", file, pr), (int) num(o, "shards", file, pr)));
        List<Content.Achievement> ach = new ArrayList<>();
        for (Map<?, ?> o : maps(m, "achievements", file, pr)) ach.add(new Content.Achievement(str(o, "id", file, pr), str(o, "name", file, pr), str(o, "desc", file, pr), str(o, "counter", file, pr), (long) num(o, "target", file, pr), (int) num(o, "coins", file, pr), (int) num(o, "shards", file, pr)));
        List<Content.Event> events = new ArrayList<>();
        for (Map<?, ?> o : maps(m, "events", file, pr)) {
            Map<String, Double> mult = new LinkedHashMap<>();
            if (o.get("multipliers") instanceof Map<?, ?> mm) for (Map.Entry<?, ?> e : mm.entrySet()) if (e.getValue() instanceof Number n) mult.put(String.valueOf(e.getKey()), n.doubleValue());
            events.add(new Content.Event(str(o, "id", file, pr), str(o, "name", file, pr), str(o, "desc", file, pr), (int) num(o, "minutes", file, pr), mult, Boolean.TRUE.equals(o.get("spawnBoss"))));
        }
        return new Content(items, recipes, enchants, sets, quests, ach, events);
    }

    private static List<Map<?, ?>> maps(Map<?, ?> m, String k, String file, List<String> pr) {
        List<Map<?, ?>> out = new ArrayList<>();
        if (!(m.get(k) instanceof List<?> l)) { pr.add(file + "." + k + ": must be a list"); return out; }
        int i = 0;
        for (Object o : l) {
            if (o instanceof Map<?, ?> mm) out.add(mm); else pr.add(file + "." + k + "[" + i + "]: must be an object");
            i++;
        }
        return out;
    }

    private static String str(Map<?, ?> m, String k, String file, List<String> pr) {
        if (m.get(k) instanceof String s && !s.isBlank()) return s;
        pr.add(file + ": '" + k + "' must be a non-empty string in " + m.get("id"));
        return "";
    }

    private static double num(Map<?, ?> m, String k, String file, List<String> pr) {
        if (m.get(k) instanceof Number n) return n.doubleValue();
        pr.add(file + ": '" + k + "' must be a number in " + m.get("id"));
        return 0;
    }
}
