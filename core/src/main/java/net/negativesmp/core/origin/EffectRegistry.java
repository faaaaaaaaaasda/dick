package net.negativesmp.core.origin;

import java.util.*;

/**
 * The closed set of effect building blocks and the legal range of every parameter.
 * Every one of the 200 abilities is made only from these, so each type needs implementing (and testing) once.
 * Names for statuses, attributes, mobs and conditions are vanilla ids; the Bukkit layer must re-check them
 * against the real 1.21.11 API at startup (they cannot be verified in this offline sandbox).
 */
public final class EffectRegistry {
    public enum Kind { NUM, BOOL, ENUM, STATUSES, STATUSES_CONT }

    public record Param(String name, Kind kind, double min, double max, boolean required, Set<String> allowed) {}

    public record Spec(String type, boolean passive, Map<String, Param> params) {}

    public static final Set<String> STATUSES = Set.of(
        "speed", "slowness", "haste", "mining_fatigue", "strength", "jump_boost", "nausea", "regeneration", "resistance",
        "fire_resistance", "water_breathing", "invisibility", "blindness", "night_vision", "hunger", "weakness", "poison",
        "wither", "health_boost", "absorption", "saturation", "glowing", "levitation", "slow_falling", "dolphins_grace", "darkness");
    public static final Set<String> DEBUFFS = Set.of(
        "slowness", "mining_fatigue", "nausea", "blindness", "hunger", "weakness", "poison", "wither", "glowing", "levitation", "darkness");
    public static final Set<String> DEFENSIVE_BUFFS = Set.of("resistance", "absorption", "regeneration", "health_boost", "fire_resistance");
    public static final Set<String> MOBILITY_BUFFS = Set.of("speed", "jump_boost", "slow_falling", "dolphins_grace");
    public static final Set<String> CAUSES = Set.of(
        "FIRE", "FALL", "EXPLOSION", "MAGIC", "PROJECTILE", "DROWNING", "LIGHTNING", "FREEZE", "MELEE", "POISON", "WITHER");
    public static final Set<String> CONDITIONS = Set.of(
        "NIGHT", "DAY", "LOW_HP", "FULL_HP", "SNEAKING", "SPRINTING", "IN_WATER", "NOT_IN_WATER", "IN_RAIN", "IN_SUNLIGHT",
        "IN_DARKNESS", "ON_FIRE", "IN_NETHER", "IN_END", "AIRBORNE", "ON_SAND", "IN_SNOW", "UNDERGROUND", "THUNDERSTORM");
    public static final Set<String> MOBS = Set.of(
        "ZOMBIE", "SKELETON", "WOLF", "VEX", "IRON_GOLEM", "SILVERFISH", "ENDERMITE", "BEE", "SNOW_GOLEM", "SPIDER", "HUSK", "STRAY", "DROWNED");
    /** attribute -> {min, max} for the amount (ADD in hit points / attribute units, MULT as a fraction). */
    public static final Map<String, double[]> ATTRIBUTES = Map.of(
        "max_health", new double[]{-8, 10},
        "movement_speed", new double[]{-0.3, 0.3},
        "armor", new double[]{-6, 8},
        "armor_toughness", new double[]{0, 6},
        "attack_damage", new double[]{-2, 3},
        "knockback_resistance", new double[]{0, 0.8},
        "jump_strength", new double[]{-0.3, 0.5},
        "safe_fall_distance", new double[]{0, 20},
        "step_height", new double[]{0, 1});

    private static final Map<String, Spec> SPECS = new LinkedHashMap<>();

    private static final class B {
        final String type; final boolean passive; final Map<String, Param> p = new LinkedHashMap<>();
        B(String type, boolean passive) { this.type = type; this.passive = passive; }
        B req(String n, double lo, double hi) { p.put(n, new Param(n, Kind.NUM, lo, hi, true, null)); return this; }
        B opt(String n, double lo, double hi) { p.put(n, new Param(n, Kind.NUM, lo, hi, false, null)); return this; }
        B flag(String n) { p.put(n, new Param(n, Kind.BOOL, 0, 0, false, null)); return this; }
        B en(String n, boolean required, Set<String> allowed) { p.put(n, new Param(n, Kind.ENUM, 0, 0, required, allowed)); return this; }
        B st(String n, boolean required) { p.put(n, new Param(n, Kind.STATUSES, 0, 0, required, null)); return this; }
        B stc(String n, boolean required) { p.put(n, new Param(n, Kind.STATUSES_CONT, 0, 0, required, null)); return this; }
        void done() { SPECS.put(type, new Spec(type, passive, Collections.unmodifiableMap(p))); }
    }

