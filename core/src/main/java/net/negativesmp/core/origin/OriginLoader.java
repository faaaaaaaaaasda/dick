package net.negativesmp.core.origin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;

/** Turns origin JSON into OriginDef objects, collecting every structural problem instead of stopping at the first. */
public final class OriginLoader {
    private OriginLoader() {}

    public static List<OriginDef> loadDirectory(Path dir, List<String> problems) {
        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.list(dir)) {
            s.filter(p -> p.getFileName().toString().endsWith(".json")).sorted().forEach(files::add);
        } catch (IOException ex) {
            problems.add(dir + ": cannot list directory (" + ex.getMessage() + ")");
            return List.of();
        }
        List<OriginDef> out = new ArrayList<>();
        for (Path f : files) {
            try {
                OriginDef d = parse(Json.parse(Files.readString(f, StandardCharsets.UTF_8)), f.getFileName().toString(), problems);
                if (d != null) out.add(d);
            } catch (IOException | IllegalArgumentException ex) {
                problems.add(f.getFileName() + ": " + ex.getMessage());
            }
        }
        return out;
    }

    public static OriginDef parse(Object root, String file, List<String> problems) {
        if (!(root instanceof Map<?, ?> m)) { problems.add(file + ": top level must be an object"); return null; }
        String id = str(m, "id", file, problems);
        String name = str(m, "name", file, problems);
        String color = str(m, "color", file, problems);
        String tagline = str(m, "tagline", file, problems);
        String playstyle = str(m, "playstyle", file, problems);
        List<String> strengths = new ArrayList<>();
        for (Object o : list(m, "strengths", file, problems)) strengths.add(String.valueOf(o));
        List<OriginDef.Weakness> weaknesses = new ArrayList<>();
        int wi = 0;
        for (Object o : list(m, "weaknesses", file, problems)) {
            String wp = file + " weaknesses[" + wi++ + "]";
            if (!(o instanceof Map<?, ?> wm)) { problems.add(wp + ": must be an object"); continue; }
            EffectSpec eff = effect(wm.get("effect"), wp + ".effect", problems);
            weaknesses.add(new OriginDef.Weakness(str(wm, "text", wp, problems), eff));
        }
        Map<?, ?> fx = obj(m, "fx", file, problems);
        Map<?, ?> weapon = obj(m, "weapon", file, problems);
        List<AbilityDef> abilities = new ArrayList<>();
        int ai = 0;
        for (Object o : list(m, "abilities", file, problems)) {
            String ap = file + " abilities[" + ai++ + "]";
            if (!(o instanceof Map<?, ?> am)) { problems.add(ap + ": must be an object"); continue; }
            String aid = str(am, "id", ap, problems);
            AbilityClass cls = AbilityClass.PASSIVE;
            try { cls = AbilityClass.valueOf(str(am, "class", ap, problems)); }
            catch (IllegalArgumentException ex) { problems.add(ap + ".class: must be one of " + Arrays.toString(AbilityClass.values())); }
            double cd = am.get("cooldown") instanceof Number n ? n.doubleValue() : 0;
            if (!(am.get("cooldown") instanceof Number)) problems.add(ap + ".cooldown: must be a number (0 for passives)");
            int slot = am.get("slot") instanceof Number n ? n.intValue() : -1;
            if (!(am.get("slot") instanceof Number)) problems.add(ap + ".slot: must be a whole number");
            List<EffectSpec> effects = new ArrayList<>();
            int ei = 0;
            for (Object eo : list(am, "effects", ap, problems)) {
                EffectSpec e = effect(eo, ap + ".effects[" + ei++ + "]", problems);
                if (e != null) effects.add(e);
            }
            abilities.add(new AbilityDef(aid, id, slot, str(am, "name", ap, problems), cls, cd, str(am, "description", ap, problems), effects));
        }
        return new OriginDef(id, name, color, tagline, playstyle, strengths, weaknesses,
            str(fx, "particle", file + " fx", problems), str(fx, "particle2", file + " fx", problems), str(fx, "sound", file + " fx", problems),
            str(weapon, "id", file + " weapon", problems), str(weapon, "name", file + " weapon", problems), abilities);
    }

    private static EffectSpec effect(Object o, String path, List<String> problems) {
        if (!(o instanceof Map<?, ?> m)) { problems.add(path + ": must be an object"); return null; }
        String type = str(m, "type", path, problems);
        Map<String, Object> params = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : m.entrySet()) if (!"type".equals(e.getKey())) params.put(String.valueOf(e.getKey()), e.getValue());
        return new EffectSpec(type, params);
    }

    private static String str(Map<?, ?> m, String k, String path, List<String> problems) {
        if (m.get(k) instanceof String s && !s.isBlank()) return s;
        problems.add(path + "." + k + ": must be a non-empty string");
        return "";
    }

    private static List<?> list(Map<?, ?> m, String k, String path, List<String> problems) {
        if (m.get(k) instanceof List<?> l) return l;
        problems.add(path + "." + k + ": must be a list");
        return List.of();
    }

    private static Map<?, ?> obj(Map<?, ?> m, String k, String path, List<String> problems) {
        if (m.get(k) instanceof Map<?, ?> o) return o;
        problems.add(path + "." + k + ": must be an object");
        return Map.of();
    }
}
