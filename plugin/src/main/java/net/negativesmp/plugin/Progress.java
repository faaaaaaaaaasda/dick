package net.negativesmp.plugin;

import net.negativesmp.core.origin.Content;
import org.bukkit.entity.Player;

import java.util.*;

/** Lifetime counters, daily/weekly quests and achievements. One call, Progress.add, feeds all three. */
final class Progress {
    private final NegativePlugin plugin;

    Progress(NegativePlugin plugin) { this.plugin = plugin; }

    static long day() { return System.currentTimeMillis() / 86_400_000L; }
    static long week() { return day() / 7; }

    /** Three quests per period, the same for every player, chosen from the pool by the date. */
    List<Content.Quest> active(String period) {
        List<Content.Quest> pool = new ArrayList<>();
        for (Content.Quest q : plugin.reg.content.quests()) if (q.period().equals(period)) pool.add(q);
        pool.sort(Comparator.comparing(Content.Quest::id));
        Collections.shuffle(pool, new Random(("DAILY".equals(period) ? day() : week() * 7919) * 31 + period.hashCode()));
        return pool.subList(0, Math.min(3, pool.size()));
    }

    void rollover(PlayerData d) {
        String dk = "d" + day(), wk = "w" + week();
        if (!dk.equals(d.dailyKey)) { clear(d, "DAILY"); d.dailyKey = dk; }
        if (!wk.equals(d.weeklyKey)) { clear(d, "WEEKLY"); d.weeklyKey = wk; }
    }

    private void clear(PlayerData d, String period) {
        for (Content.Quest q : plugin.reg.content.quests()) if (q.period().equals(period)) { d.questProgress.remove(q.id()); d.questDone.remove(q.id()); }
    }

    void add(Player p, String counter, long n) {
        PlayerData d = plugin.data(p);
        if (d == null || n <= 0) return;
        d.counters.merge(counter, n, Long::sum);
        quests(p, d, counter, n, false);
        achievements(p, d);
    }

    /** For "best ever" counters such as streak_max and mana_max. */
    void max(Player p, String counter, long value) {
        PlayerData d = plugin.data(p);
        if (d == null) return;
        if (value > d.counters.getOrDefault(counter, 0L)) d.counters.put(counter, value);
        quests(p, d, counter, value, true);
        achievements(p, d);
    }

    private void quests(Player p, PlayerData d, String counter, long n, boolean absolute) {
        rollover(d);
        for (String period : new String[]{"DAILY", "WEEKLY"}) {
            for (Content.Quest q : active(period)) {
                if (!q.counter().equals(counter) || d.questDone.contains(q.id())) continue;
                long now = absolute ? Math.max(d.questProgress.getOrDefault(q.id(), 0L), n) : d.questProgress.getOrDefault(q.id(), 0L) + n;
                d.questProgress.put(q.id(), Math.min(now, q.target()));
                if (now >= q.target()) {
                    d.questDone.add(q.id());
                    double mult = plugin.events.mult("quest");
                    long coins = Math.round(q.coins() * mult);
                    int shards = (int) Math.round(q.shards() * mult);
                    plugin.earn(p, d, coins);
                    if (shards > 0) plugin.items.give(p, plugin.crafting.create("negative_shard", shards));
                    p.sendMessage(Msg.ok(period.equals("DAILY") ? "Daily" : "Weekly").append(Msg.t(" quest complete: " + q.name() + "  +" + coins + " coins" + (shards > 0 ? ", +" + shards + " shards" : ""), Msg.GOLD)));
                    Fx.sound(p.getLocation(), "negativesmp:ui.unlock", 0.8f, 1.3f);
                }
            }
        }
    }

    private void achievements(Player p, PlayerData d) {
        for (Content.Achievement a : plugin.reg.content.achievements()) {
            if (d.achievements.contains(a.id()) || d.counters.getOrDefault(a.counter(), 0L) < a.target()) continue;
            d.achievements.add(a.id());
            plugin.earn(p, d, a.coins());
            if (a.shards() > 0) plugin.items.give(p, plugin.crafting.create("negative_shard", a.shards()));
            p.sendMessage(Msg.ok("Achievement unlocked: ").append(Msg.bold(a.name(), Msg.GOLD)).append(Msg.t("  +" + a.coins() + " coins" + (a.shards() > 0 ? ", +" + a.shards() + " shards" : ""), Msg.GREY)));
            Fx.sound(p.getLocation(), "negativesmp:ui.mana_max", 0.8f, 1.2f);
        }
    }