    static {
        // ---- active effects
        new B("DASH", false).req("dist", 2, 14).opt("dmg", 0, 8).opt("invuln", 0, 1).done();
        new B("BLINK", false).req("range", 3, 20).done();
        new B("LEAP", false).req("up", 0.4, 2).opt("fwd", 0, 2).opt("slam_radius", 0, 6).opt("slam_dmg", 0, 10).done();
        new B("PROJECTILE", false).req("dmg", 0, 10).req("speed", 0.6, 3).req("range", 6, 40).opt("radius", 0, 4).opt("ignite", 0, 10).st("status", false).done();
        new B("BEAM", false).req("dmg", 1, 10).req("range", 5, 30).flag("pierce").opt("ignite", 0, 10).st("status", false).done();
        new B("BURST", false).req("radius", 2, 10).opt("dmg", 0, 10).opt("kb", 0, 3).opt("ignite", 0, 10).st("status", false).done();
        new B("CONE", false).req("range", 3, 14).req("angle", 20, 120).opt("dmg", 0, 10).opt("kb", 0, 3).opt("ignite", 0, 10).st("status", false).done();
        new B("ZONE", false).req("radius", 2, 8).req("duration", 2, 12).opt("tick_dmg", 0, 2).opt("ignite", 0, 10)
            .en("at", false, Set.of("SELF", "TARGET")).st("status", false).done();
        new B("SELF_BUFF", false).st("status", true).done();
        new B("AREA_DEBUFF", false).req("radius", 3, 12).st("status", true).done();
        new B("HEAL", false).req("amount", 1, 8).opt("radius", 0, 8).done();
        new B("SHIELD", false).req("absorb", 2, 10).req("duration", 3, 15).done();
        new B("REFLECT", false).req("duration", 1, 4).req("ratio", 0.2, 0.6).done();
        new B("INVULN", false).req("duration", 0.5, 2).done();
        new B("PULL", false).req("radius", 3, 12).req("strength", 0.5, 2.5).done();
        new B("PUSH", false).req("radius", 2, 8).req("strength", 0.5, 3).done();
        new B("SUMMON", false).en("mob", true, MOBS).req("count", 1, 4).req("duration", 8, 30).done();
        new B("MARK", false).req("range", 5, 30).req("duration", 4, 12).req("bonus_pct", 10, 40).done();
        new B("CLEANSE", false).done();
        new B("LIFE_DRAIN", false).req("radius", 2, 8).req("dmg", 1, 8).req("heal_ratio", 0.2, 1).done();
        new B("SWAP", false).req("range", 5, 20).done();
        new B("DECOY", false).req("duration", 2, 8).done();
        new B("ROOT", false).req("range", 4, 20).req("duration", 0.5, 3).done();
        new B("REWIND", false).req("seconds", 3, 8).done();
        new B("LIGHTNING", false).req("range", 5, 30).req("dmg", 2, 10).opt("chain", 0, 3).done();
        new B("LAUNCH", false).req("range", 3, 15).req("up", 0.5, 2).done();
        new B("TRAIL", false).req("duration", 2, 8).opt("tick_dmg", 0, 1.5).opt("ignite", 0, 10).st("status", false).done();
        // ---- passive effects
        new B("P_ATTR", true).en("attribute", true, ATTRIBUTES.keySet()).req("amount", -10, 10).en("op", false, Set.of("ADD", "MULT")).done();
        new B("P_DMG_TAKEN", true).en("cause", true, CAUSES).req("mult", 0, 2).done();
        new B("P_DMG_DEALT", true).en("condition", true, CONDITIONS).req("mult", 0.7, 1.4).done();
        new B("P_ON_HIT", true).req("chance", 0.05, 0.5).st("target_status", false).st("self_status", false).done();
        new B("P_ENV", true).en("condition", true, CONDITIONS).stc("status", true).done();
        new B("P_ON_KILL", true).opt("heal", 0, 8).st("status", false).done();
        new B("P_LOW_HP", true).req("threshold", 0.15, 0.5).st("status", true).req("internal_cd", 30, 300).done();
        new B("P_REGEN", true).en("condition", true, CONDITIONS).req("hp_per_sec", 0.05, 0.5).done();
        new B("P_AURA", true).req("radius", 3, 8).stc("status", true).en("target", true, Set.of("ALLY", "ENEMY")).done();
    }

