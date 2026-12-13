package net.negativesmp.core;

import java.util.UUID;

/** Something the plugin layer should tell the player about (action bar, chat, sound, particles). */
public record ManaEvent(UUID player, Type type, int value, String detail) {
    public enum Type { MANA_GAINED, MANA_LOST, MANA_MAX, ABILITY_UNLOCKED, WEAPON_GRANTED, MANA_SHIELDED }
}
