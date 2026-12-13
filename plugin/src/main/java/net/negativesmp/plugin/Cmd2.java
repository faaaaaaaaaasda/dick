package net.negativesmp.plugin;

import net.negativesmp.core.origin.Content;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.*;

/** Commands for recipes, quests, events, arenas, tournaments, trading, the market and spawn (player and admin). */
final class Cmd2 {
    private final NegativePlugin plugin;

    Cmd2(NegativePlugin plugin) { this.plugin = plugin; }

    boolean run(CommandSender s, Command c, String[] a) {
        String name = c.getName().toLowerCase(Locale.ROOT);
        if (!List.of("recipes", "quests", "achievements", "event", "arena", "tournament", "trade", "shop", "spawn").contains(name)) return false;
        if (!(s instanceof Player p)) { s.sendMessage(Msg.err("Players only.")); return true; }
        switch (name) {
            case "recipes" -> plugin.crafting.openRecipes(p, 0);
            case "quests" -> plugin.progress.openQuests(p);
            case "achievements" -> plugin.progress.openAchievements(p);
            case "event" -> eventInfo(p);
            case "arena" -> arena(p, a);
            case "tournament" -> tournament(p, a);
            case "trade" -> plugin.trading.command(p, a);
            case "shop" -> plugin.market.command(p, a);
            default -> plugin.spawn.teleport(p);
        }
        return true;
    }

    private void eventInfo(Player p) {
        Events.Active ev = plugin.events.active();
        if (ev == null) { p.sendMessage(Msg.info("No server event is running. Events start now and then; watch the boss bar.")); return; }
        long mins = Math.max(0, (ev.endsAt - System.currentTimeMillis()) / 60_000L);
        p.sendMessage(Msg.ok(ev.def.name() + ": " + ev.def.desc() + " About " + mins + " min left."));
    }

    private void arena(Player p, String[] a) {
        String sub = a.length == 0 ? "list" : a[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "join" -> {
                if (a.length < 2) { p.sendMessage(Msg.err("Usage: /arena join <name>")); return; }
                String err = plugin.arenas.join(p, a[1], false);
                if (err != null) p.sendMessage(Msg.err(err));
            }
            case "leave" -> { if (plugin.arenas.inSession(p)) plugin.arenas.leave(p); else p.sendMessage(Msg.info("You are not in an arena.")); }
            default -> {
                if (plugin.arenas.arenas.isEmpty()) { p.sendMessage(Msg.info("No arenas have been set up yet.")); return; }
                for (Arenas.Arena ar : plugin.arenas.arenas.values()) p.sendMessage(Msg.t("  " + ar.name() + " (" + ar.spawns().size() + " spawns)  /arena join " + ar.name(), Msg.GREY));
            }
        }
    }

    private void tournament(Player p, String[] a) {
        String sub = a.length == 0 ? "info" : a[0].toLowerCase(Locale.ROOT);
        String err = switch (sub) {
            case "join" -> plugin.tournaments.join(p);
            case "leave" -> plugin.tournaments.leave(p);
            default -> { p.sendMessage(Msg.info("Tournament status: " + plugin.tournaments.phase().name().toLowerCase(Locale.ROOT) + ". /tournament join to enter when one is open.")); yield null; }
        };
        if (err != null) p.sendMessage(Msg.err(err));
    }

    // ------------------------------------------------------------------ /negative event|arena|tournament|spawn|recipes

