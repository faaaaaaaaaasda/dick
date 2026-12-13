package net.negativesmp.core.origin;

import java.util.List;

public record OriginDef(String id, String name, String color, String tagline, String playstyle,
                        List<String> strengths, List<Weakness> weaknesses,
                        String particle, String particle2, String sound,
                        String weaponId, String weaponName, List<AbilityDef> abilities) {
    public record Weakness(String text, EffectSpec effect) {}
}
