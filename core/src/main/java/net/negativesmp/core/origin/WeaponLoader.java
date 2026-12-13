package net.negativesmp.core.origin;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public final class WeaponLoader {
    private WeaponLoader() {}

    public static List<WeaponDef> loadFile(Path file, List<String> problems) {
        try {
            return parse(Json.parse(Files.readString(file, StandardCharsets.UTF_8)), file.getFileName().toString(), problems);
        } catch (java.io.IOException | IllegalArgumentException ex) {
            problems.add(file.getFileName() + ": " + ex.getMessage());
            return List.of();
        }
    }

    public static List<WeaponDef> parse(Object root, String file, List<String> problems) {
        List<WeaponDef> out = new ArrayList<>();
        if (!(root instanceof List<?> list)) { problems.add(file + ": top level must be a list"); return out; }
        int i = 0;
        for (Object o : list) {
            String p = file + " weapons[" + i++ + "]";
            if (!(o instanceof Map<?, ?> m)) { problems.add(p + ": must be an object"); continue; }
            Map<?, ?> sp = m.get("special") instanceof Map<?, ?> x ? x : Map.of();
            if (sp.isEmpty()) problems.add(p + ".special: must be an object");
            Map<?, ?> hit = m.get("onHit") instanceof Map<?, ?> x ? x : Map.of();
            if (hit.isEmpty()) problems.add(p + ".onHit: must be an object");
            List<EffectSpec> effects = new ArrayList<>();
            int ei = 0;
            if (sp.get("effects") instanceof List<?> el) {
                for (Object eo : el) {
                    String ep = p + ".special.effects[" + ei++ + "]";
                    if (!(eo instanceof Map<?, ?> em)) { problems.add(ep + ": must be an object"); continue; }
                    Map<String, Object> params = new LinkedHashMap<>();
                    for (Map.Entry<?, ?> e : em.entrySet()) if (!"type".equals(e.getKey())) params.put(String.valueOf(e.getKey()), e.getValue());
                    effects.add(new EffectSpec(str(em, "type", ep, problems), params));
                }
            } else problems.add(p + ".special.effects: must be a list");
            EffectSpec hitHolder = new EffectSpec("HIT", new LinkedHashMap<>());
            Map<String, Object> hp = new LinkedHashMap<>();
            hp.put("t", hit.get("targetStatus")); hp.put("s", hit.get("selfStatus"));
            hitHolder = new EffectSpec("HIT", hp);
            out.add(new WeaponDef(str(m, "id", p, problems), str(m, "origin", p, problems), str(m, "name", p, problems),
                str(m, "shape", p, problems), str(m, "rarity", p, problems), num(m, "damage", p, problems), num(m, "attackSpeed", p, problems),
                str(m, "description", p, problems), str(sp, "name", p + ".special", problems), num(sp, "cooldown", p + ".special", problems), effects,
                hit.get("chance") instanceof Number n ? n.doubleValue() : 0, hit.get("ignite") instanceof Number n ? n.doubleValue() : 0,
                hitHolder.statuses("t"), hitHolder.statuses("s")));
        }
        return out;
    }

    private static String str(Map<?, ?> m, String k, String path, List<String> problems) {
        if (m.get(k) instanceof String s && !s.isBlank()) return s;
        problems.add(path + "." + k + ": must be a non-empty string");
        return "";
    }

    private static double num(Map<?, ?> m, String k, String path, List<String> problems) {
        if (m.get(k) instanceof Number n) return n.doubleValue();
        problems.add(path + "." + k + ": must be a number");
        return 0;
    }
}
