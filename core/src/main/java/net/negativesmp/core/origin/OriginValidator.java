package net.negativesmp.core.origin;

import java.util.*;
import java.util.regex.Pattern;

/**
 * Enforces the project rules on the Origin data: exactly 10 abilities per Origin, a mix of all five ability classes,
 * real drawbacks, unique names/weapons/effects, and PvP balance caps. Returns every problem found.
 */
public final class OriginValidator {
    public static final int ABILITIES_PER_ORIGIN = 10;
    private static final Pattern COLOR = Pattern.compile("^#[0-9a-fA-F]{6}$");
    private static final Pattern ID = Pattern.compile("^[a-z][a-z0-9_]*$");

    private OriginValidator() {}

    public static List<String> validateAll(List<OriginDef> origins, int expectedOrigins) {
        List<String> pr = new ArrayList<>();
        if (origins.size() != expectedOrigins) pr.add("Expected exactly " + expectedOrigins + " Origins but found " + origins.size());
        Set<String> originIds = new HashSet<>(), abilityIds = new HashSet<>(), names = new HashSet<>(),
            weaponIds = new HashSet<>(), weaponNames = new HashSet<>(), signatures = new HashSet<>();
        for (OriginDef o : origins) {
            String w = "origin '" + o.id() + "'";
            if (!ID.matcher(o.id()).matches()) pr.add(w + ": id must be lowercase letters, digits and underscores");
            if (!originIds.add(o.id())) pr.add(w + ": duplicate Origin id");
            if (!COLOR.matcher(o.color()).matches()) pr.add(w + ": color must look like #RRGGBB (got '" + o.color() + "')");
            if (o.strengths().size() < 2) pr.add(w + ": needs at least 2 strengths");
            if (!weaponIds.add(o.weaponId())) pr.add(w + ": weapon id '" + o.weaponId() + "' is used by another Origin");
            if (!weaponNames.add(o.weaponName().toLowerCase(Locale.ROOT))) pr.add(w + ": weapon name '" + o.weaponName() + "' is used by another Origin");

            if (o.weaknesses().size() < 2) pr.add(w + ": needs at least 2 weaknesses (has " + o.weaknesses().size() + ")");
            int wi = 0;
            for (OriginDef.Weakness wk : o.weaknesses()) {
                String wp = w + " weaknesses[" + wi++ + "]";
                if (wk.effect() == null) continue;
                EffectRegistry.validate(wk.effect(), wp + ".effect", pr);
                if (!EffectRegistry.isPassiveType(wk.effect().type())) pr.add(wp + ": a weakness must use a passive (P_*) effect");
                else if (!isPenalty(wk.effect())) pr.add(wp + ": this effect is not actually a drawback (check mult/amount/status)");
            }

            if (o.abilities().size() != ABILITIES_PER_ORIGIN) {
                pr.add(w + ": must have exactly " + ABILITIES_PER_ORIGIN + " abilities (has " + o.abilities().size() + ")");
            }
            EnumSet<AbilityClass> seen = EnumSet.noneOf(AbilityClass.class);
            for (int i = 0; i < o.abilities().size(); i++) {
                AbilityDef a = o.abilities().get(i);
                String ap = w + " ability '" + a.name() + "'";
                if (a.slot() != i + 1) pr.add(ap + ": slot is " + a.slot() + " but it is number " + (i + 1) + " in the list");
                if (!a.id().startsWith(o.id() + "_")) pr.add(ap + ": id '" + a.id() + "' must start with '" + o.id() + "_'");
                if (!abilityIds.add(a.id())) pr.add(ap + ": duplicate ability id '" + a.id() + "'");
                if (!names.add(a.name().toLowerCase(Locale.ROOT))) pr.add(ap + ": ability name is used more than once across Origins");
                if (a.description().length() < 20) pr.add(ap + ": description is too short");
                seen.add(a.cls());
                checkAbility(a, ap, pr);
                if (!a.effects().isEmpty() && !signatures.add(signature(a))) pr.add(ap + ": identical effects to another ability (abilities must be unique)");
            }
            for (AbilityClass c : AbilityClass.values()) if (!seen.contains(c)) pr.add(w + ": has no " + c + " ability");
        }
        return pr;
    }

    private static String signature(AbilityDef a) {
        StringBuilder b = new StringBuilder();
        for (EffectSpec e : a.effects()) b.append(e.type()).append(new TreeMap<>(e.params())).append(';');
        return b.toString();
    }

    static boolean isPenalty(EffectSpec e) {
        return switch (e.type()) {
            case "P_DMG_TAKEN" -> e.num("mult", 1) > 1;
            case "P_DMG_DEALT" -> e.num("mult", 1) < 1;
            case "P_ATTR" -> e.num("amount", 0) < 0;
            case "P_ENV" -> !e.statuses("status").isEmpty() && e.statuses("status").stream().allMatch(s -> EffectRegistry.DEBUFFS.contains(s.effect()));
            default -> false;
        };
    }

    static double damage(EffectSpec e) {
        double ignite = e.num("ignite", 0) * 0.5;
        return switch (e.type()) {
            case "DASH" -> e.num("dmg", 0);
            case "LEAP" -> e.num("slam_dmg", 0);
            case "PROJECTILE", "BEAM", "BURST", "CONE" -> e.num("dmg", 0) + ignite;
            case "ZONE", "TRAIL" -> e.num("tick_dmg", 0) * e.num("duration", 0) + ignite;
            case "LIGHTNING" -> e.num("dmg", 0) * (1 + 0.6 * e.num("chain", 0));
            case "LIFE_DRAIN" -> e.num("dmg", 0);
            default -> 0;
        };
    }

