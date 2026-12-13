package net.negativesmp.plugin;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.negativesmp.core.origin.AbilityDef;
import net.negativesmp.core.origin.OriginDef;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

/** Action bar (mana + selected ability), sidebar scoreboard, and TAB list. Also drives the once-a-second passive tick. */
final class Hud {
    static final Key MANA_FONT = Key.key("negativesmp", "mana");
    private static final int LINES = 8;

    private final NegativePlugin plugin;
    private int tick;

    Hud(NegativePlugin plugin) { this.plugin = plugin; }

    void start() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            tick++;
            for (Player p : plugin.getServer().getOnlinePlayers()) {
                PlayerData d = plugin.data(p);
                if (d == null) continue;
                try {
                    actionBar(p, d);
                    if (tick % 2 == 0) {
                        d.playSeconds += 1;
                        if (d.playSeconds >= 60) { d.playSeconds -= 60; plugin.progress.add(p, "playtime_min", 1); }
                        plugin.passives.tick(p);
                        plugin.engine.recordHistory(p);
                        board(p, d);
                    }
                    if (tick % 10 == 0) tab(p, d);
                } catch (RuntimeException ex) {
                    plugin.getLogger().warning("HUD update failed for " + p.getName() + ": " + ex);
                }
            }
        }, 20L, 10L);
    }

    private void actionBar(Player p, PlayerData d) {
        if (Flash.held(p)) return;
        OriginDef o = plugin.reg.origin(d.profile.origin());
        int max = plugin.mana.config().max, m = d.profile.mana();
        boolean glyphs = plugin.getConfig().getBoolean("hud.use-glyphs", true);
        Component bar = Component.empty();
        for (int i = 1; i <= max; i++) {
            boolean full = i <= m;
            Component c = glyphs
                ? Component.text(full ? "\ue000" : "\ue001", Msg.WHITE).font(MANA_FONT)
                : Component.text(full ? "\u25c6" : "\u25c7", full ? Msg.PURPLE : Msg.DARK);
            bar = bar.append(c.decoration(TextDecoration.ITALIC, false));
        }
        bar = bar.append(Msg.t("  " + m + "/" + max, Msg.GREY));
        if (o == null) {
            bar = bar.append(Msg.t("   Choose your Origin: /origin", Msg.RED));
        } else {
            plugin.abilities.ensureSelection(d);
            AbilityDef a = o.abilities().get(d.selectedSlot - 1);
            if (!a.passive() && d.profile.isUnlocked(o.id(), a.slot())) {
                long rem = plugin.cooldowns.remainingMs(p.getUniqueId(), a.id());
                bar = bar.append(Msg.t("   " + a.name() + " ", Msg.hex(o.color())))
                    .append(rem > 0 ? Msg.t(String.format("%.1fs", rem / 1000.0), Msg.GREY) : Msg.t("READY", Msg.GREEN));
            } else {
                bar = bar.append(Msg.t("   No ability unlocked", Msg.DARK));
            }
        }
        p.sendActionBar(bar);
    }

    private void board(Player p, PlayerData d) {
        if (!plugin.getConfig().getBoolean("hud.scoreboard", true) || Bukkit.getScoreboardManager() == null) return;
        if (d.board == null) {
            Scoreboard sb = Bukkit.getScoreboardManager().getNewScoreboard();
            Objective obj = sb.registerNewObjective("negsmp", Criteria.DUMMY, Msg.bold("NEGATIVE", Msg.RED).append(Msg.bold(" SMP", Msg.PURPLE)));
            obj.setDisplaySlot(DisplaySlot.SIDEBAR);
            for (int i = 0; i < LINES; i++) {
                String entry = "\u00a7" + Integer.toHexString(i) + "\u00a7r";
                Team t = sb.registerNewTeam("l" + i);
                t.addEntry(entry);
                obj.getScore(entry).setScore(LINES - i);
            }
            d.board = sb;
            p.setScoreboard(sb);
        }
        OriginDef o = plugin.reg.origin(d.profile.origin());
        String[] text = {
            " ",
            "Origin  " + (o == null ? "none" : o.name()),
            "Mana  " + d.profile.mana() + "/" + plugin.mana.config().max,
            "Kills  " + d.profile.rankedKills(),
            "Deaths  " + d.profile.deaths(),
            "Streak  " + d.profile.streak(),
            "Coins  " + d.coins,
            d.bounty > 0 ? "Bounty  " + d.bounty : " "
        };
        for (int i = 0; i < LINES; i++) {
            Team t = d.board.getTeam("l" + i);
            if (t == null) continue;
            Component c = i == 1 && o != null ? Msg.t(text[i], Msg.hex(o.color())) : Msg.t(text[i], i == 6 ? Msg.GOLD : (i == 7 ? Msg.RED : Msg.WHITE));
            t.prefix(c);
        }
    }

    void tab(Player p, PlayerData d) {
        OriginDef o = plugin.reg.origin(d.profile.origin());
        Component name = o == null
            ? Msg.t(p.getName(), Msg.WHITE)
            : Msg.t("[" + o.name() + "] ", Msg.hex(o.color())).append(Msg.t(p.getName(), Msg.WHITE));
        p.playerListName(name);
        Component header = Msg.bold("NEGATIVE", Msg.RED).append(Msg.bold(" SMP", Msg.PURPLE)).append(Component.newline()).append(Msg.t("20 Origins. 200 Abilities. One Survivor.", Msg.GREY));
        Component footer = Msg.t("Online " + plugin.getServer().getOnlinePlayers().size() + "  \u00b7  Mana " + d.profile.mana() + "/" + plugin.mana.config().max, Msg.DARK);
        p.sendPlayerListHeaderAndFooter(header, footer);
    }

    void refresh(Player p) {
        PlayerData d = plugin.data(p);
        if (d == null) return;
        tab(p, d);
        board(p, d);
    }

    void remove(Player p) {
        if (Bukkit.getScoreboardManager() != null) p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
    }
}
