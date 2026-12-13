package net.negativesmp.core.origin;

import java.util.List;

public record AbilityDef(String id, String origin, int slot, String name, AbilityClass cls,
                         double cooldown, String description, List<EffectSpec> effects) {
    public boolean passive() { return cls == AbilityClass.PASSIVE; }

    /** e.g. "Cooldown 8s | Dash dist 5 dmg 4". Generated from data. */
    public String statsLine() {
        StringBuilder b = new StringBuilder();
        if (cooldown > 0) b.append("Cooldown ").append(Fmt.num(cooldown)).append("s");
        for (EffectSpec e : effects) {
            if (b.length() > 0) b.append(" | ");
            b.append(e.describe());
        }
        return b.toString();
    }
}
