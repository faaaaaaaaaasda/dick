package net.negativesmp.core.origin;

import java.util.List;

/** One world boss. Numbers are data; the plugin turns them into a mob with phases, abilities, a health bar and loot. */
public record BossDef(String id, String name, String description, String entity, String theme, String color,
                      double health, double attack, double armor, List<Double> phases,
                      List<Ability> abilities, List<List<StatusSpec>> phaseBuffs,
                      int coinsMin, int coinsMax, double essenceChance, double heartChance) {

    /** type and parameters live in the EffectSpec (including "telegraph", the warning time in seconds). */
    public record Ability(String name, EffectSpec effect, double cooldown, int fromPhase) {
        public double telegraph() { return effect.num("telegraph", 1); }
    }
}
