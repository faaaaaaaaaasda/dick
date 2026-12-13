package net.negativesmp.plugin;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

/** A server-wide player marketplace: list the item in your hand for coins; anyone can buy it, even if you are offline. */
final class Market {
    static final class Listing {
        final long id;
        final UUID seller;
        final String sellerName;
        final long price;
        final String data;
        Listing(long id, UUID seller, String sellerName, long price, String data) { this.id = id; this.seller = seller; this.sellerName = sellerName; this.price = price; this.data = data; }
    }

    private final NegativePlugin plugin;
    private final List<Listing> listings = new ArrayList<>();
    private long next = 1;

    Market(NegativePlugin plugin) { this.plugin = plugin; }

    // ------------------------------------------------------------------ persistence

    void load() {
        listings.clear();
        if (!(plugin.store.readJson("market.json") instanceof Map<?, ?> m)) return;
        if (m.get("next") instanceof Number n) next = n.longValue();
        if (m.get("listings") instanceof List<?> l) {
            for (Object o : l) {
                if (!(o instanceof Map<?, ?> lm)) continue;
                try {
                    listings.add(new Listing(((Number) lm.get("id")).longValue(), UUID.fromString(String.valueOf(lm.get("seller"))), String.valueOf(lm.get("name")),
                        ((Number) lm.get("price")).longValue(), String.valueOf(lm.get("item"))));
                } catch (RuntimeException ignored) { }
            }
        }
    }

