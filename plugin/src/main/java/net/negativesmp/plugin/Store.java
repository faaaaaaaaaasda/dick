package net.negativesmp.plugin;

import net.negativesmp.core.PlayerProfile;
import net.negativesmp.core.WeaponLedger;
import net.negativesmp.core.origin.Json;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** JSON files in the plugin folder: players/<uuid>.json, ledger.json, teams.json, claims.json. Writes are atomic. */
final class Store {
    private final JavaPlugin plugin;
    private final File playerDir;

    Store(JavaPlugin plugin) {
        this.plugin = plugin;
        this.playerDir = new File(plugin.getDataFolder(), "players");
        playerDir.mkdirs();
    }

    PlayerData load(UUID id) {
        File f = new File(playerDir, id + ".json");
        if (f.isFile()) {
            try {
                @SuppressWarnings("unchecked") Map<String, ?> m = (Map<String, ?>) Json.parse(Files.readString(f.toPath(), StandardCharsets.UTF_8));
                return PlayerData.fromMap(m);
            } catch (IOException | RuntimeException ex) {
                File bad = new File(playerDir, id + ".json.corrupt-" + System.currentTimeMillis());
                f.renameTo(bad);
                plugin.getLogger().severe("Player file for " + id + " was unreadable (" + ex.getMessage() + "). Moved to " + bad.getName() + " and started a fresh profile.");
            }
        }
        return new PlayerData(new PlayerProfile(id));
    }

    void save(PlayerData d) {
        try {
            writeAtomic(new File(playerDir, d.profile.id() + ".json"), Json.write(d.toMap()));
        } catch (IOException ex) {
            plugin.getLogger().severe("Could not save " + d.profile.id() + ": " + ex.getMessage());
        }
    }

    List<PlayerData> loadAll() {
        List<PlayerData> out = new ArrayList<>();
        File[] files = playerDir.listFiles((dir, n) -> n.endsWith(".json"));
        if (files == null) return out;
        for (File f : files) {
            try {
                out.add(load(UUID.fromString(f.getName().substring(0, f.getName().length() - 5))));
            } catch (IllegalArgumentException ignored) { }
        }
        return out;
    }

    void loadLedger(WeaponLedger ledger) {
        Object o = readJson("ledger.json");
        if (o instanceof List<?> l) {
            List<Map<?, ?>> maps = new ArrayList<>();
            for (Object x : l) if (x instanceof Map<?, ?> m) maps.add(m);
            ledger.restore(maps);
        }
    }

    void saveLedger(WeaponLedger ledger) { writeJson("ledger.json", ledger.snapshot()); }

    Object readJson(String name) {
        File f = new File(plugin.getDataFolder(), name);
        if (!f.isFile()) return null;
        try {
            return Json.parse(Files.readString(f.toPath(), StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException ex) {
            plugin.getLogger().severe(name + " is unreadable: " + ex.getMessage());
            return null;
        }
    }

    void writeJson(String name, Object data) {
        try {
            plugin.getDataFolder().mkdirs();
            writeAtomic(new File(plugin.getDataFolder(), name), Json.write(data));
        } catch (IOException ex) {
            plugin.getLogger().severe("Could not save " + name + ": " + ex.getMessage());
        }
    }

    private static void writeAtomic(File f, String text) throws IOException {
        File tmp = new File(f.getPath() + ".tmp");
        Files.writeString(tmp.toPath(), text, StandardCharsets.UTF_8);
        try {
            Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException ex) {
            Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
