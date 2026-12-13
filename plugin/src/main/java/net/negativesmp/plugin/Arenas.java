package net.negativesmp.plugin;

import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerMoveEvent;

import java.util.*;

/** PvP arenas: admin-defined boxes with spawn points. Practice sessions and tournaments never touch mana, coins or inventory. */
final class Arenas implements Listener {
    record Arena(String name, String world, List<double[]> spawns, double[] min, double[] max) {}

    static final class Session {
        final String arena;
        final Location back;
        final boolean tournament;
        int kills;
        Session(String arena, Location back, boolean tournament) { this.arena = arena; this.back = back; this.tournament = tournament; }
    }

    private final NegativePlugin plugin;
    final Map<String, Arena> arenas = new LinkedHashMap<>();
    final Map<UUID, Session> sessions = new HashMap<>();
    private final Map<UUID, Location> pendingReturn = new HashMap<>();
    private final Random rnd = new Random();

    Arenas(NegativePlugin plugin) { this.plugin = plugin; }

    // ------------------------------------------------------------------ persistence

    void load() {
        arenas.clear();
        if (!(plugin.store.readJson("arenas.json") instanceof List<?> l)) return;
        for (Object o : l) {
            if (!(o instanceof Map<?, ?> m)) continue;
            try {
                List<double[]> spawns = new ArrayList<>();
                if (m.get("spawns") instanceof List<?> sl) for (Object s : sl) spawns.add(arr(s, 4));
                Arena a = new Arena(String.valueOf(m.get("name")), String.valueOf(m.get("world")), spawns, arr(m.get("min"), 3), arr(m.get("max"), 3));
                arenas.put(a.name().toLowerCase(Locale.ROOT), a);
            } catch (RuntimeException ignored) { }
        }
    }

    private static double[] arr(Object o, int n) {
        double[] out = new double[n];
        if (!(o instanceof List<?> l) || l.size() < n) throw new IllegalArgumentException("bad array");
        for (int i = 0; i < n; i++) out[i] = ((Number) l.get(i)).doubleValue();
        return out;
    }

    private static List<Double> list(double[] a) { List<Double> l = new ArrayList<>(); for (double d : a) l.add(d); return l; }

    void save() {
        List<Object> out = new ArrayList<>();
        for (Arena a : arenas.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", a.name()); m.put("world", a.world());
            List<Object> sp = new ArrayList<>(); for (double[] s : a.spawns()) sp.add(list(s));
            m.put("spawns", sp); m.put("min", list(a.min())); m.put("max", list(a.max()));
            out.add(m);
        }
        plugin.store.writeJson("arenas.json", out);
    }

    // ------------------------------------------------------------------ admin

    String create(Player p, String name) {
        if (!name.matches("[A-Za-z0-9_]{3,16}")) return "Arena names are 3-16 letters, digits or underscores.";
        if (arenas.containsKey(name.toLowerCase(Locale.ROOT))) return "That arena already exists.";
        Location l = p.getLocation();
        List<double[]> spawns = new ArrayList<>();
        spawns.add(new double[]{l.getX(), l.getY(), l.getZ(), l.getYaw()});
        arenas.put(name.toLowerCase(Locale.ROOT), new Arena(name, l.getWorld().getName(), spawns,
            new double[]{l.getX() - 30, l.getY() - 10, l.getZ() - 30}, new double[]{l.getX() + 30, l.getY() + 40, l.getZ() + 30}));
        save();
        return null;
    }

    String addSpawn(Player p, String name) {
        Arena a = arenas.get(name.toLowerCase(Locale.ROOT));
        if (a == null) return "No such arena.";
        if (!p.getWorld().getName().equals(a.world())) return "That arena is in world " + a.world() + ".";
        Location l = p.getLocation();
        a.spawns().add(new double[]{l.getX(), l.getY(), l.getZ(), l.getYaw()});
        save();
        return null;
    }

    String setBox(Player p, String name, double radius) {
        Arena a = arenas.get(name.toLowerCase(Locale.ROOT));
        if (a == null) return "No such arena.";
        if (radius < 5 || radius > 200) return "Radius must be 5 to 200.";
        Location l = p.getLocation();
        arenas.put(name.toLowerCase(Locale.ROOT), new Arena(a.name(), l.getWorld().getName(), a.spawns(),
            new double[]{l.getX() - radius, l.getY() - 10, l.getZ() - radius}, new double[]{l.getX() + radius, l.getY() + 40, l.getZ() + radius}));
        save();
        return null;
    }

