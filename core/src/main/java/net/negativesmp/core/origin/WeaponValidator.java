package net.negativesmp.core.origin;

import java.util.*;

/** Weapon rules: one weapon per Origin, damage/speed/dps limits, and the same ability caps the Origin abilities obey. */
public final class WeaponValidator {
    public static final Set<String> RARITIES = Set.of("CURSED", "ABYSSAL", "MYTHIC");
    public static final Set<String> SHAPES = Set.of("sword", "greatsword", "dagger", "katana", "rapier", "scythe", "spear", "halberd",
        "maul", "trident", "glaive", "khopesh", "claws", "cleaver", "scepter", "crescent");

    private WeaponValidator() {}

    public static List<String> validateAll(List<WeaponDef> weapons, List<OriginDef> origins) {
        List<String> pr = new ArrayList<>();
        Map<String, OriginDef> byOrigin = new HashMap<>();
        for (OriginDef o : origins) byOrigin.put(o.id(), o);
        if (weapons.size() != origins.size()) pr.add("Expected one weapon per Origin (" + origins.size() + ") but found " + weapons.size());
        Set<String> ids = new HashSet<>(), names = new HashSet<>(), origins2 = new HashSet<>(), specials = new HashSet<>(), sigs = new HashSet<>(), shapes = new HashSet<>();
        for (WeaponDef w : weapons) {
            String p = "weapon '" + w.id() + "'";
            if (!ids.add(w.id())) pr.add(p + ": duplicate weapon id");
            if (!names.add(w.name().toLowerCase(Locale.ROOT))) pr.add(p + ": duplicate weapon name");
            if (!specials.add(w.specialName().toLowerCase(Locale.ROOT))) pr.add(p + ": special name used by another weapon");
            OriginDef o = byOrigin.get(w.origin());
            if (o == null) pr.add(p + ": origin '" + w.origin() + "' does not exist");
            else {
                if (!origins2.add(w.origin())) pr.add(p + ": Origin '" + w.origin() + "' already has a weapon");
                if (!o.weaponId().equals(w.id())) pr.add(p + ": Origin file lists weapon id '" + o.weaponId() + "' for " + o.id());
                if (!o.weaponName().equals(w.name())) pr.add(p + ": Origin file lists weapon name '" + o.weaponName() + "' for " + o.id());
            }
            if (!RARITIES.contains(w.rarity())) pr.add(p + ": rarity must be one of " + new TreeSet<>(RARITIES));
            if (!SHAPES.contains(w.shape())) pr.add(p + ": shape must be one of " + new TreeSet<>(SHAPES));
            shapes.add(w.shape());
            if (w.description().length() < 20) pr.add(p + ": description is too short");
            if (w.damage() < 4 || w.damage() > 10.5) pr.add(p + ": damage " + Fmt.num(w.damage()) + " must be between 4 and 10.5");
            if (w.attackSpeed() < 0.7 || w.attackSpeed() > 2.0) pr.add(p + ": attack speed " + Fmt.num(w.attackSpeed()) + " must be between 0.7 and 2");
            if (w.dps() > 14) pr.add(p + ": damage x speed = " + Fmt.num(w.dps()) + " is above the 14 limit");
            double cd = w.specialCooldown();
            if (cd < 20 || cd > 120) pr.add(p + ": special cooldown " + Fmt.num(cd) + "s must be between 20 and 120");
            if (w.special().isEmpty()) pr.add(p + ": special has no effects");
            double damage = 0, heal = 0;
            int i = 0;
            for (EffectSpec e : w.special()) {
                String ep = p + ".special.effects[" + i++ + "]";
                EffectRegistry.validate(e, ep, pr);
                if (EffectRegistry.isPassiveType(e.type())) pr.add(ep + ": a weapon special cannot use passive effects");
                damage += OriginValidator.damage(e);
                heal += OriginValidator.heal(e);
                for (String key : new String[]{"duration", "seconds"}) {
                    if (e.params().containsKey(key) && e.num(key, 0) > 0.6 * cd) pr.add(ep + ": " + key + " is longer than 60% of the cooldown");
                }
                for (StatusSpec s : e.statuses("status")) if (s.dur() > Math.min(12, 0.6 * cd)) pr.add(ep + ": status " + s.effect() + " lasts too long for this cooldown");
                if (e.type().equals("INVULN") || e.type().equals("REWIND")) { if (cd < 45) pr.add(ep + ": " + e.type() + " needs a cooldown of at least 45s"); }
                if (e.type().equals("SHIELD") && e.num("absorb", 0) > 0.4 * cd) pr.add(ep + ": SHIELD absorb too high for this cooldown");
            }
            if (damage > Math.min(14, 3 + 0.5 * cd) + 1e-9) pr.add(p + ": special damage " + Fmt.num(damage) + " is above the cap for a " + Fmt.num(cd) + "s cooldown");
            if (heal > Math.min(8, Math.max(2, 0.3 * cd)) + 1e-9) pr.add(p + ": special healing " + Fmt.num(heal) + " is above the cap for a " + Fmt.num(cd) + "s cooldown");
            StringBuilder sig = new StringBuilder();
            for (EffectSpec e : w.special()) sig.append(e.type()).append(new TreeMap<>(e.params())).append(';');
            if (!sigs.add(sig.toString())) pr.add(p + ": special is identical to another weapon's special");

            if (w.hitChance() < 0.05 || w.hitChance() > 0.35) pr.add(p + ": on-hit chance must be between 0.05 and 0.35");
            if (w.hitIgnite() < 0 || w.hitIgnite() > 4) pr.add(p + ": on-hit ignite must be 0 to 4 seconds");
            if (w.hitIgnite() == 0 && w.hitTarget().isEmpty() && w.hitSelf().isEmpty()) pr.add(p + ": on-hit does nothing");
            for (StatusSpec s : w.hitTarget()) { statusOk(s, p + " on-hit target", pr); }
            for (StatusSpec s : w.hitSelf()) { statusOk(s, p + " on-hit self", pr); }
        }
        if (shapes.size() < 14) pr.add("Weapons should look distinct: only " + shapes.size() + " different shapes used");
        return pr;
    }

    private static void statusOk(StatusSpec s, String where, List<String> pr) {
        if (!EffectRegistry.STATUSES.contains(s.effect())) pr.add(where + ": unknown status '" + s.effect() + "'");
        if (s.amp() < 0 || s.amp() > 3) pr.add(where + ": amp must be 0 to 3");
        if (s.dur() <= 0 || s.dur() > 6) pr.add(where + ": " + s.effect() + " duration must be above 0 and at most 6s");
    }
}
