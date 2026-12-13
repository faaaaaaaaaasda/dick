package net.negativesmp.plugin;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.*;

/** Player-to-player trading: a shared window with item slots and coin buttons, both sides must confirm. */
final class Trading {
    static final class Session {
        final Player a, b;
        final ItemStack[] offerA = new ItemStack[16], offerB = new ItemStack[16];
        long coinsA, coinsB;
        boolean readyA, readyB, finished;
        TradeMenu ma, mb;
        Session(Player a, Player b) { this.a = a; this.b = b; }
    }

    private final NegativePlugin plugin;
    private final Map<UUID, Session> sessions = new HashMap<>();
    private final Map<UUID, UUID> requests = new HashMap<>();
    private final Map<UUID, Long> requestTime = new HashMap<>();

    Trading(NegativePlugin plugin) { this.plugin = plugin; }

    private boolean tradable(ItemStack it) { return plugin.weapons.serialOf(it) == null; }

    // ------------------------------------------------------------------ requests

    void command(Player p, String[] a) {
        if (a.length == 0) { p.sendMessage(Msg.err("Usage: /trade <player> | /trade accept | /trade cancel")); return; }
        String arg = a[0].toLowerCase(Locale.ROOT);
        if (arg.equals("cancel")) { Session s = sessions.get(p.getUniqueId()); if (s != null) cancel(s, p.getName() + " cancelled the trade.", null); else p.sendMessage(Msg.info("You are not trading.")); return; }
        Player target;
        if (arg.equals("accept")) {
            UUID from = requests.entrySet().stream().filter(e -> e.getValue().equals(p.getUniqueId())).map(Map.Entry::getKey).findFirst().orElse(null);
            target = from == null ? null : plugin.getServer().getPlayer(from);
            if (target == null) { p.sendMessage(Msg.err("You have no pending trade request.")); return; }
        } else {
            target = plugin.getServer().getPlayerExact(a[0]);
            if (target == null || plugin.data(target) == null) { p.sendMessage(Msg.err(a[0] + " is not online.")); return; }
        }
        if (target.equals(p)) { p.sendMessage(Msg.err("You cannot trade with yourself.")); return; }
        String problem = blocked(p, target);
        if (problem != null) { p.sendMessage(Msg.err(problem)); return; }
        UUID back = requests.get(target.getUniqueId());
        if (back != null && back.equals(p.getUniqueId()) && System.currentTimeMillis() - requestTime.getOrDefault(target.getUniqueId(), 0L) < 60_000L) {
            requests.remove(target.getUniqueId());
            start(target, p);
            return;
        }
        requests.put(p.getUniqueId(), target.getUniqueId());
        requestTime.put(p.getUniqueId(), System.currentTimeMillis());
        p.sendMessage(Msg.ok("Trade request sent to " + target.getName() + "."));
        target.sendMessage(Msg.ok(p.getName() + " wants to trade. Type /trade accept (expires in 60s)."));
    }

    private String blocked(Player a, Player b) {
        if (sessions.containsKey(a.getUniqueId()) || sessions.containsKey(b.getUniqueId())) return "Someone is already in a trade.";
        if (!a.getWorld().equals(b.getWorld())) return "You must be in the same world.";
        if (plugin.arenas.inSession(a) || plugin.arenas.inSession(b)) return "You cannot trade inside an arena.";
        PlayerData da = plugin.data(a), db = plugin.data(b);
        if (da != null && plugin.pvp.inCombat(da)) return "You cannot trade while in combat.";
        if (db != null && plugin.pvp.inCombat(db)) return b.getName() + " is in combat.";
        return null;
    }

    private void start(Player a, Player b) {
        Session s = new Session(a, b);
        s.ma = new TradeMenu(s, true);
        s.mb = new TradeMenu(s, false);
        sessions.put(a.getUniqueId(), s);
        sessions.put(b.getUniqueId(), s);
        s.ma.render();
        s.mb.render();
        a.openInventory(s.ma.inv);
        b.openInventory(s.mb.inv);
    }