    static double heal(EffectSpec e) {
        return switch (e.type()) {
            case "HEAL" -> e.num("amount", 0);
            case "LIFE_DRAIN" -> e.num("dmg", 0) * e.num("heal_ratio", 0);
            default -> 0;
        };
    }

    private static void checkAbility(AbilityDef a, String ap, List<String> pr) {
        if (a.effects().isEmpty()) { pr.add(ap + ": has no effects"); return; }
        int ei = 0;
        for (EffectSpec e : a.effects()) EffectRegistry.validate(e, ap + ".effects[" + ei++ + "]", pr);

        if (a.passive()) {
            if (a.cooldown() != 0) pr.add(ap + ": passives must have cooldown 0");
            for (EffectSpec e : a.effects()) {
                if (!EffectRegistry.isPassiveType(e.type())) pr.add(ap + ": passive abilities may only use P_* effects (found " + e.type() + ")");
                else if (isPenalty(e)) pr.add(ap + ": a passive ability must help the player, but " + e.type() + " is a drawback (put drawbacks under weaknesses)");
                for (StatusSpec s : e.statuses("target_status")) if (s.dur() > 6) pr.add(ap + ": on-hit status " + s.effect() + " lasts " + Fmt.num(s.dur()) + "s, max 6s");
                for (StatusSpec s : e.statuses("self_status")) if (s.dur() > 6) pr.add(ap + ": on-hit self status " + s.effect() + " lasts " + Fmt.num(s.dur()) + "s, max 6s");
            }
            return;
        }

        double cd = a.cooldown();
        if (cd < 5 || cd > 300) pr.add(ap + ": cooldown " + Fmt.num(cd) + "s must be between 5 and 300");
        if (a.slot() == ABILITIES_PER_ORIGIN && cd < 90) pr.add(ap + ": slot 10 is the ultimate and needs a cooldown of at least 90s (has " + Fmt.num(cd) + ")");

        double damage = 0, heal = 0;
        boolean offense = false, defense = false, movement = false;
        for (EffectSpec e : a.effects()) {
            if (EffectRegistry.isPassiveType(e.type())) { pr.add(ap + ": active abilities cannot use passive effect " + e.type()); continue; }
            damage += damage(e);
            heal += heal(e);
            switch (e.type()) {
                case "SUMMON" -> offense = true;
                case "HEAL", "SHIELD", "REFLECT", "INVULN", "CLEANSE", "DECOY" -> defense = true;
                case "DASH", "BLINK", "LEAP", "SWAP", "REWIND" -> movement = true;
                case "SELF_BUFF" -> {
                    for (StatusSpec s : e.statuses("status")) {
                        if (EffectRegistry.DEFENSIVE_BUFFS.contains(s.effect())) defense = true;
                        if (EffectRegistry.MOBILITY_BUFFS.contains(s.effect())) movement = true;
                    }
                }
                default -> { }
            }
            double durCap = 0.6 * cd;
            for (String key : new String[]{"duration", "seconds"}) {
                if (e.params().containsKey(key) && e.num(key, 0) > durCap) {
                    pr.add(ap + ": " + e.type() + " " + key + " " + Fmt.num(e.num(key, 0)) + "s is longer than 60% of the cooldown (" + Fmt.num(durCap) + "s), which would give near-permanent uptime");
                }
            }
            for (String key : new String[]{"status"}) {
                for (StatusSpec s : e.statuses(key)) {
                    double cap = Math.min(12, durCap);
                    if (s.dur() > cap) pr.add(ap + ": status " + s.effect() + " lasts " + Fmt.num(s.dur()) + "s but at most " + Fmt.num(cap) + "s is allowed for a " + Fmt.num(cd) + "s cooldown");
                }
            }
            if (e.type().equals("INVULN") && cd < 45) pr.add(ap + ": INVULN needs a cooldown of at least 45s");
            if (e.type().equals("REWIND") && cd < 45) pr.add(ap + ": REWIND needs a cooldown of at least 45s");
            if (e.type().equals("REFLECT") && cd < 25) pr.add(ap + ": REFLECT needs a cooldown of at least 25s");
            if (e.type().equals("SHIELD") && e.num("absorb", 0) > 0.4 * cd) pr.add(ap + ": SHIELD absorb " + Fmt.num(e.num("absorb", 0)) + " is above 40% of the cooldown in seconds (" + Fmt.num(0.4 * cd) + ")");
        }
        offense = offense || damage > 0;

        double dmgCap = Math.min(14, 3 + 0.5 * cd);
        if (damage > dmgCap + 1e-9) pr.add(ap + ": total damage " + Fmt.num(damage) + " is above the cap of " + Fmt.num(dmgCap) + " for a " + Fmt.num(cd) + "s cooldown");
        double healCap = Math.min(8, Math.max(2, 0.3 * cd));
        if (heal > healCap + 1e-9) pr.add(ap + ": total healing " + Fmt.num(heal) + " is above the cap of " + Fmt.num(healCap) + " for a " + Fmt.num(cd) + "s cooldown");

        switch (a.cls()) {
            case OFFENSE -> { if (!offense) pr.add(ap + ": marked OFFENSE but deals no damage and summons nothing"); }
            case DEFENSE -> { if (!defense) pr.add(ap + ": marked DEFENSE but has no shield, heal, reflect, invulnerability, cleanse, decoy or defensive buff"); }
            case MOVEMENT -> { if (!movement) pr.add(ap + ": marked MOVEMENT but has no dash, blink, leap, swap, rewind or movement buff"); }
            default -> { }
        }
    }
}
