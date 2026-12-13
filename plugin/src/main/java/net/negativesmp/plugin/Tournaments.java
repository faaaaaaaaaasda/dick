package net.negativesmp.plugin;

import net.kyori.adventure.title.Title;
import org.bukkit.entity.Player;

import java.util.*;

/** Free-for-all elimination tournaments inside an arena. Last player standing wins the prize. */
final class Tournaments {
    enum Phase { IDLE, REGISTRATION, RUNNING }

    private final NegativePlugin plugin;
    private Phase phase = Phase.IDLE;
    private String arena = "";
    private int prize;
    private int fee;
    private final Set<UUID> entrants = new LinkedHashSet<>();
    private final Set<UUID> alive = new LinkedHashSet<>();
    private long endsAt;
    private long lastAuto = System.currentTimeMillis();

    Tournaments(NegativePlugin plugin) { this.plugin = plugin; }

    Phase phase() { return phase; }

    void start() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 40L, 20L);
    }

    String open(String arenaName, int prizeCoins) {
        if (phase != Phase.IDLE) return "A tournament is already in progress.";
        if (!plugin.arenas.arenas.containsKey(arenaName.toLowerCase(Locale.ROOT))) return "No such arena.";
        arena = arenaName;
        prize = prizeCoins;
        fee = plugin.getConfig().getInt("tournament.entry-fee", 0);
        entrants.clear();
        alive.clear();
        phase = Phase.REGISTRATION;
        int secs = plugin.getConfig().getInt("tournament.registration-seconds", 120);
        endsAt = System.currentTimeMillis() + secs * 1000L;
        plugin.getServer().broadcast(Msg.ok("TOURNAMENT: free-for-all in " + arenaName + ", prize " + prize + " coins" + (fee > 0 ? ", entry " + fee + " coins" : "") + ". Type /tournament join within " + secs + " seconds!"));
        for (Player p : plugin.getServer().getOnlinePlayers()) Fx.sound(p.getLocation(), "negativesmp:ui.event", 1f, 0.8f);
        return null;
    }

    String join(Player p) {
        if (phase != Phase.REGISTRATION) return "There is no tournament open for registration.";
        if (entrants.contains(p.getUniqueId())) return "You are already registered.";
        PlayerData d = plugin.data(p);
        if (d == null) return "Your data is not loaded yet.";
        if (plugin.arenas.inSession(p)) return "Leave your arena session first.";
        if (plugin.pvp.inCombat(d)) return "You cannot register while in combat.";
        if (d.coins < fee) return "The entry fee is " + fee + " coins.";
        d.coins -= fee;
        entrants.add(p.getUniqueId());
        p.sendMessage(Msg.ok("You are registered (" + entrants.size() + " so far)."));
        return null;
    }

    String leave(Player p) {
        if (phase != Phase.REGISTRATION || !entrants.remove(p.getUniqueId())) return "You are not registered.";
        PlayerData d = plugin.data(p);
        if (d != null) d.coins += fee;
        p.sendMessage(Msg.info("Registration cancelled and your entry fee refunded."));
        return null;
    }

    void cancel(String why) {
        if (phase == Phase.IDLE) return;
        for (UUID id : entrants) {
            Player p = plugin.getServer().getPlayer(id);
            PlayerData d = p == null ? null : plugin.data(p);
            if (phase == Phase.REGISTRATION && d != null) d.coins += fee;
            if (p != null && plugin.arenas.inSession(p)) plugin.arenas.leave(p);
        }
        plugin.getServer().broadcast(Msg.info("Tournament cancelled: " + why));
        reset();
    }

    private void reset() { phase = Phase.IDLE; entrants.clear(); alive.clear(); lastAuto = System.currentTimeMillis(); }

    private void tick() {
        long now = System.currentTimeMillis();
        switch (phase) {
            case IDLE -> {
                int minutes = plugin.getConfig().getInt("tournament.auto-minutes", 0);
                if (minutes > 0 && now - lastAuto >= minutes * 60_000L && !plugin.arenas.arenas.isEmpty() && plugin.getServer().getOnlinePlayers().size() >= 2) {
                    String name = new ArrayList<>(plugin.arenas.arenas.values()).get(new Random().nextInt(plugin.arenas.arenas.size())).name();
                    open(name, plugin.getConfig().getInt("tournament.prize", 500));
                    lastAuto = now;
                }
            }
            case REGISTRATION -> { if (now >= endsAt) begin(); }
            case RUNNING -> {
                alive.removeIf(id -> plugin.getServer().getPlayer(id) == null);
                if (alive.size() <= 1) { finish(alive.isEmpty() ? null : alive.iterator().next(), "last one standing"); return; }
                if (now >= endsAt) {
                    UUID best = null;
                    int bk = -1;
                    for (UUID id : alive) {
                        Arenas.Session s = plugin.arenas.sessions.get(id);
                        if (s != null && s.kills > bk) { bk = s.kills; best = id; }
                    }
                    finish(best, "most kills when time ran out");
                }
            }
        }
    }

    private void begin() {
        List<Player> ready = new ArrayList<>();
        for (UUID id : entrants) { Player p = plugin.getServer().getPlayer(id); if (p != null && !plugin.arenas.inSession(p)) ready.add(p); }
        if (ready.size() < plugin.getConfig().getInt("tournament.min-players", 2)) { cancel("not enough players registered."); return; }
        phase = Phase.RUNNING;
        endsAt = System.currentTimeMillis() + plugin.getConfig().getInt("tournament.max-seconds", 600) * 1000L;
        for (Player p : ready) {
            String err = plugin.arenas.join(p, arena, true);
            if (err != null) { p.sendMessage(Msg.err(err)); PlayerData d = plugin.data(p); if (d != null) d.coins += fee; continue; }
            alive.add(p.getUniqueId());
            plugin.engine.invuln.put(p.getUniqueId(), System.currentTimeMillis() + 5000);
            plugin.progress.add(p, "tournaments_joined", 1);
            p.showTitle(Title.title(Msg.bold("FIGHT", Msg.RED), Msg.t("Last one standing wins " + prize + " coins", Msg.GREY)));
        }
        plugin.getServer().broadcast(Msg.ok("The tournament has begun with " + alive.size() + " fighters!"));
        if (alive.size() < 2) finish(alive.isEmpty() ? null : alive.iterator().next(), "no opponents");
    }

    void eliminated(Player victim, Player killer) {
        if (phase != Phase.RUNNING || !alive.remove(victim.getUniqueId())) return;
        plugin.getServer().broadcast(Msg.info(victim.getName() + " was eliminated" + (killer != null ? " by " + killer.getName() : "") + ". " + alive.size() + " left."));
    }

    void onQuit(Player p) {
        if (phase == Phase.REGISTRATION && entrants.remove(p.getUniqueId())) { PlayerData d = plugin.data(p); if (d != null) d.coins += fee; }
        if (phase == Phase.RUNNING) alive.remove(p.getUniqueId());
    }

    private void finish(UUID winner, String how) {
        Player w = winner == null ? null : plugin.getServer().getPlayer(winner);
        long pool = prize + (long) fee * entrants.size();
        if (w != null) {
            PlayerData d = plugin.data(w);
            if (d != null) plugin.earn(w, d, pool);
            plugin.progress.add(w, "tournament_wins", 1);
            plugin.getServer().broadcast(Msg.ok(w.getName() + " wins the tournament (" + how + ") and takes " + pool + " coins!"));
            w.showTitle(Title.title(Msg.bold("CHAMPION", Msg.GOLD), Msg.t("You won the tournament", Msg.GREY)));
        } else plugin.getServer().broadcast(Msg.info("The tournament ended with no winner."));
        for (UUID id : new ArrayList<>(plugin.arenas.sessions.keySet())) {
            Arenas.Session s = plugin.arenas.sessions.get(id);
            Player p = plugin.getServer().getPlayer(id);
            if (s != null && s.tournament && p != null) plugin.getServer().getScheduler().runTaskLater(plugin, () -> { if (p.isOnline()) plugin.arenas.leave(p); }, 60L);
        }
        reset();
    }
}
