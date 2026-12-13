package net.negativesmp.plugin;

import net.kyori.adventure.bossbar.BossBar;
import net.negativesmp.core.origin.BossDef;
import net.negativesmp.core.origin.Content;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Timed server-wide events (coin boosts, shard rush, boss hunt...). Never boosts mana. */
final class Events {
    static final class Active {
        final Content.Event def;
        final long endsAt;
        final BossBar bar;
        Active(Content.Event def, long endsAt, BossBar bar) { this.def = def; this.endsAt = endsAt; this.bar = bar; }
    }

    private final NegativePlugin plugin;
    private final Random rnd = new Random();
    private Active active;
    private long lastAuto = System.currentTimeMillis();

    Events(NegativePlugin plugin) { this.plugin = plugin; }

    Active active() { return active; }

    double mult(String key) { return active == null ? 1.0 : active.def.multipliers().getOrDefault(key, 1.0); }

    void start() { plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 200L, 100L); }

    void shutdown() { if (active != null) for (Player p : plugin.getServer().getOnlinePlayers()) p.hideBossBar(active.bar); active = null; }

    void show(Player p) { if (active != null) p.showBossBar(active.bar); }

    String begin(Content.Event def) {
        if (active != null) return "An event is already running: " + active.def.name() + ".";
        long ends = System.currentTimeMillis() + def.minutes() * 60_000L;
        BossBar bar = BossBar.bossBar(Msg.bold(def.name(), Msg.GOLD), 1f, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS);
        active = new Active(def, ends, bar);
        for (Player p : plugin.getServer().getOnlinePlayers()) { p.showBossBar(bar); Fx.sound(p.getLocation(), "negativesmp:ui.event", 1f, 1f); }
        plugin.getServer().broadcast(Msg.ok("EVENT: " + def.name() + " (" + def.minutes() + " min). " + def.desc()));
        if (def.spawnBoss() && plugin.bosses.active() == null && !plugin.reg.bosses.isEmpty()) {
            List<BossDef> pool = new ArrayList<>(plugin.reg.bosses.values());
            Location at = plugin.bosses.randomSpot();
            if (at != null) plugin.bosses.spawn(pool.get(rnd.nextInt(pool.size())), at);
        }
        return null;
    }

    void stop(String why) {
        if (active == null) return;
        for (Player p : plugin.getServer().getOnlinePlayers()) p.hideBossBar(active.bar);
        plugin.getServer().broadcast(Msg.info("Event over: " + active.def.name() + " " + why));
        active = null;
        lastAuto = System.currentTimeMillis();
    }

    private void tick() {
        long now = System.currentTimeMillis();
        if (active != null) {
            if (now >= active.endsAt) { stop("has ended."); return; }
            active.bar.progress((float) Math.max(0, Math.min(1, (active.endsAt - now) / (active.def.minutes() * 60_000.0))));
            return;
        }
        int minutes = plugin.getConfig().getInt("events.auto-minutes", 150);
        if (minutes <= 0 || now - lastAuto < minutes * 60_000L) return;
        if (plugin.getServer().getOnlinePlayers().size() < plugin.getConfig().getInt("events.min-players-online", 2)) return;
        List<Content.Event> pool = plugin.reg.content.events();
        if (!pool.isEmpty()) begin(pool.get(rnd.nextInt(pool.size())));
        lastAuto = now;
    }
}