    void cancelFor(Player p) {
        Session s = sessions.get(p.getUniqueId());
        if (s != null) cancel(s, p.getName() + " left the trade.", null);
        requests.remove(p.getUniqueId());
    }

    private void cancel(Session s, String why, Player closing) {
        if (s.finished) return;
        s.finished = true;
        sessions.remove(s.a.getUniqueId());
        sessions.remove(s.b.getUniqueId());
        for (ItemStack it : s.offerA) if (it != null && s.a.isOnline()) plugin.items.give(s.a, it);
        for (ItemStack it : s.offerB) if (it != null && s.b.isOnline()) plugin.items.give(s.b, it);
        s.a.sendMessage(Msg.info("Trade cancelled: " + why));
        s.b.sendMessage(Msg.info("Trade cancelled: " + why));
        if (!s.a.equals(closing)) s.a.closeInventory();
        if (!s.b.equals(closing)) s.b.closeInventory();
    }

    private void complete(Session s) {
        PlayerData da = plugin.data(s.a), db = plugin.data(s.b);
        if (da == null || db == null || da.coins < s.coinsA || db.coins < s.coinsB) { cancel(s, "someone no longer has the coins offered.", null); return; }
        s.finished = true;
        sessions.remove(s.a.getUniqueId());
        sessions.remove(s.b.getUniqueId());
        da.coins += s.coinsB - s.coinsA;
        db.coins += s.coinsA - s.coinsB;
        for (ItemStack it : s.offerB) if (it != null) plugin.items.give(s.a, it);
        for (ItemStack it : s.offerA) if (it != null) plugin.items.give(s.b, it);
        plugin.store.save(da);
        plugin.store.save(db);
        s.a.sendMessage(Msg.ok("Trade complete with " + s.b.getName() + "."));
        s.b.sendMessage(Msg.ok("Trade complete with " + s.a.getName() + "."));
        Fx.sound(s.a.getLocation(), "negativesmp:ui.mana_gain", 0.8f, 1.1f);
        Fx.sound(s.b.getLocation(), "negativesmp:ui.mana_gain", 0.8f, 1.1f);
        s.a.closeInventory();
        s.b.closeInventory();
    }

    private void changed(Session s) {
        s.readyA = false;
        s.readyB = false;
        s.ma.render();
        s.mb.render();
    }

    // ------------------------------------------------------------------ the window

    final class TradeMenu extends Menus.Menu {
        final Session s;
        final boolean isA;

        TradeMenu(Session s, boolean isA) {
            this.s = s;
            this.isA = isA;
            Player owner = isA ? s.a : s.b, other = isA ? s.b : s.a;
            this.inv = Bukkit.createInventory(this, 54, Msg.bold("Trade with " + other.getName(), Msg.PURPLE));
        }

        private ItemStack[] mine() { return isA ? s.offerA : s.offerB; }
        private ItemStack[] theirs() { return isA ? s.offerB : s.offerA; }
        private static int mySlot(int idx) { return (idx / 4) * 9 + idx % 4; }
        private static int theirSlot(int idx) { return (idx / 4) * 9 + 5 + idx % 4; }
        private static int myIndex(int slot) { int row = slot / 9, col = slot % 9; return row <= 3 && col <= 3 ? row * 4 + col : -1; }

