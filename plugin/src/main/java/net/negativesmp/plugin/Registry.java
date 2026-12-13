package net.negativesmp.plugin;

import net.negativesmp.core.origin.*;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** All Origin, ability and weapon data, loaded from the jar and validated at startup. */
final class Registry {
    final Map<String, OriginDef> origins = new LinkedHashMap<>();
    final Map<String, WeaponDef> weaponsByOrigin = new HashMap<>();
    final Map<String, WeaponDef> weaponsById = new HashMap<>();
    final Map<String, AbilityDef> abilities = new HashMap<>();
    final Map<String, BossDef> bosses = new LinkedHashMap<>();
    Content content;

    static Registry load(ClassLoader cl) throws IOException {
        Registry r = new Registry();
        List<String> problems = new ArrayList<>();
        String index = read(cl, "origins/index.txt");
        for (String id : index.split("\\s+")) {
            if (id.isBlank()) continue;
            OriginDef d = OriginLoader.parse(Json.parse(read(cl, "origins/" + id + ".json")), id + ".json", problems);
            if (d != null) r.origins.put(d.id(), d);
        }
        List<WeaponDef> weapons = WeaponLoader.parse(Json.parse(read(cl, "weapons/weapons.json")), "weapons.json", problems);
        List<BossDef> bossList = BossLoader.parse(Json.parse(read(cl, "bosses/bosses.json")), "bosses.json", problems);
        problems.addAll(OriginValidator.validateAll(new ArrayList<>(r.origins.values()), r.origins.size()));
        problems.addAll(BossValidator.validateAll(bossList, new ArrayList<>(r.origins.values())));
        Content content = ContentLoader.parse(Json.parse(read(cl, "content/content.json")), "content.json", problems);
        problems.addAll(ContentValidator.validate(content, new ArrayList<>(r.origins.values()), bossList));
        r.content = content;
        problems.addAll(WeaponValidator.validateAll(weapons, new ArrayList<>(r.origins.values())));
        if (!problems.isEmpty()) throw new IllegalStateException("Origin data is invalid: " + problems.subList(0, Math.min(5, problems.size())));
        for (BossDef b : bossList) r.bosses.put(b.id(), b);
        for (WeaponDef w : weapons) { r.weaponsByOrigin.put(w.origin(), w); r.weaponsById.put(w.id(), w); }
        for (OriginDef o : r.origins.values()) for (AbilityDef a : o.abilities()) r.abilities.put(a.id(), a);
        return r;
    }

    private static String read(ClassLoader cl, String path) throws IOException {
        try (InputStream in = cl.getResourceAsStream(path)) {
            if (in == null) throw new IOException("missing resource " + path);
            try (BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line).append('\n');
                return sb.toString();
            }
        }
    }

    OriginDef origin(String id) { return id == null ? null : origins.get(id); }
}
