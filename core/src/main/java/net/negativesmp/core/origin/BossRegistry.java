package net.negativesmp.core.origin;

import java.util.*;

/** The closed set of boss attack types and the legal range of each parameter. */
public final class BossRegistry {
    public static final Set<String> ENTITIES = Set.of("WITHER_SKELETON", "RAVAGER", "IRON_GOLEM", "EVOKER", "ZOGLIN", "WARDEN", "PIGLIN_BRUTE");
    public static final Set<String> ADDS = Set.of("ZOMBIE", "SKELETON", "HUSK", "STRAY", "SPIDER", "CAVE_SPIDER", "VEX", "WOLF", "SILVERFISH");
    public static final Set<String> COLORS = Set.of("PINK", "BLUE", "RED", "GREEN", "YELLOW", "PURPLE", "WHITE");

    private static final Map<String, EffectRegistry.Spec> SPECS = new LinkedHashMap<>();

    private static final class B {
        final String type;
        final Map<String, EffectRegistry.Param> p = new LinkedHashMap<>();
        B(String type) { this.type = type; req("telegraph", 0.8, 2.5); }
        B req(String n, double lo, double hi) { p.put(n, new EffectRegistry.Param(n, EffectRegistry.Kind.NUM, lo, hi, true, null)); return this; }
        B opt(String n, double lo, double hi) { p.put(n, new EffectRegistry.Param(n, EffectRegistry.Kind.NUM, lo, hi, false, null)); return this; }
        B mob(String n) { p.put(n, new EffectRegistry.Param(n, EffectRegistry.Kind.ENUM, 0, 0, true, ADDS)); return this; }
        B status() { p.put("status", new EffectRegistry.Param("status", EffectRegistry.Kind.STATUSES, 0, 0, false, null)); return this; }
        void done() { SPECS.put(type, new EffectRegistry.Spec(type, false, Collections.unmodifiableMap(p))); }
    }

    static {
        new B("SLAM").req("radius", 3, 10).req("dmg", 4, 12).opt("kb", 0, 3).done();
        new B("CHARGE").req("dist", 6, 20).req("dmg", 4, 12).done();
        new B("VOLLEY").req("count", 2, 8).req("dmg", 3, 8).req("speed", 0.8, 2.5).done();
        new B("SUMMON").mob("mob").req("count", 2, 5).done();
        new B("LIGHTNING").req("strikes", 2, 8).req("dmg", 3, 9).req("radius", 1.5, 3).done();
        new B("PULL").req("radius", 6, 16).req("strength", 0.8, 2.5).done();
        new B("ZONE").req("radius", 2, 6).req("duration", 4, 12).req("tick_dmg", 0.5, 2.5).opt("ignite", 0, 6).status().done();
        new B("BLINK_SLAM").req("dmg", 6, 12).req("radius", 3, 8).done();
        new B("DRAIN").req("radius", 4, 10).req("dmg", 2, 6).req("heal_pct", 0.005, 0.03).done();
        new B("NOVA").req("radius", 4, 12).opt("dmg", 0, 6).opt("ignite", 0, 6).status().done();
    }

    private BossRegistry() {}

    public static Set<String> types() { return Collections.unmodifiableSet(SPECS.keySet()); }

    public static void validate(EffectSpec e, String path, List<String> problems) {
        EffectRegistry.Spec s = SPECS.get(e.type());
        if (s == null) { problems.add(path + ": unknown boss attack type '" + e.type() + "' (use " + SPECS.keySet() + ")"); return; }
        EffectRegistry.validateAgainst(s, e, path, problems);
    }
}
