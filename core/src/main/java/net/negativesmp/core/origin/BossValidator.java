package net.negativesmp.core.origin;

import java.util.*;
import java.util.regex.Pattern;

/** Boss rules: stats, three phases, enough varied attacks with fair warnings, damage caps, and sane loot. */
public final class BossValidator {
    private static final Pattern ID = Pattern.compile("^[a-z][a-z0-9_]*$");

    private BossValidator() {}

    public static List<String> validateAll(List<BossDef> bosses, List<OriginDef> origins) {
        List<String> pr = new ArrayList<>();
        Set<String> originIds = new HashSet<>();
        for (OriginDef o : origins) originIds.add(o.id());
        Set<String> ids = new HashSet<>(), names = new HashSet<>(), abilityNames = new HashSet<>();
        for (BossDef b : bosses) {
            String p = "boss '" + b.id() + "'";
            if (!ID.matcher(b.id()).matches()) pr.add(p + ": id must be lowercase letters, digits and underscores");
            if (!ids.add(b.id())) pr.add(p + ": duplicate id");
            if (!names.add(b.name().toLowerCase(Locale.ROOT))) pr.add(p + ": duplicate name");
            if (!BossRegistry.ENTITIES.contains(b.entity())) pr.add(p + ": entity must be one of " + new TreeSet<>(BossRegistry.ENTITIES));
            if (!originIds.contains(b.theme())) pr.add(p + ": theme '" + b.theme() + "' is not an Origin id");
            if (!BossRegistry.COLORS.contains(b.color())) pr.add(p + ": color must be one of " + new TreeSet<>(BossRegistry.COLORS));
            if (b.description().length() < 20) pr.add(p + ": description is too short");
            if (b.health() < 300 || b.health() > 1500) pr.add(p + ": health " + Fmt.num(b.health()) + " must be between 300 and 1500");
            if (b.attack() < 6 || b.attack() > 16) pr.add(p + ": attack " + Fmt.num(b.attack()) + " must be between 6 and 16");
            if (b.armor() < 0 || b.armor() > 15) pr.add(p + ": armor " + Fmt.num(b.armor()) + " must be between 0 and 15");

            if (b.phases().size() != 2 || !(b.phases().get(0) < 1 && b.phases().get(0) > b.phases().get(1) && b.phases().get(1) > 0)) {
                pr.add(p + ": phases must be two descending health fractions between 0 and 1 (for example 0.66 and 0.33)");
            }
            if (b.phaseBuffs().size() != 2) pr.add(p + ": phaseBuffs needs exactly 2 lists (phase 2 and phase 3)");
            for (List<StatusSpec> buff : b.phaseBuffs()) {
                if (buff.isEmpty()) pr.add(p + ": a phase buff list is empty");
                for (StatusSpec s : buff) {
                    if (!EffectRegistry.STATUSES.contains(s.effect())) pr.add(p + ": phase buff status '" + s.effect() + "' is unknown");
                    if (s.amp() < 0 || s.amp() > 3) pr.add(p + ": phase buff amp must be 0 to 3");
                    if (s.dur() < 60 || s.dur() > 3600) pr.add(p + ": phase buff duration must be 60 to 3600 seconds");
                }
            }

            if (b.abilities().size() < 5 || b.abilities().size() > 8) pr.add(p + ": needs 5 to 8 abilities (has " + b.abilities().size() + ")");
            Set<String> types = new HashSet<>();
            int phase1 = 0, phase3 = 0;
            for (BossDef.Ability a : b.abilities()) {
                String ap = p + " ability '" + a.name() + "'";
                if (!abilityNames.add(a.name().toLowerCase(Locale.ROOT))) pr.add(ap + ": ability name is used by another boss ability");
                BossRegistry.validate(a.effect(), ap, pr);
                types.add(a.effect().type());
                if (a.cooldown() < 8 || a.cooldown() > 60) pr.add(ap + ": cooldown " + Fmt.num(a.cooldown()) + " must be between 8 and 60");
                if (a.fromPhase() < 1 || a.fromPhase() > 3) pr.add(ap + ": fromPhase must be 1, 2 or 3");
                if (a.fromPhase() == 1) phase1++;
                if (a.fromPhase() == 3) phase3++;
                EffectSpec e = a.effect();
                switch (e.type()) {
                    case "VOLLEY" -> { if (e.num("count", 0) * e.num("dmg", 0) > 30) pr.add(ap + ": volley total damage " + Fmt.num(e.num("count", 0) * e.num("dmg", 0)) + " is above 30"); }
                    case "LIGHTNING" -> { if (e.num("strikes", 0) * e.num("dmg", 0) > 45) pr.add(ap + ": lightning total damage is above 45"); }
                    case "ZONE" -> { if (e.num("tick_dmg", 0) * e.num("duration", 0) > 16) pr.add(ap + ": zone total damage " + Fmt.num(e.num("tick_dmg", 0) * e.num("duration", 0)) + " is above 16"); }
                    default -> { }
                }
            }
            if (phase1 < 2) pr.add(p + ": needs at least 2 abilities available in phase 1");
            if (phase3 < 1) pr.add(p + ": needs at least 1 ability that only unlocks in phase 3");
            if (types.size() < 4) pr.add(p + ": use at least 4 different attack types (uses " + types.size() + ")");

            if (b.coinsMin() < 50 || b.coinsMax() > 1000 || b.coinsMin() > b.coinsMax()) pr.add(p + ": coins must satisfy 50 <= min <= max <= 1000");
            if (b.essenceChance() < 0.05 || b.essenceChance() > 0.6) pr.add(p + ": essenceChance must be between 0.05 and 0.6");
            if (b.heartChance() < 0 || b.heartChance() > 0.05) pr.add(p + ": heartChance must be between 0 and 0.05");
        }
        return pr;
    }
}