    boolean delete(String name) { boolean r = arenas.remove(name.toLowerCase(Locale.ROOT)) != null; if (r) save(); return r; }

    // ------------------------------------------------------------------ sessions

    boolean inSession(Player p) { return sessions.containsKey(p.getUniqueId()); }

    String join(Player p, String name, boolean tournament) {
        Arena a = arenas.get(name.toLowerCase(Locale.ROOT));
        if (a == null) return "No such arena. Try /arena list.";
        if (a.spawns().isEmpty()) return "That arena has no spawn points yet.";
        World w = plugin.getServer().getWorld(a.world());
        if (w == null) return "The arena's world is not loaded.";
        if (inSession(p)) return "You are already in an arena.";
        PlayerData d = plugin.data(p);
        if (d != null && plugin.pvp.inCombat(d)) return "You cannot enter an arena while in combat.";
        sessions.put(p.getUniqueId(), new Session(a.name(), p.getLocation().clone(), tournament));
        double[] s = a.spawns().get(rnd.nextInt(a.spawns().size()));
        Location to = new Location(w, s[0], s[1], s[2]);
        to.setYaw((float) s[3]);
        p.teleport(to);
        p.setHealth(AbilityEngine.maxHealth(p));
        p.setFoodLevel(20);
        p.sendMessage(Msg.ok("You entered the arena " + a.name() + ". Deaths here cost nothing: no items, no mana. /arena leave to go back."));
        return null;
    }

    void leave(Player p) {
        Session s = sessions.remove(p.getUniqueId());
        if (s == null) return;
        p.teleport(s.back);
        p.sendMessage(Msg.info("You left the arena."));
    }

    /** Called when a player disconnects: put them back where they came from so they do not log in inside an arena. */
    void onQuit(Player p) {
        Session s = sessions.remove(p.getUniqueId());
        if (s == null) return;
        p.teleport(s.back);
        plugin.tournaments.onQuit(p);
    }

    /** Returns true if the death happened in an arena and has been fully handled. */
    boolean handleDeath(PlayerDeathEvent e) {
        Player v = e.getEntity();
        Session s = sessions.get(v.getUniqueId());
        if (s == null) return false;
        e.setKeepInventory(true);
        e.setKeepLevel(true);
        e.getDrops().clear();
        e.setDroppedExp(0);
        Player k = v.getKiller();
        Session ks = k == null ? null : sessions.get(k.getUniqueId());
        if (k != null && ks != null && !k.equals(v)) {
            ks.kills++;
            plugin.progress.add(k, "arena_kills", 1);
            e.deathMessage(Msg.t(k.getName() + " defeated " + v.getName() + " in the arena", Msg.GREY));
        } else {
            e.deathMessage(Msg.t(v.getName() + " fell in the arena", Msg.GREY));
        }
        plugin.engine.forget(v.getUniqueId());
        if (s.tournament) {
            pendingReturn.put(v.getUniqueId(), s.back);
            sessions.remove(v.getUniqueId());
            plugin.tournaments.eliminated(v, k);
        }
        return true;
    }

    Location respawnLocation(Player p) {
        Location back = pendingReturn.remove(p.getUniqueId());
        if (back != null) return back;
        Session s = sessions.get(p.getUniqueId());
        if (s == null) return null;
        Arena a = arenas.get(s.arena.toLowerCase(Locale.ROOT));
        World w = a == null ? null : plugin.getServer().getWorld(a.world());
        if (a == null || w == null || a.spawns().isEmpty()) return s.back;
        double[] sp = a.spawns().get(rnd.nextInt(a.spawns().size()));
        Location l = new Location(w, sp[0], sp[1], sp[2]);
        l.setYaw((float) sp[3]);
        return l;
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        if (sessions.isEmpty()) return;
        Player p = e.getPlayer();
        Session s = sessions.get(p.getUniqueId());
        Location to = e.getTo();
        if (s == null || to == null) return;
        Arena a = arenas.get(s.arena.toLowerCase(Locale.ROOT));
        if (a == null) return;
        boolean outside = !to.getWorld().getName().equals(a.world())
            || to.getX() < a.min()[0] || to.getX() > a.max()[0] || to.getY() < a.min()[1] || to.getY() > a.max()[1] || to.getZ() < a.min()[2] || to.getZ() > a.max()[2];
        if (outside) { e.setTo(e.getFrom()); Flash.send(p, Msg.t("You cannot leave the arena. Use /arena leave.", Msg.RED)); }
    }
}
