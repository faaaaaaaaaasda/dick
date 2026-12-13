package net.negativesmp.core.origin;

import java.util.List;

/** One exclusive Origin weapon. All numbers are data; the plugin turns them into an item plus a special ability. */
public record WeaponDef(String id, String origin, String name, String shape, String rarity,
                        double damage, double attackSpeed, String description,
                        String specialName, double specialCooldown, List<EffectSpec> special,
                        double hitChance, double hitIgnite, List<StatusSpec> hitTarget, List<StatusSpec> hitSelf) {

    public double dps() { return damage * attackSpeed; }

    public String statsLine() {
        StringBuilder b = new StringBuilder("Damage " + Fmt.num(damage) + " | Speed " + Fmt.num(attackSpeed));
        b.append(" | ").append(specialName).append(" (").append(Fmt.num(specialCooldown)).append("s)");
        return b.toString();
    }
}