    void save() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("next", next);
        List<Object> l = new ArrayList<>();
        for (Listing x : listings) {
            Map<String, Object> lm = new LinkedHashMap<>();
            lm.put("id", x.id); lm.put("seller", x.seller.toString()); lm.put("name", x.sellerName); lm.put("price", x.price); lm.put("item", x.data);
            l.add(lm);
        }
        m.put("listings", l);
        plugin.store.writeJson("market.json", m);
    }

    private static String encode(ItemStack it) { return Base64.getEncoder().encodeToString(it.serializeAsBytes()); }
    private static ItemStack decode(String s) { return ItemStack.deserializeBytes(Base64.getDecoder().decode(s)); }

    // ------------------------------------------------------------------ commands

    void command(Player p, String[] a) {
        String sub = a.length == 0 ? "browse" : a[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "sell" -> {
                if (a.length < 2) { p.sendMessage(Msg.err("Usage: /shop sell <price>  (sells the whole stack in your hand)")); return; }
                long price;
                try { price = Long.parseLong(a[1]); } catch (NumberFormatException ex) { p.sendMessage(Msg.err("The price must be a whole number of coins.")); return; }
                String err = sell(p, price);
                if (err != null) p.sendMessage(Msg.err(err));
            }
            case "mine" -> openMine(p);
            default -> openBrowse(p, 0);
        }
    }

    private String sell(Player p, long price) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand == null || hand.getType() == Material.AIR) return "Hold the item you want to sell.";
        if (plugin.weapons.serialOf(hand) != null) return "Origin weapons are bound to you and cannot be sold.";
        if (price < 1 || price > 1_000_000) return "The price must be between 1 and 1,000,000 coins.";
        int max = plugin.getConfig().getInt("market.max-listings-per-player", 10);
        if (listings.stream().filter(x -> x.seller.equals(p.getUniqueId())).count() >= max) return "You already have " + max + " listings. Use /shop mine to remove some.";
        ItemStack stack = hand.clone();
        listings.add(new Listing(next++, p.getUniqueId(), p.getName(), price, encode(stack)));
        p.getInventory().setItemInMainHand(null);
        save();
        p.sendMessage(Msg.ok("Listed " + stack.getAmount() + " item(s) for " + price + " coins. Players can find it with /shop."));
        return null;
    }

    private ItemStack display(Listing l, boolean mine) {
        ItemStack it = decode(l.data);
        ItemMeta m = it.getItemMeta();
        List<Component> lore = m.lore() == null ? new ArrayList<>() : new ArrayList<>(m.lore());
        lore.add(Component.empty());
        lore.add(Msg.t("Price: " + l.price + " coins", Msg.GOLD));
        lore.add(Msg.t("Seller: " + l.sellerName, Msg.GREY));
        lore.add(Msg.t(mine ? "Click to take it back off the market" : "Click to buy", Msg.DARK));
        m.lore(lore);
        it.setItemMeta(m);
        return it;
    }

    void openBrowse(Player p, int page) {
        List<Listing> sorted = new ArrayList<>(listings);
        sorted.sort((x, y) -> Long.compare(y.id, x.id));
        int per = 45, pages = Math.max(1, (sorted.size() + per - 1) / per), pg = Math.max(0, Math.min(page, pages - 1));
        Menus.Menu m = new Menus.Menu() {
            @Override void click(Player pl, int slot) {
                if (slot == 45 && pg > 0) { plugin.getServer().getScheduler().runTask(plugin, () -> openBrowse(pl, pg - 1)); return; }
                if (slot == 53 && pg < pages - 1) { plugin.getServer().getScheduler().runTask(plugin, () -> openBrowse(pl, pg + 1)); return; }
                if (slot == 49) { pl.closeInventory(); return; }
                int idx = pg * per + slot;
                if (slot < 45 && idx < sorted.size()) { buy(pl, sorted.get(idx).id); plugin.getServer().getScheduler().runTask(plugin, () -> openBrowse(pl, pg)); }
            }
        };
        m.inv = Bukkit.createInventory(m, 54, Msg.bold("Market " + (pg + 1) + "/" + pages, Msg.GOLD));
        for (int i = 0; i < 45; i++) { int idx = pg * per + i; if (idx < sorted.size()) m.inv.setItem(i, display(sorted.get(idx), false)); }
        m.inv.setItem(45, plugin.menus.icon("ui_prev", Msg.t(pg > 0 ? "Previous page" : " ", Msg.GREY), null));
        m.inv.setItem(49, plugin.menus.icon("ui_close", Msg.t("Close", Msg.RED), List.of(Msg.t("/shop sell <price> lists the item in your hand", Msg.GREY), Msg.t("/shop mine manages your listings", Msg.GREY))));
        m.inv.setItem(53, plugin.menus.icon("ui_next", Msg.t(pg < pages - 1 ? "Next page" : " ", Msg.GREY), null));
        p.openInventory(m.inv);
    }

    void openMine(Player p) {
        List<Listing> mine = new ArrayList<>();
        for (Listing l : listings) if (l.seller.equals(p.getUniqueId())) mine.add(l);
        Menus.Menu m = new Menus.Menu() {
            @Override void click(Player pl, int slot) {
                if (slot == 49) { pl.closeInventory(); return; }
                if (slot < 45 && slot < mine.size()) {
                    Listing l = mine.get(slot);
                    if (listings.remove(l)) { plugin.items.give(pl, decode(l.data)); save(); pl.sendMessage(Msg.ok("Listing removed and the item returned to you.")); }
                    plugin.getServer().getScheduler().runTask(plugin, () -> openMine(pl));
                }
            }
        };
        m.inv = Bukkit.createInventory(m, 54, Msg.bold("Your listings", Msg.GOLD));
        for (int i = 0; i < mine.size() && i < 45; i++) m.inv.setItem(i, display(mine.get(i), true));
        m.inv.setItem(49, plugin.menus.icon("ui_close", Msg.t("Close", Msg.RED), null));
        p.openInventory(m.inv);
    }

    private void buy(Player p, long id) {
        Listing l = null;
        for (Listing x : listings) if (x.id == id) l = x;
        if (l == null) { p.sendMessage(Msg.err("That item was just sold or removed.")); return; }
        if (l.seller.equals(p.getUniqueId())) { p.sendMessage(Msg.info("That is your own listing. Use /shop mine to take it back.")); return; }
        PlayerData d = plugin.data(p);
        if (d == null || d.coins < l.price) { p.sendMessage(Msg.err("You need " + l.price + " coins.")); return; }
        listings.remove(l);
        d.coins -= l.price;
        plugin.items.give(p, decode(l.data));
        long net = l.price - Math.round(l.price * plugin.getConfig().getDouble("market.tax", 0.05));
        Player sp = plugin.getServer().getPlayer(l.seller);
        PlayerData sd = plugin.dataOrLoad(l.seller);
        if (sp != null && plugin.data(sp) != null) plugin.earn(sp, sd, net); else sd.coins += net;
        plugin.store.save(sd);
        plugin.store.save(d);
        save();
        p.sendMessage(Msg.ok("Bought it for " + l.price + " coins."));
        if (sp != null) sp.sendMessage(Msg.ok(p.getName() + " bought your listing: +" + net + " coins (after tax)."));
        Fx.sound(p.getLocation(), "negativesmp:ui.mana_gain", 0.8f, 1.1f);
    }
}