    // ------------------------------------------------------------------ menus

    void openQuests(Player p) {
        PlayerData d = plugin.data(p);
        if (d == null) return;
        rollover(d);
        Menus.Menu m = new Menus.Menu() {
            @Override void click(Player pl, int slot) {
                if (slot == 22) plugin.getServer().getScheduler().runTask(plugin, () -> openAchievements(pl));
                if (slot == 26) pl.closeInventory();
            }
        };
        m.inv = org.bukkit.Bukkit.createInventory(m, 27, Msg.bold("Quests", Msg.GOLD));
        for (int i = 0; i < 27; i++) m.inv.setItem(i, plugin.menus.icon("ui_border_dark", net.kyori.adventure.text.Component.text(" "), null));
        int[] daily = {10, 11, 12}, weekly = {14, 15, 16};
        fill(m, d, active("DAILY"), daily, "Daily");
        fill(m, d, active("WEEKLY"), weekly, "Weekly");
        m.inv.setItem(22, plugin.menus.icon("ui_leaderboard", Msg.t("Achievements (" + d.achievements.size() + "/" + plugin.reg.content.achievements().size() + ")", Msg.WHITE), List.of(Msg.t("Click to view", Msg.DARK))));
        m.inv.setItem(26, plugin.menus.icon("ui_close", Msg.t("Close", Msg.RED), null));
        p.openInventory(m.inv);
    }

    private void fill(Menus.Menu m, PlayerData d, List<Content.Quest> qs, int[] slots, String label) {
        for (int i = 0; i < qs.size() && i < slots.length; i++) {
            Content.Quest q = qs.get(i);
            boolean done = d.questDone.contains(q.id());
            long prog = done ? q.target() : d.questProgress.getOrDefault(q.id(), 0L);
            List<net.kyori.adventure.text.Component> lore = new ArrayList<>();
            lore.add(Msg.t(label + " quest", Msg.GREY));
            lore.add(Msg.t(prog + " / " + q.target(), done ? Msg.GREEN : Msg.WHITE));
            lore.add(Msg.t("Reward: " + q.coins() + " coins" + (q.shards() > 0 ? ", " + q.shards() + " shards" : ""), Msg.GOLD));
            lore.add(Msg.t(done ? "Completed" : "In progress", done ? Msg.GREEN : Msg.DARK));
            m.inv.setItem(slots[i], plugin.menus.icon(done ? "ui_confirm" : "ui_stats", Msg.bold(q.name(), done ? Msg.GREEN : Msg.WHITE), lore));
        }
    }

    void openAchievements(Player p) {
        PlayerData d = plugin.data(p);
        if (d == null) return;
        Menus.Menu m = new Menus.Menu() {
            @Override void click(Player pl, int slot) { if (slot == 49) pl.closeInventory(); }
        };
        m.inv = org.bukkit.Bukkit.createInventory(m, 54, Msg.bold("Achievements", Msg.GOLD));
        for (int i = 0; i < 54; i++) m.inv.setItem(i, plugin.menus.icon("ui_border_dark", net.kyori.adventure.text.Component.text(" "), null));
        int slot = 10;
        for (Content.Achievement a : plugin.reg.content.achievements()) {
            if (slot % 9 == 8) slot += 2;
            boolean has = d.achievements.contains(a.id());
            long prog = Math.min(a.target(), d.counters.getOrDefault(a.counter(), 0L));
            List<net.kyori.adventure.text.Component> lore = new ArrayList<>(Menus.wrap(a.desc(), 38, Msg.GREY));
            lore.add(Msg.t(prog + " / " + a.target(), has ? Msg.GREEN : Msg.WHITE));
            lore.add(Msg.t("Reward: " + a.coins() + " coins" + (a.shards() > 0 ? ", " + a.shards() + " shards" : ""), Msg.GOLD));
            m.inv.setItem(slot++, plugin.menus.icon(has ? "ui_confirm" : "ui_locked", Msg.bold(a.name(), has ? Msg.GREEN : Msg.GREY), lore));
        }
        m.inv.setItem(49, plugin.menus.icon("ui_close", Msg.t("Close", Msg.RED), null));
        p.openInventory(m.inv);
    }
}
