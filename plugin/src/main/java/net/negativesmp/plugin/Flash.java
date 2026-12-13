package net.negativesmp.plugin;

import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Short action-bar messages (errors, cooldowns). The HUD pauses for a moment so they are not overwritten instantly. */
final class Flash {
    private static final Map<UUID, Long> UNTIL = new ConcurrentHashMap<>();

    private Flash() {}

    static void send(Player p, Component c) {
        p.sendActionBar(c);
        UNTIL.put(p.getUniqueId(), System.currentTimeMillis() + 2000);
    }

    static boolean held(Player p) {
        Long u = UNTIL.get(p.getUniqueId());
        return u != null && System.currentTimeMillis() < u;
    }

    static void clear(UUID id) { UNTIL.remove(id); }
}
