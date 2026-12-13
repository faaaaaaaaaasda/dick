package net.negativesmp.plugin;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;

/** /spawn with a short warm-up, and a one-command dark-fantasy spawn platform for admins. */
final class Spawn {
    private final NegativePlugin plugin;

    Spawn(NegativePlugin plugin) { this.plugin = plugin; }

    void teleport(Player p) {
        PlayerData d = plugin.data(p);
        if (d != null && plugin.pvp.inCombat(d)) { p.sendMessage(Msg.err("You cannot use /spawn while in combat.")); return; }
        if (plugin.arenas.inSession(p)) { p.sendMessage(Msg.err("Use /arena leave first.")); return; }
        Location start = p.getLocation().clone();
        int secs = plugin.getConfig().getInt("spawn.warmup-seconds", 5);
        p.sendMessage(Msg.info("Teleporting to spawn in " + secs + " seconds. Do not move."));
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;
            if (p.getLocation().distanceSquared(start) > 1.0) { p.sendMessage(Msg.err("Teleport cancelled because you moved.")); return; }
            PlayerData cur = plugin.data(p);
            if (cur != null && plugin.pvp.inCombat(cur)) { p.sendMessage(Msg.err("Teleport cancelled: you are in combat.")); return; }
            World w = plugin.getServer().getWorld(plugin.getConfig().getString("spawn.world", "world"));
            if (w == null) w = plugin.getServer().getWorlds().get(0);
            p.teleport(w.getSpawnLocation().add(0.5, 0, 0.5));
            Fx.particles(p.getLocation().add(0, 1, 0), "PORTAL", 40, 0.6);
        }, secs * 20L);
    }

    /** Builds a circular dark-fantasy platform centred on the player and makes it the world spawn. */
    void build(Player p) {
        Location c = p.getLocation();
        World w = c.getWorld();
        int cx = c.getBlockX(), cy = c.getBlockY() - 1, cz = c.getBlockZ(), r = 14;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d > r) continue;
                Material floor = d <= 3 ? Material.CHISELED_POLISHED_BLACKSTONE : (d >= 12 ? Material.CRYING_OBSIDIAN : Material.POLISHED_BLACKSTONE_BRICKS);
                w.getBlockAt(cx + dx, cy, cz + dz).setType(floor);
                for (int dy = 1; dy <= 8; dy++) w.getBlockAt(cx + dx, cy + dy, cz + dz).setType(Material.AIR);
            }
        }
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * i / 4;
            int px = cx + (int) Math.round(Math.cos(a) * 10), pz = cz + (int) Math.round(Math.sin(a) * 10);
            for (int dy = 1; dy <= 5; dy++) w.getBlockAt(px, cy + dy, pz).setType(Material.CHISELED_POLISHED_BLACKSTONE);
            w.getBlockAt(px, cy + 6, pz).setType(Material.SOUL_LANTERN);
        }
        w.getBlockAt(cx, cy + 1, cz).setType(Material.SOUL_CAMPFIRE);
        w.setSpawnLocation(new Location(w, cx + 0.5, cy + 1, cz + 3.5));
        p.sendMessage(Msg.ok("Spawn platform built and set as the world spawn. Spawn protection and /claim limits now centre on it."));
    }
}