    private EffectRegistry() {}

    public static Spec spec(String type) { return SPECS.get(type); }
    public static Set<String> types() { return Collections.unmodifiableSet(SPECS.keySet()); }
    public static boolean isPassiveType(String type) { Spec s = SPECS.get(type); return s != null && s.passive(); }

    /** Checks one effect against its spec and appends human-readable problems. */
    public static void validate(EffectSpec e, String path, List<String> problems) {
        Spec s = SPECS.get(e.type());
        if (s == null) {
            problems.add(path + ": unknown effect type '" + e.type() + "'");
            return;
        }
        validateAgainst(s, e, path, problems);
    }

    /** Validates an effect against any Spec (used by the boss ability table too). */
    public static void validateAgainst(Spec s, EffectSpec e, String path, List<String> problems) {
        for (String k : e.params().keySet()) {
            if (!s.params().containsKey(k)) problems.add(path + ": unknown parameter '" + k + "' for " + e.type());
        }
        for (Param p : s.params().values()) {
            Object v = e.params().get(p.name());
            String where = path + "." + p.name();
            if (v == null) {
                if (p.required()) problems.add(where + ": missing required parameter");
                continue;
            }
            switch (p.kind()) {
                case NUM -> {
                    if (!(v instanceof Number n)) problems.add(where + ": must be a number");
                    else if (n.doubleValue() < p.min() || n.doubleValue() > p.max()) {
                        problems.add(where + ": " + Fmt.num(n.doubleValue()) + " is outside the allowed range " + Fmt.num(p.min()) + " to " + Fmt.num(p.max()));
                    }
                }
                case BOOL -> { if (!(v instanceof Boolean)) problems.add(where + ": must be true or false"); }
                case ENUM -> {
                    if (!(v instanceof String str) || !p.allowed().contains(str)) {
                        problems.add(where + ": must be one of " + new TreeSet<>(p.allowed()) + " (got '" + v + "')");
                    }
                }
                case STATUSES, STATUSES_CONT -> validateStatuses(v, p.kind() == Kind.STATUSES_CONT, where, problems);
            }
        }
        if (e.type().equals("P_ATTR") && e.params().get("attribute") instanceof String a && ATTRIBUTES.containsKey(a)
            && e.params().get("amount") instanceof Number amt) {
            double[] r = ATTRIBUTES.get(a);
            if (amt.doubleValue() < r[0] || amt.doubleValue() > r[1]) {
                problems.add(path + ".amount: " + Fmt.num(amt.doubleValue()) + " is outside the allowed range for " + a + " (" + Fmt.num(r[0]) + " to " + Fmt.num(r[1]) + ")");
            }
        }
        if (e.type().equals("P_ON_HIT") && e.statuses("target_status").isEmpty() && e.statuses("self_status").isEmpty()) {
            problems.add(path + ": P_ON_HIT needs target_status or self_status");
        }
        if (e.type().equals("P_ON_KILL") && e.num("heal", 0) <= 0 && e.statuses("status").isEmpty()) {
            problems.add(path + ": P_ON_KILL needs heal or status");
        }
    }

    private static void validateStatuses(Object v, boolean continuous, String where, List<String> problems) {
        if (!(v instanceof List<?> l) || l.isEmpty()) {
            problems.add(where + ": must be a non-empty list of statuses");
            return;
        }
        int idx = 0;
        for (Object o : l) {
            String w = where + "[" + idx++ + "]";
            if (!(o instanceof Map<?, ?> m)) { problems.add(w + ": must be an object"); continue; }
            for (Object k : m.keySet()) {
                if (!"effect".equals(k) && !"amp".equals(k) && !"dur".equals(k)) problems.add(w + ": unknown key '" + k + "'");
            }
            if (!(m.get("effect") instanceof String eff) || !STATUSES.contains(eff)) {
                problems.add(w + ".effect: '" + m.get("effect") + "' is not a known status");
            }
            if (!(m.get("amp") instanceof Number amp) || amp.intValue() < 0 || amp.intValue() > 3) {
                problems.add(w + ".amp: must be a whole number from 0 to 3");
            }
            Object d = m.get("dur");
            if (d == null) {
                if (!continuous) problems.add(w + ".dur: duration in seconds is required here");
            } else if (!(d instanceof Number dn) || dn.doubleValue() <= 0 || dn.doubleValue() > 12) {
                problems.add(w + ".dur: must be a number of seconds above 0 and at most 12");
            }
        }
    }
}
