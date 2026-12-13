package net.negativesmp.plugin;

import net.negativesmp.core.ManaEvent;
import net.negativesmp.core.WeaponLedger;
import net.negativesmp.core.origin.AbilityDef;
import net.negativesmp.core.origin.OriginDef;
import net.negativesmp.core.origin.WeaponDef;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.*;

/** All commands: /negative (admin + info), /origin, /origins, /mana, /abilities, economy and social commands. */
final class Cmd implements CommandExecutor, TabCompleter {
    private final NegativePlugin plugin;

    Cmd(NegativePlugin plugin) { this.plugin = plugin; }

    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        try {
            switch (c.getName().toLowerCase(Locale.ROOT)) {
                case "negative" -> negative(s, a);
                case "origin" -> originInfo(s);
                case "origins" -> { if (s instanceof Player p) plugin.menus.openOrigins(p); else s.sendMessage(Msg.err("Players only.")); }
                case "mana" -> manaInfo(s);
                case "abilities" -> { if (s instanceof Player p) plugin.menus.openAbilities(p); else s.sendMessage(Msg.err("Players only.")); }
                case "balance" -> { if (s instanceof Player p) balance(p); else s.sendMessage(Msg.err("Players only.")); }
                case "pay" -> { if (s instanceof Player p) pay(p, a); else s.sendMessage(Msg.err("Players only.")); }
                case "daily" -> { if (s instanceof Player p) daily(p); else s.sendMessage(Msg.err("Players only.")); }
                case "bounty" -> { if (s instanceof Player p) bounty(p, a); else s.sendMessage(Msg.err("Players only.")); }
                case "team" -> { if (s instanceof Player p) plugin.social.team(p, a); else s.sendMessage(Msg.err("Players only.")); }
                case "boss" -> bossStatus(s);
                case "claim" -> { if (s instanceof Player p) plugin.social.claim(p, a); else s.sendMessage(Msg.err("Players only.")); }
                default -> { return plugin.cmd2.run(s, c, a); }
            }
        } catch (RuntimeException ex) {
            s.sendMessage(Msg.err("Something went wrong running that command: " + ex.getMessage()));
            plugin.getLogger().warning("Command failed: " + ex);
        }
        return true;
    }

    // ------------------------------------------------------------------ /negative

    private void negative(CommandSender s, String[] a) {
        if (a.length == 0) { help(s); return; }
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "help" -> help(s);
            case "version" -> s.sendMessage(Msg.ok("NEGATIVE SMP " + plugin.getPluginMeta().getVersion() + " on " + plugin.getServer().getVersion()));
            case "reload" -> {
                if (!perm(s, "reload")) return;
                String err = plugin.reloadAll();
                s.sendMessage(err == null ? Msg.ok("Configuration reloaded.") : Msg.err(err));
            }
            case "mana" -> manaAdmin(s, a);
            case "origin" -> originAdmin(s, a);
            case "ability" -> abilityAdmin(s, a);
            case "weapon" -> weaponAdmin(s, a);
            case "coins" -> coinsAdmin(s, a);
            case "boss" -> bossAdmin(s, a);
            case "event", "arena", "tournament", "spawn", "recipes" -> plugin.cmd2.admin(s, a[0].toLowerCase(Locale.ROOT), a);
            case "player" -> {
                if (!perm(s, "player")) return;
                if (a.length < 3 || !a[1].equalsIgnoreCase("info")) { s.sendMessage(Msg.err("Usage: /negative player info <player>")); return; }
                PlayerData d = dataFor(a[2]);
                if (d == null) { s.sendMessage(Msg.err("No saved data for " + a[2] + ".")); return; }
                playerInfo(s, d);
            }
            case "stats" -> {
                PlayerData d;
                if (a.length >= 2) {
                    if (!perm(s, "player")) return;
                    d = dataFor(a[1]);
                } else if (s instanceof Player p) d = plugin.data(p);
                else { s.sendMessage(Msg.err("Usage: /negative stats <player>")); return; }
                if (d == null) { s.sendMessage(Msg.err("No saved data for that player.")); return; }
                playerInfo(s, d);
            }
            case "top" -> top(s, a.length >= 2 ? a[1] : "kills");
            default -> s.sendMessage(Msg.err("Unknown subcommand. Try /negative help."));
        }
    }

    private void help(CommandSender s) {
        s.sendMessage(Msg.ok("Commands"));
        String[] player = {"/origin: your Origin", "/origins: browse all Origins", "/mana: your mana and next unlock", "/abilities (/powers, /skills): ability menu",
            "F: cast selected ability, Shift+F: cycle, right-click weapon: special", "/negative stats, /negative top [kills|mana|streak|coins]",
            "/balance, /pay, /daily, /bounty", "/team, /claim", "/boss: where the current world boss is", "/recipes, /quests, /achievements, /event", "/arena, /tournament, /trade, /shop, /spawn"};
        for (String l : player) s.sendMessage(Msg.t("  " + l, Msg.GREY));
        if (s.hasPermission("negative.admin")) {
            String[] admin = {"/negative reload | version", "/negative mana give|remove|set <player> <n> | reset <player>",
                "/negative origin give|set <player> <origin> | remove|reset <player> | list", "/negative ability unlock|lock <player> <ability|slot> | reset|giveall <player>",
                "/negative weapon give <player> <origin> | remove|inspect|reset <player>", "/negative player info <player>", "/negative coins give|remove|set <player> <n>", "/negative boss spawn <id> | despawn", "/negative event start <id> | stop", "/negative arena create|addspawn|box|delete <name>", "/negative tournament open <arena> [prize] | cancel", "/negative spawn build"};
            for (String l : admin) s.sendMessage(Msg.t("  " + l, Msg.RED));
        }
    }

    boolean perm(CommandSender s, String node) {
        if (s.hasPermission("negative.admin." + node) || s.hasPermission("negative.admin.*")) return true;
        s.sendMessage(Msg.err("You do not have permission (negative.admin." + node + ")."));
        return false;
    }

    private Player online(CommandSender s, String name) {
        Player p = plugin.getServer().getPlayerExact(name);
        if (p == null || plugin.data(p) == null) s.sendMessage(Msg.err(name + " is not online."));
        return p == null || plugin.data(p) == null ? null : p;
    }

    private Integer number(CommandSender s, String text) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException ex) {
            s.sendMessage(Msg.err("'" + text + "' is not a whole number."));
            return null;
        }
    }

    private void after(Player t, PlayerData d, List<ManaEvent> ev) {
        plugin.notifier.handle(ev);
        plugin.passives.refreshAttributes(t);
        plugin.abilities.ensureSelection(d);
        plugin.hud.refresh(t);
        plugin.store.save(d);
    }

    PlayerData dataFor(String name) {
        Player p = plugin.getServer().getPlayerExact(name);
        if (p != null) return plugin.data(p);
        OfflinePlayer op = plugin.getServer().getOfflinePlayerIfCached(name);
        return op == null ? null : plugin.dataOrLoad(op.getUniqueId());
    }

    // ------------------------------------------------------------------ mana

    private void manaAdmin(CommandSender s, String[] a) {
        if (!perm(s, "mana")) return;
        if (a.length < 3) { s.sendMessage(Msg.err("Usage: /negative mana give|remove|set <player> <amount> | reset <player>")); return; }
        String op = a[1].toLowerCase(Locale.ROOT);
        Player t = online(s, a[2]);
        if (t == null) return;
        PlayerData d = plugin.data(t);
        int amt = 0;
        if (!op.equals("reset")) {
            if (a.length < 4) { s.sendMessage(Msg.err("Usage: /negative mana " + op + " <player> <amount>")); return; }
            Integer n = number(s, a[3]);
            if (n == null) return;
            amt = n;
        }
        List<ManaEvent> ev;
        try {
            ev = switch (op) {
                case "give" -> plugin.mana.giveMana(d.profile, amt);
                case "remove" -> plugin.mana.removeMana(d.profile, amt);
                case "set" -> plugin.mana.setMana(d.profile, amt);
                case "reset" -> plugin.mana.resetMana(d.profile);
                default -> null;
            };
        } catch (IllegalArgumentException ex) {
            s.sendMessage(Msg.err(ex.getMessage()));
            return;
        }
        if (ev == null) { s.sendMessage(Msg.err("Unknown mana action '" + op + "'.")); return; }
        after(t, d, ev);
        s.sendMessage(Msg.ok(t.getName() + " now has " + d.profile.mana() + "/" + plugin.mana.config().max + " mana."));
    }

    // ------------------------------------------------------------------ origins

    private void originAdmin(CommandSender s, String[] a) {
        if (!perm(s, "origin")) return;
        if (a.length < 2) { s.sendMessage(Msg.err("Usage: /negative origin give|set <player> <origin> | remove|reset <player> | list")); return; }
        String op = a[1].toLowerCase(Locale.ROOT);
        if (op.equals("list")) {
            StringBuilder sb = new StringBuilder();
            for (OriginDef o : plugin.reg.origins.values()) sb.append(o.id()).append(", ");
            s.sendMessage(Msg.ok("Origins: " + sb.substring(0, sb.length() - 2)));
            return;
        }
        if (a.length < 3) { s.sendMessage(Msg.err("Usage: /negative origin " + op + " <player>" + (op.equals("give") || op.equals("set") ? " <origin>" : ""))); return; }
        Player t = online(s, a[2]);
        if (t == null) return;
        PlayerData d = plugin.data(t);
        List<ManaEvent> ev = List.of();
        switch (op) {
            case "give", "set" -> {
                if (a.length < 4 || plugin.reg.origin(a[3].toLowerCase(Locale.ROOT)) == null) { s.sendMessage(Msg.err("Unknown Origin. Use /negative origin list.")); return; }
                String id = a[3].toLowerCase(Locale.ROOT);
                if (op.equals("give") && d.profile.origin() != null) { s.sendMessage(Msg.err(t.getName() + " already has an Origin. Use 'set' to change it.")); return; }
                if (d.profile.origin() != null && !d.profile.origin().equals(id)) plugin.weapons.removeFrom(t);
                ev = plugin.mana.setOrigin(d.profile, id);
                s.sendMessage(Msg.ok(t.getName() + " is now " + plugin.reg.origin(id).name() + "."));
            }
            case "remove" -> {
                plugin.weapons.removeFrom(t);
                plugin.mana.removeOrigin(d.profile);
                s.sendMessage(Msg.ok("Removed " + t.getName() + "'s Origin. Their progress for it is kept."));
            }
            case "reset" -> {
                plugin.weapons.removeFrom(t);
                plugin.mana.resetOrigin(d.profile);
                s.sendMessage(Msg.ok("Reset " + t.getName() + "'s Origin, unlocks and weapon for it."));
            }
            default -> { s.sendMessage(Msg.err("Unknown origin action '" + op + "'.")); return; }
        }
        after(t, d, ev);
    }

    private void originInfo(CommandSender s) {
        if (!(s instanceof Player p)) { s.sendMessage(Msg.err("Players only.")); return; }
        PlayerData d = plugin.data(p);
        OriginDef o = d == null ? null : plugin.reg.origin(d.profile.origin());
        if (o == null) { plugin.menus.openOrigins(p); return; }
        p.sendMessage(Msg.bold(o.name(), Msg.hex(o.color())).append(Msg.t("  " + o.tagline(), Msg.GREY)));
        p.sendMessage(Msg.t(o.playstyle(), Msg.WHITE));
        for (String st : o.strengths()) p.sendMessage(Msg.t("+ " + st, Msg.GREEN));
        for (OriginDef.Weakness w : o.weaknesses()) p.sendMessage(Msg.t("- " + w.text(), Msg.RED));
        p.sendMessage(Msg.t("Weapon: " + o.weaponName() + (d.profile.weaponIssuedFor(o.id()) ? " (earned)" : " (reach " + plugin.mana.config().weaponMana + " mana)"), Msg.PURPLE));
        p.sendMessage(Msg.info("/abilities for your abilities, /origins to browse all Origins."));
    }

    // ------------------------------------------------------------------ abilities

    private int slotOf(OriginDef o, String arg) {
        try {
            int n = Integer.parseInt(arg);
            return n >= 1 && n <= o.abilities().size() ? n : -1;
        } catch (NumberFormatException ex) {
            AbilityDef def = plugin.reg.abilities.get(arg.toLowerCase(Locale.ROOT));
            return def != null && def.origin().equals(o.id()) ? def.slot() : -1;
        }
    }

    private void abilityAdmin(CommandSender s, String[] a) {
        if (!perm(s, "ability")) return;
        if (a.length < 3) { s.sendMessage(Msg.err("Usage: /negative ability unlock|lock <player> <ability|slot> | reset|giveall <player>")); return; }
        String op = a[1].toLowerCase(Locale.ROOT);
        Player t = online(s, a[2]);
        if (t == null) return;
        PlayerData d = plugin.data(t);
        OriginDef o = plugin.reg.origin(d.profile.origin());
        if (o == null) { s.sendMessage(Msg.err(t.getName() + " has no Origin yet. Assign one with /negative origin give.")); return; }
        switch (op) {
            case "unlock", "lock" -> {
                int slot = a.length < 4 ? -1 : slotOf(o, a[3]);
                if (slot < 0) { s.sendMessage(Msg.err("Give an ability id from " + o.name() + " or a slot number 1-10.")); return; }
                boolean changed = op.equals("unlock") ? plugin.mana.unlockAbility(d.profile, slot) : plugin.mana.lockAbility(d.profile, slot);
                s.sendMessage(Msg.ok(o.abilities().get(slot - 1).name() + (op.equals("unlock") ? " unlocked" : " locked") + " for " + t.getName() + (changed ? "." : " (no change).")));
            }
            case "reset" -> { plugin.mana.resetAbilities(d.profile); s.sendMessage(Msg.ok("Cleared " + t.getName() + "'s unlocks. They return as their mana rises.")); }
            case "giveall" -> { plugin.mana.giveAllAbilities(d.profile); s.sendMessage(Msg.ok("Unlocked all 10 abilities for " + t.getName() + ".")); }
            default -> { s.sendMessage(Msg.err("Unknown ability action '" + op + "'.")); return; }
        }
        after(t, d, List.of());
    }

    // ------------------------------------------------------------------ weapons

    private void weaponAdmin(CommandSender s, String[] a) {
        if (!perm(s, "weapon")) return;
        if (a.length < 3) { s.sendMessage(Msg.err("Usage: /negative weapon give <player> <origin> | remove|inspect|reset <player>")); return; }
        String op = a[1].toLowerCase(Locale.ROOT);
        Player t = online(s, a[2]);
        if (t == null) return;
        PlayerData d = plugin.data(t);
        switch (op) {
            case "give" -> {
                WeaponDef w = a.length < 4 ? null : plugin.reg.weaponsByOrigin.get(a[3].toLowerCase(Locale.ROOT));
                if (w == null) { s.sendMessage(Msg.err("Give an Origin id. Use /negative origin list.")); return; }
                plugin.weapons.removeFrom(t);
                String serial = plugin.ledger.reissue(d.profile, w.origin());
                plugin.weapons.give(t, w, serial);
                plugin.saveLedger();
                plugin.store.save(d);
                s.sendMessage(Msg.ok("Gave " + t.getName() + " the " + w.name() + "."));
                if (!w.origin().equals(d.profile.origin())) s.sendMessage(Msg.info("It will not work until their Origin is " + w.origin() + "."));
            }
            case "remove" -> s.sendMessage(Msg.ok("Removed " + plugin.weapons.removeFrom(t) + " weapon item(s) from " + t.getName() + " and revoked them."));
            case "reset" -> {
                int n = plugin.weapons.removeFrom(t);
                plugin.mana.resetWeapons(d.profile);
                plugin.saveLedger();
                plugin.store.save(d);
                s.sendMessage(Msg.ok("Reset weapons for " + t.getName() + " (" + n + " item(s) removed). They can earn theirs again at full mana."));
            }
            case "inspect" -> {
                s.sendMessage(Msg.ok("Weapons for " + t.getName() + ":"));
                int found = 0;
                for (Inventory inv : new Inventory[]{t.getInventory(), t.getEnderChest()}) {
                    for (ItemStack it : inv.getContents()) {
                        String serial = plugin.weapons.serialOf(it);
                        if (serial == null) continue;
                        WeaponDef w = plugin.weapons.defOf(it);
                        WeaponLedger.Status st = plugin.ledger.validate(serial, t.getUniqueId(), d.profile.origin());
                        s.sendMessage(Msg.t("  " + (w == null ? "unknown weapon" : w.name()) + "  " + serial.substring(0, 8) + "  " + st, st == WeaponLedger.Status.VALID ? Msg.GREEN : Msg.RED));
                        found++;
                    }
                }
                if (found == 0) s.sendMessage(Msg.t("  no weapon items", Msg.GREY));
                for (WeaponLedger.Entry e : plugin.ledger.activeFor(t.getUniqueId())) s.sendMessage(Msg.t("  ledger: " + e.origin() + "  " + e.serial().substring(0, 8), Msg.GREY));
                s.sendMessage(Msg.t("  earned for: " + d.profile.weaponsIssued(), Msg.GREY));
            }
            default -> s.sendMessage(Msg.err("Unknown weapon action '" + op + "'."));
        }
    }

    // ------------------------------------------------------------------ info

    private void manaInfo(CommandSender s) {
        if (!(s instanceof Player p)) { s.sendMessage(Msg.err("Players only.")); return; }
        PlayerData d = plugin.data(p);
        if (d == null) return;
        int max = plugin.mana.config().max, m = d.profile.mana();
        p.sendMessage(Msg.ok("Mana " + m + "/" + max + ". Kill players to gain mana; dying to a player costs 1."));
        OriginDef o = plugin.reg.origin(d.profile.origin());
        if (o == null) { p.sendMessage(Msg.info("Choose an Origin with /origin to start unlocking abilities.")); return; }
        for (int i = 0; i < o.abilities().size(); i++) {
            int need = plugin.mana.config().unlockAt[i];
            if (!d.profile.isUnlocked(o.id(), i + 1)) { p.sendMessage(Msg.info("Next unlock: " + o.abilities().get(i).name() + " at " + need + " mana.")); return; }
        }
        p.sendMessage(Msg.info("All abilities unlocked." + (d.profile.weaponIssuedFor(o.id()) ? "" : " Reach " + plugin.mana.config().weaponMana + " mana for your weapon.")));
    }

    private void playerInfo(CommandSender s, PlayerData d) {
        OriginDef o = plugin.reg.origin(d.profile.origin());
        int deaths = Math.max(1, d.profile.deaths());
        s.sendMessage(Msg.ok(d.name.isEmpty() ? d.profile.id().toString() : d.name));
        s.sendMessage(Msg.t("  Origin: " + (o == null ? "none" : o.name()) + "   Mana: " + d.profile.mana() + "/" + plugin.mana.config().max, Msg.WHITE));
        s.sendMessage(Msg.t("  Kills (counted): " + d.profile.rankedKills() + "   All kills: " + d.profile.kills() + "   Deaths: " + d.profile.deaths() + "   K/D: " + String.format("%.2f", d.profile.rankedKills() / (double) deaths), Msg.WHITE));
        s.sendMessage(Msg.t("  Streak: " + d.profile.streak() + "   Best: " + d.profile.bestStreak() + "   Coins: " + d.coins + "   Bounty: " + d.bounty, Msg.WHITE));
        if (o != null) s.sendMessage(Msg.t("  Unlocked: " + d.profile.unlockedSlots(o.id()) + "   Weapons earned: " + d.profile.weaponsIssued() + "   Bonus hearts: " + d.bonusHearts, Msg.GREY));
    }

    void top(CommandSender s, String metric) {
        Map<UUID, PlayerData> all = new LinkedHashMap<>();
        for (PlayerData d : plugin.store.loadAll()) all.put(d.profile.id(), d);
        all.putAll(plugin.online);
        Comparator<PlayerData> cmp = switch (metric.toLowerCase(Locale.ROOT)) {
            case "mana" -> Comparator.comparingInt(d -> -d.profile.mana());
            case "streak" -> Comparator.comparingInt(d -> -d.profile.bestStreak());
            case "coins" -> Comparator.comparingLong(d -> -d.coins);
            default -> Comparator.comparingInt(d -> -d.profile.rankedKills());
        };
        List<PlayerData> list = new ArrayList<>(all.values());
        list.sort(cmp);
        s.sendMessage(Msg.ok("Top players by " + metric.toLowerCase(Locale.ROOT)));
        for (int i = 0; i < Math.min(10, list.size()); i++) {
            PlayerData d = list.get(i);
            long v = switch (metric.toLowerCase(Locale.ROOT)) { case "mana" -> d.profile.mana(); case "streak" -> d.profile.bestStreak(); case "coins" -> d.coins; default -> d.profile.rankedKills(); };
            s.sendMessage(Msg.t((i + 1) + ". " + (d.name.isEmpty() ? d.profile.id().toString().substring(0, 8) : d.name) + "  " + v, i == 0 ? Msg.GOLD : Msg.GREY));
        }
    }

    // ------------------------------------------------------------------ bosses

    private void bossAdmin(CommandSender s, String[] a) {
        String op = a.length < 2 ? "status" : a[1].toLowerCase(Locale.ROOT);
        switch (op) {
            case "status" -> bossStatus(s);
            case "list" -> {
                for (net.negativesmp.core.origin.BossDef b : plugin.reg.bosses.values()) s.sendMessage(Msg.t("  " + b.id() + ": " + b.name() + " (" + b.entity().toLowerCase(Locale.ROOT) + ", " + Math.round(b.health()) + " hp)", Msg.GREY));
            }
            case "spawn" -> {
                if (!perm(s, "boss")) return;
                net.negativesmp.core.origin.BossDef def = a.length < 3 ? null : plugin.reg.bosses.get(a[2].toLowerCase(Locale.ROOT));
                if (def == null) { s.sendMessage(Msg.err("Unknown boss. Use /negative boss list.")); return; }
                if (!(s instanceof Player p)) { s.sendMessage(Msg.err("Run this in game: the boss spawns where you stand.")); return; }
                String err = plugin.bosses.spawn(def, p.getLocation());
                if (err != null) s.sendMessage(Msg.err(err));
            }
            case "despawn" -> {
                if (!perm(s, "boss")) return;
                if (plugin.bosses.active() == null) { s.sendMessage(Msg.err("No boss is active.")); return; }
                plugin.bosses.despawn("was dismissed.");
            }
            default -> s.sendMessage(Msg.err("Usage: /negative boss status | list | spawn <id> | despawn"));
        }
    }

    private void bossStatus(CommandSender s) {
        Bosses.Active ac = plugin.bosses.active();
        if (ac == null) { s.sendMessage(Msg.info("No boss is active right now.")); return; }
        double pct = ac.entity.getHealth() / ac.maxHp * 100;
        long left = Math.max(0, plugin.getConfig().getInt("bosses.despawn-minutes", 25) * 60_000L - (System.currentTimeMillis() - ac.spawnedAt)) / 60_000L;
        org.bukkit.Location l = ac.entity.getLocation();
        s.sendMessage(Msg.ok(ac.def.name() + ": phase " + ac.phase + ", " + Math.round(pct) + "% health, near " + Math.round(l.getX() / 50.0) * 50 + ", " + Math.round(l.getZ() / 50.0) * 50 + " in " + l.getWorld().getName() + ". About " + left + " min left."));
    }

    // ------------------------------------------------------------------ economy

    private void balance(Player p) {
        PlayerData d = plugin.data(p);
        if (d != null) p.sendMessage(Msg.ok("You have " + d.coins + " coins." + (d.bounty > 0 ? " Bounty on you: " + d.bounty + "." : "")));
    }

    private void pay(Player p, String[] a) {
        if (a.length < 2) { p.sendMessage(Msg.err("Usage: /pay <player> <amount>")); return; }
        Player t = online(p, a[0]);
        Integer n = number(p, a[1]);
        if (t == null || n == null) return;
        PlayerData d = plugin.data(p), td = plugin.data(t);
        if (t.equals(p)) { p.sendMessage(Msg.err("You cannot pay yourself.")); return; }
        if (n < 1 || d.coins < n) { p.sendMessage(Msg.err("You need at least " + Math.max(n, 1) + " coins.")); return; }
        d.coins -= n; td.coins += n;
        p.sendMessage(Msg.ok("Paid " + t.getName() + " " + n + " coins."));
        t.sendMessage(Msg.ok(p.getName() + " paid you " + n + " coins."));
        plugin.store.save(d); plugin.store.save(td);
    }

    private void daily(Player p) {
        PlayerData d = plugin.data(p);
        long day = System.currentTimeMillis() / 86_400_000L;
        if (d.lastDailyDay == day) {
            long left = (day + 1) * 86_400_000L - System.currentTimeMillis();
            p.sendMessage(Msg.err("Already claimed today. Resets in " + left / 3_600_000L + "h " + (left / 60_000L) % 60 + "m (UTC)."));
            return;
        }
        d.dailyStreak = d.lastDailyDay == day - 1 ? d.dailyStreak + 1 : 1;
        d.lastDailyDay = day;
        long reward = plugin.getConfig().getLong("economy.daily-reward", 100) + Math.min(d.dailyStreak - 1, 10) * plugin.getConfig().getLong("economy.daily-streak-bonus", 10);
        reward = Math.round(reward * plugin.events.mult("daily"));
        plugin.earn(p, d, reward);
        p.sendMessage(Msg.ok("Daily reward: " + reward + " coins (streak " + d.dailyStreak + ")."));
        Fx.sound(p.getLocation(), "negativesmp:ui.mana_gain", 0.8f, 1.2f);
        plugin.store.save(d);
    }

    private void bounty(Player p, String[] a) {
        if (a.length < 2) { p.sendMessage(Msg.err("Usage: /bounty <player> <amount>")); return; }
        Player t = online(p, a[0]);
        Integer n = number(p, a[1]);
        if (t == null || n == null) return;
        int min = plugin.getConfig().getInt("economy.bounty-min", 50);
        PlayerData d = plugin.data(p), td = plugin.data(t);
        if (t.equals(p)) { p.sendMessage(Msg.err("You cannot place a bounty on yourself.")); return; }
        if (n < min) { p.sendMessage(Msg.err("The minimum bounty is " + min + " coins.")); return; }
        if (d.coins < n) { p.sendMessage(Msg.err("You only have " + d.coins + " coins.")); return; }
        d.coins -= n; td.bounty += n;
        plugin.getServer().broadcast(Msg.ok(p.getName() + " placed a " + n + " coin bounty on " + t.getName() + ". Total: " + td.bounty + "."));
        plugin.store.save(d); plugin.store.save(td);
    }

    private void coinsAdmin(CommandSender s, String[] a) {
        if (!perm(s, "coins")) return;
        if (a.length < 4) { s.sendMessage(Msg.err("Usage: /negative coins give|remove|set <player> <amount>")); return; }
        Player t = online(s, a[2]);
        Integer n = number(s, a[3]);
        if (t == null || n == null) return;
        PlayerData d = plugin.data(t);
        switch (a[1].toLowerCase(Locale.ROOT)) {
            case "give" -> d.coins += Math.max(0, n);
            case "remove" -> d.coins = Math.max(0, d.coins - Math.max(0, n));
            case "set" -> d.coins = Math.max(0, n);
            default -> { s.sendMessage(Msg.err("Unknown coins action.")); return; }
        }
        plugin.store.save(d);
        s.sendMessage(Msg.ok(t.getName() + " now has " + d.coins + " coins."));
    }

    // ------------------------------------------------------------------ tab completion

    private static List<String> filter(Collection<String> options, String prefix) {
        List<String> out = new ArrayList<>();
        for (String o : options) if (o.toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT))) out.add(o);
        Collections.sort(out);
        return out;
    }

    private List<String> players() {
        List<String> l = new ArrayList<>();
        for (Player p : plugin.getServer().getOnlinePlayers()) l.add(p.getName());
        return l;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String label, String[] a) {
        String name = c.getName().toLowerCase(Locale.ROOT);
        String cur = a.length == 0 ? "" : a[a.length - 1];
        switch (name) {
            case "pay", "bounty" -> { return a.length == 1 ? filter(players(), cur) : List.of(); }
            case "team" -> {
                if (a.length == 1) return filter(List.of("create", "invite", "accept", "leave", "kick", "leader", "disband", "ally", "unally", "info"), cur);
                if (a.length == 2 && List.of("invite", "kick", "leader").contains(a[0].toLowerCase(Locale.ROOT))) return filter(players(), cur);
                if (a.length == 2 && List.of("ally", "unally").contains(a[0].toLowerCase(Locale.ROOT))) { List<String> t = new ArrayList<>(); for (Social.Team x : plugin.social.teams.values()) t.add(x.name); return filter(t, cur); }
                return List.of();
            }
            case "claim" -> {
                if (a.length == 1) return filter(List.of("claim", "unclaim", "trust", "untrust", "info"), cur);
                if (a.length == 2 && (a[0].equalsIgnoreCase("trust") || a[0].equalsIgnoreCase("untrust"))) return filter(players(), cur);
                return List.of();
            }
            case "negative" -> { return negativeTab(s, a, cur); }
            default -> { return plugin.cmd2.tab(c, a); }
        }
    }

    private List<String> negativeTab(CommandSender s, String[] a, String cur) {
        if (a.length == 1) {
            List<String> subs = new ArrayList<>(List.of("help", "version", "stats", "top"));
            subs.addAll(List.of("boss", "recipes", "event", "arena"));
            if (s.hasPermission("negative.admin")) subs.addAll(List.of("reload", "mana", "origin", "ability", "weapon", "player", "coins", "tournament", "spawn"));
            return filter(subs, cur);
        }
        if (List.of("event", "arena", "tournament", "spawn").contains(a[0].toLowerCase(Locale.ROOT))) return plugin.cmd2.adminTab(a[0].toLowerCase(Locale.ROOT), a);
        if (a[0].equalsIgnoreCase("boss")) {
            if (a.length == 2) return filter(List.of("status", "list", "spawn", "despawn"), cur);
            if (a.length == 3 && a[1].equalsIgnoreCase("spawn")) return filter(plugin.reg.bosses.keySet(), cur);
            return List.of();
        }
        if (!s.hasPermission("negative.admin")) return a.length == 2 && a[0].equalsIgnoreCase("top") ? filter(List.of("kills", "mana", "streak", "coins"), cur) : List.of();
        String sub = a[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "top" -> { return a.length == 2 ? filter(List.of("kills", "mana", "streak", "coins"), cur) : List.of(); }
            case "stats" -> { return a.length == 2 ? filter(players(), cur) : List.of(); }
            case "mana" -> {
                if (a.length == 2) return filter(List.of("give", "remove", "set", "reset"), cur);
                if (a.length == 3) return filter(players(), cur);
                if (a.length == 4 && !a[1].equalsIgnoreCase("reset")) return filter(List.of("1", "5", "10"), cur);
            }
            case "coins" -> {
                if (a.length == 2) return filter(List.of("give", "remove", "set"), cur);
                if (a.length == 3) return filter(players(), cur);
            }
            case "origin" -> {
                if (a.length == 2) return filter(List.of("give", "set", "remove", "reset", "list"), cur);
                if (a.length == 3 && !a[1].equalsIgnoreCase("list")) return filter(players(), cur);
                if (a.length == 4 && (a[1].equalsIgnoreCase("give") || a[1].equalsIgnoreCase("set"))) return filter(plugin.reg.origins.keySet(), cur);
            }
            case "ability" -> {
                if (a.length == 2) return filter(List.of("unlock", "lock", "reset", "giveall"), cur);
                if (a.length == 3) return filter(players(), cur);
                if (a.length == 4 && (a[1].equalsIgnoreCase("unlock") || a[1].equalsIgnoreCase("lock"))) {
                    Player t = plugin.getServer().getPlayerExact(a[2]);
                    PlayerData d = t == null ? null : plugin.data(t);
                    OriginDef o = d == null ? null : plugin.reg.origin(d.profile.origin());
                    List<String> opts = new ArrayList<>();
                    if (o != null) for (AbilityDef ab : o.abilities()) opts.add(ab.id());
                    return filter(opts, cur);
                }
            }
            case "weapon" -> {
                if (a.length == 2) return filter(List.of("give", "remove", "inspect", "reset"), cur);
                if (a.length == 3) return filter(players(), cur);
                if (a.length == 4 && a[1].equalsIgnoreCase("give")) return filter(plugin.reg.origins.keySet(), cur);
            }
            case "player" -> {
                if (a.length == 2) return filter(List.of("info"), cur);
                if (a.length == 3) return filter(players(), cur);
            }
            default -> { }
        }
        return List.of();
    }
}
