package net.negativesmp.core.origin;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public final class BossLoader {
    private BossLoader() {}

    public static List<BossDef> loadFile(Path file, List<String> problems) {
        try {
            return parse(Json.parse(Files.readString(file, StandardCharsets.UTF_8)), file.getFileName().toString(), problems);
        } catch (java.io.IOException | IllegalArgumentException ex) {
            problems.add(file.getFileName() + ": " + ex.getMessage());
            return List.of();
        }
    }

    public static List<BossDef> parse(Object root, String file, List<String> problems) {
        List<BossDef> out = new ArrayList<>();
        if (!(root instanceof List<?> list)) { problems.add(file + ": top level must be a list"); return out; }
        int i = 0;
        for (Object o : list) {
            String p = file + " bosses[" + i++ + "]";
            if (!(o instanceof Map<?, ?> m)) { problems.add(p + ": must be an object"); continue; }
            List<Double> phases = new ArrayList<>();
            if (m.get("phases") instanceof List<?> pl) {
                for (Object x : pl) if (x instanceof Number n) phases.add(n.doubleValue());
            } else problems.add(p + ".phases: must be a list of numbers");
            List<BossDef.Ability> abilities = new ArrayList<>();
            int ai = 0;
            if (m.get("abilities") instanceof List<?> al) {
                for (Object ao : al) {
                    String ap = p + ".abilities[" + ai++ + "]";
                    if (!(ao instanceof Map<?, ?> am)) { problems.add(ap + ": must be an object"); continue; }
                    Map<String, Object> params = new LinkedHashMap<>();
                    for (Map.Entry<?, ?> e : am.entrySet()) {
                        String k = String.valueOf(e.getKey());
                        if (!k.equals("name") && !k.equals("type") && !k.equals("cooldown") && !k.equals("fromPhase")) params.put(k, e.getValue());
                    }
                    abilities.add(new BossDef.Ability(str(am, "name", ap, problems), new EffectSpec(str(am, "type", ap, problems), params),
                        num(am, "cooldown", ap, problems), (int) num(am, "fromPhase", ap, problems)));
                }
            } else problems.add(p + ".abilities: must be a list");
            List<List<StatusSpec>> buffs = new ArrayList<>();
            if (m.get("phaseBuffs") instanceof List<?> bl) {
                for (Object bo : bl) {
                    Map<String, Object> hold = new LinkedHashMap<>();
                    hold.put("s", bo);
                    buffs.add(new EffectSpec("BUFF", hold).statuses("s"));
                }
            } else problems.add(p + ".phaseBuffs: must be a list");
            out.add(new BossDef(str(m, "id", p, problems), str(m, "name", p, problems), str(m, "description", p, problems), str(m, "entity", p, problems),
                str(m, "theme", p, problems), str(m, "color", p, problems), num(m, "health", p, problems), num(m, "attack", p, problems), num(m, "armor", p, problems),
                phases, abilities, buffs, (int) num(m, "coinsMin", p, problems), (int) num(m, "coinsMax", p, problems),
                num(m, "essenceChance", p, problems), num(m, "heartChance", p, problems)));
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