    void admin(CommandSender s, String sub, String[] a) {
        switch (sub) {
            case "recipes" -> { if (s instanceof Player p) plugin.crafting.openRecipes(p, 0); else s.sendMessage(Msg.err("Players only.")); }
            case "event" -> {
                String op = a.length < 2 ? "list" : a[1].toLowerCase(Locale.ROOT);
                if (op.equals("list")) { for (Content.Event e : plugin.reg.content.events()) s.sendMessage(Msg.t("  " + e.id() + ": " + e.name() + " (" + e.minutes() + " min)", Msg.GREY)); return; }
                if (!plugin.cmd.perm(s, "event")) return;
                if (op.equals("stop")) { plugin.events.stop("was stopped by an admin."); return; }
                if (op.equals("start")) {
                    Content.Event def = null;
                    for (Content.Event e : plugin.reg.content.events()) if (a.length > 2 && e.id().equalsIgnoreCase(a[2])) def = e;
                    if (def == null) { s.sendMessage(Msg.err("Unknown event. Use /negative event list.")); return; }
                    String err = plugin.events.begin(def);
                    if (err != null) s.sendMessage(Msg.err(err));
                    return;
                }
                s.sendMessage(Msg.err("Usage: /negative event list | start <id> | stop"));
            }
            case "arena" -> {
                String op = a.length < 2 ? "list" : a[1].toLowerCase(Locale.ROOT);
                if (op.equals("list")) { for (Arenas.Arena ar : plugin.arenas.arenas.values()) s.sendMessage(Msg.t("  " + ar.name() + " (" + ar.spawns().size() + " spawns, world " + ar.world() + ")", Msg.GREY)); return; }
                if (!plugin.cmd.perm(s, "arena")) return;
                if (!(s instanceof Player p)) { s.sendMessage(Msg.err("Run this in game, standing where you want the arena.")); return; }
                if (a.length < 3) { p.sendMessage(Msg.err("Usage: /negative arena create|addspawn|box|delete <name> [radius]")); return; }
                String err = switch (op) {
                    case "create" -> plugin.arenas.create(p, a[2]);
                    case "addspawn" -> plugin.arenas.addSpawn(p, a[2]);
                    case "box" -> { try { yield plugin.arenas.setBox(p, a[2], a.length > 3 ? Double.parseDouble(a[3]) : 30); } catch (NumberFormatException ex) { yield "The radius must be a number."; } }
                    case "delete" -> plugin.arenas.delete(a[2]) ? null : "No such arena.";
                    default -> "Unknown arena action.";
                };
                p.sendMessage(err == null ? Msg.ok("Done.") : Msg.err(err));
            }
            case "tournament" -> {
                if (!plugin.cmd.perm(s, "tournament")) return;
                String op = a.length < 2 ? "" : a[1].toLowerCase(Locale.ROOT);
                if (op.equals("cancel")) { plugin.tournaments.cancel("an admin cancelled it."); return; }
                if (op.equals("open") && a.length >= 3) {
                    int prize = plugin.getConfig().getInt("tournament.prize", 500);
                    try { if (a.length > 3) prize = Integer.parseInt(a[3]); } catch (NumberFormatException ex) { s.sendMessage(Msg.err("The prize must be a whole number.")); return; }
                    String err = plugin.tournaments.open(a[2], prize);
                    if (err != null) s.sendMessage(Msg.err(err));
                    return;
                }
                s.sendMessage(Msg.err("Usage: /negative tournament open <arena> [prize] | cancel"));
            }
            case "spawn" -> {
                if (!plugin.cmd.perm(s, "spawn")) return;
                if (a.length >= 2 && a[1].equalsIgnoreCase("build") && s instanceof Player p) plugin.spawn.build(p);
                else s.sendMessage(Msg.err("Usage (in game): /negative spawn build"));
            }
            default -> { }
        }
    }

    // ------------------------------------------------------------------ tab completion

    private static List<String> filter(Collection<String> options, String prefix) {
        List<String> out = new ArrayList<>();
        for (String o : options) if (o.toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT))) out.add(o);
        Collections.sort(out);
        return out;
    }

    List<String> tab(Command c, String[] a) {
        String cur = a.length == 0 ? "" : a[a.length - 1];
        switch (c.getName().toLowerCase(Locale.ROOT)) {
            case "arena" -> {
                if (a.length == 1) return filter(List.of("list", "join", "leave"), cur);
                if (a.length == 2 && a[0].equalsIgnoreCase("join")) return filter(plugin.arenas.arenas.keySet(), cur);
            }
            case "tournament" -> { if (a.length == 1) return filter(List.of("join", "leave", "info"), cur); }
            case "shop" -> { if (a.length == 1) return filter(List.of("browse", "sell", "mine"), cur); }
            case "trade" -> {
                if (a.length == 1) { List<String> o = new ArrayList<>(List.of("accept", "cancel")); for (Player p : plugin.getServer().getOnlinePlayers()) o.add(p.getName()); return filter(o, cur); }
            }
            default -> { }
        }
        return List.of();
    }

    List<String> adminTab(String sub, String[] a) {
        String cur = a[a.length - 1];
        switch (sub) {
            case "event" -> {
                if (a.length == 2) return filter(List.of("list", "start", "stop"), cur);
                if (a.length == 3 && a[1].equalsIgnoreCase("start")) { List<String> ids = new ArrayList<>(); for (Content.Event e : plugin.reg.content.events()) ids.add(e.id()); return filter(ids, cur); }
            }
            case "arena" -> {
                if (a.length == 2) return filter(List.of("list", "create", "addspawn", "box", "delete"), cur);
                if (a.length == 3 && !a[1].equalsIgnoreCase("create") && !a[1].equalsIgnoreCase("list")) return filter(plugin.arenas.arenas.keySet(), cur);
            }
            case "tournament" -> {
                if (a.length == 2) return filter(List.of("open", "cancel"), cur);
                if (a.length == 3 && a[1].equalsIgnoreCase("open")) return filter(plugin.arenas.arenas.keySet(), cur);
            }
            case "spawn" -> { if (a.length == 2) return filter(List.of("build"), cur); }
            default -> { }
        }
        return List.of();
    }
}