        void render() {
            for (int i = 0; i < 54; i++) inv.setItem(i, plugin.menus.icon("ui_border_dark", Component.text(" "), null));
            for (int i = 0; i < 16; i++) {
                inv.setItem(mySlot(i), mine()[i]);
                inv.setItem(theirSlot(i), theirs()[i] == null ? null : theirs()[i].clone());
            }
            long myCoins = isA ? s.coinsA : s.coinsB, theirCoins = isA ? s.coinsB : s.coinsA;
            boolean myReady = isA ? s.readyA : s.readyB, theirReady = isA ? s.readyB : s.readyA;
            inv.setItem(36, plugin.menus.icon("ui_coin", Msg.bold("You offer " + myCoins + " coins", Msg.GOLD), null));
            inv.setItem(37, plugin.menus.icon("ui_next", Msg.t("+10 coins", Msg.GOLD), null));
            inv.setItem(38, plugin.menus.icon("ui_next", Msg.t("+100 coins", Msg.GOLD), null));
            inv.setItem(39, plugin.menus.icon("ui_next", Msg.t("+1000 coins", Msg.GOLD), null));
            inv.setItem(40, plugin.menus.icon("ui_cancel", Msg.t("Reset coins", Msg.RED), null));
            inv.setItem(44, plugin.menus.icon("ui_coin", Msg.bold("They offer " + theirCoins + " coins", Msg.GOLD), null));
            inv.setItem(45, plugin.menus.icon(myReady ? "ui_confirm" : "ui_info", Msg.bold(myReady ? "You are ready (click to undo)" : "Click when you are happy", myReady ? Msg.GREEN : Msg.WHITE), null));
            inv.setItem(49, plugin.menus.icon("ui_close", Msg.t("Cancel trade", Msg.RED), List.of(Msg.t("Origin weapons cannot be traded.", Msg.DARK))));
            inv.setItem(53, plugin.menus.icon(theirReady ? "ui_confirm" : "ui_locked", Msg.t(theirReady ? "They are ready" : "They have not confirmed", theirReady ? Msg.GREEN : Msg.GREY), null));
        }

        @Override void click(Player p, int slot) { }

        @Override void handle(InventoryClickEvent e, Player p) {
            int raw = e.getRawSlot();
            boolean top = e.getClickedInventory() == e.getInventory();
            ItemStack[] mine = mine();
            if (!top) {
                if (e.isShiftClick()) {
                    ItemStack it = e.getCurrentItem();
                    if (it == null || it.getType() == Material.AIR) return;
                    if (!tradable(it)) { Flash.send(p, Msg.t("Origin weapons are bound to you and cannot be traded.", Msg.RED)); return; }
                    for (int i = 0; i < 16; i++) if (mine[i] == null) { mine[i] = it.clone(); e.setCurrentItem(null); changed(s); return; }
                    Flash.send(p, Msg.t("Your offer is full.", Msg.RED));
                }
                return;
            }
            int idx = myIndex(raw);
            if (idx >= 0) {
                ItemStack cur = e.getCursor();
                ItemStack inSlot = mine[idx];
                if (cur != null && cur.getType() != Material.AIR) {
                    if (!tradable(cur)) { Flash.send(p, Msg.t("Origin weapons are bound to you and cannot be traded.", Msg.RED)); return; }
                    mine[idx] = cur.clone();
                    p.setItemOnCursor(inSlot);
                } else if (inSlot != null) {
                    p.setItemOnCursor(inSlot);
                    mine[idx] = null;
                } else return;
                changed(s);
                return;
            }
            PlayerData d = plugin.data(p);
            long have = d == null ? 0 : d.coins;
            switch (raw) {
                case 37, 38, 39 -> {
                    long add = raw == 37 ? 10 : raw == 38 ? 100 : 1000;
                    long cur = isA ? s.coinsA : s.coinsB;
                    long now = Math.min(have, cur + add);
                    if (isA) s.coinsA = now; else s.coinsB = now;
                    changed(s);
                }
                case 40 -> { if (isA) s.coinsA = 0; else s.coinsB = 0; changed(s); }
                case 45 -> {
                    if (isA) s.readyA = !s.readyA; else s.readyB = !s.readyB;
                    s.ma.render();
                    s.mb.render();
                    if (s.readyA && s.readyB) complete(s);
                }
                case 49 -> cancel(s, p.getName() + " cancelled the trade.", null);
                default -> { }
            }
        }

        @Override void close(Player p) { if (!s.finished) cancel(s, p.getName() + " closed the trade window.", p); }
    }
}
