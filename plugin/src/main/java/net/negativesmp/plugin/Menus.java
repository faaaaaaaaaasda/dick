package net.negativesmp.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.negativesmp.core.ManaEvent;
import net.negativesmp.core.origin.AbilityDef;
import net.negativesmp.core.origin.OriginDef;
import net.negativesmp.core.origin.WeaponDef;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

/** Origin selection, ability menu and stats menu. Icons use the resource pack's item models. */
final class Menus implements Listener {
    private static final int[] ORIGIN_SLOTS = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34};
    private static final int[] ABILITY_SLOTS = {11, 12, 13, 14, 15, 20, 21, 22, 23, 24};

    private final NegativePlugin plugin;

    Menus(NegativePlugin plugin) { this.plugin = plugin; }

    abstract static class Menu implements InventoryHolder {
        Inventory inv;
        abstract void click(Player p, int slot);
        /** Full click event; the default only forwards clicks inside this menu's own inventory. */
        void handle(InventoryClickEvent e, Player p) { if (e.getClickedInventory() == e.getInventory()) click(p, e.getRawSlot()); }
        void close(Player p) { }
        @Override public Inventory getInventory() { return inv; }
    }

    // ------------------------------------------------------------------ helpers

    ItemStack icon(String model, Component name, List<Component> lore) {
        ItemStack it = new ItemStack(Material.PAPER);
        ItemMeta m = it.getItemMeta();
        m.setItemModel(new NamespacedKey(plugin, model));
        m.displayName(name);
        if (lore != null) m.lore(lore);
        m.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
        it.setItemMeta(m);
        return it;
    }

    private void frame(Inventory inv, String model) {
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, icon(model, Component.text(" "), null));
    }

    static List<Component> wrap(String text, int width, TextColor color) {
        List<Component> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String w : text.split(" ")) {
            if (line.length() + w.length() + 1 > width) { out.add(Msg.t(line.toString(), color)); line = new StringBuilder(); }
            if (line.length() > 0) line.append(' ');
            line.append(w);
        }
        if (line.length() > 0) out.add(Msg.t(line.toString(), color));
        return out;
    }

    private void later(Runnable r) { plugin.getServer().getScheduler().runTask(plugin, r); }

    // ------------------------------------------------------------------ origin selection

    void openOrigins(Player p) {
        PlayerData d = plugin.data(p);
        boolean choosing = d != null && d.profile.origin() == null;
        Menu m = new Menu() {
            @Override void click(Player pl, int slot) {
                if (slot == 49) { pl.closeInventory(); return; }
                for (int i = 0; i < ORIGIN_SLOTS.length && i < plugin.reg.origins.size(); i++) {
                    if (ORIGIN_SLOTS[i] != slot) continue;
                    OriginDef o = new ArrayList<>(plugin.reg.origins.values()).get(i);
                    PlayerData pd = plugin.data(pl);
                    if (pd == null || pd.profile.origin() != null) { pl.sendMessage(Msg.info("You already have an Origin. Ask an admin to change it.")); return; }
                    later(() -> openConfirm(pl, o));
                    return;
                }
            }
        };
        m.inv = Bukkit.createInventory(m, 54, Msg.bold("Choose your Origin", Msg.RED));
        frame(m.inv, "ui_border_dark");
        int i = 0;
        for (OriginDef o : plugin.reg.origins.values()) {
            if (i >= ORIGIN_SLOTS.length) break;
            TextColor c = Msg.hex(o.color());
            List<Component> lore = new ArrayList<>();
            lore.add(Msg.t(o.tagline(), c));
            lore.add(Component.empty());
            lore.addAll(wrap(o.playstyle(), 38, Msg.GREY));
            lore.add(Component.empty());
            for (String s : o.strengths()) lore.add(Msg.t("+ " + s, Msg.GREEN));
            for (OriginDef.Weakness w : o.weaknesses()) lore.add(Msg.t("- " + w.text(), Msg.RED));
            lore.add(Component.empty());
            lore.add(Msg.t("Weapon: " + o.weaponName(), Msg.PURPLE));
            lore.add(Msg.t(choosing ? "Click to choose" : "Browse only", Msg.DARK));
            m.inv.setItem(ORIGIN_SLOTS[i++], icon("origin_" + o.id(), Msg.bold(o.name(), c), lore));
        }
        m.inv.setItem(49, icon("ui_close", Msg.t("Close", Msg.RED), null));
        p.openInventory(m.inv);
    }

    private void openConfirm(Player p, OriginDef o) {
        Menu m = new Menu() {
            @Override void click(Player pl, int slot) {
                if (slot == 15) { later(() -> openOrigins(pl)); return; }
                if (slot != 11) return;
                PlayerData d = plugin.data(pl);
                if (d == null || d.profile.origin() != null) { pl.closeInventory(); return; }
                List<ManaEvent> ev = plugin.mana.setOrigin(d.profile, o.id());
                plugin.notifier.handle(ev);
                plugin.passives.refreshAttributes(pl);
                plugin.abilities.ensureSelection(d);
                plugin.hud.refresh(pl);
                plugin.store.save(d);
                pl.closeInventory();
                plugin.getServer().broadcast(Msg.ok(pl.getName() + " has become " + o.name() + "."));
                Fx.sound(pl.getLocation(), "negativesmp:origin." + o.id() + ".cast", 1f, 1f);
                Fx.particles(pl.getLocation().add(0, 1, 0), o.particle(), 60, 1.0);
            }
        };
        m.inv = Bukkit.createInventory(m, 27, Msg.bold("Become " + o.name() + "?", Msg.hex(o.color())));
        frame(m.inv, "ui_border_dark");
        m.inv.setItem(13, icon("origin_" + o.id(), Msg.bold(o.name(), Msg.hex(o.color())), wrap(o.tagline(), 38, Msg.GREY)));
        m.inv.setItem(11, icon("ui_confirm", Msg.t("Confirm: this cannot be changed by you later", Msg.GREEN), null));
        m.inv.setItem(15, icon("ui_cancel", Msg.t("Go back", Msg.RED), null));
        p.openInventory(m.inv);
    }

    // ------------------------------------------------------------------ abilities

    void openAbilities(Player p) {
        PlayerData d = plugin.data(p);
        OriginDef o = d == null ? null : plugin.reg.origin(d.profile.origin());
        if (o == null) { p.sendMessage(Msg.err("You have no Origin yet. Use /origin.")); return; }
        Menu m = new Menu() {
            @Override void click(Player pl, int slot) {
                if (slot == 44) { pl.closeInventory(); return; }
                if (slot == 40) { later(() -> openStats(pl)); return; }
                for (int i = 0; i < ABILITY_SLOTS.length; i++) {
                    if (ABILITY_SLOTS[i] != slot) continue;
                    PlayerData pd = plugin.data(pl);
                    AbilityDef a = o.abilities().get(i);
                    if (pd == null) return;
                    if (a.passive()) { pl.sendMessage(Msg.info(a.name() + " is passive and always active once unlocked.")); return; }
                    if (!pd.profile.isUnlocked(o.id(), a.slot())) { pl.sendMessage(Msg.err(a.name() + " unlocks at " + plugin.mana.config().unlockAt[i] + " mana.")); return; }
                    pd.selectedSlot = a.slot();
                    pl.sendMessage(Msg.ok("Selected " + a.name() + ". Press F to cast it."));
                    later(() -> openAbilities(pl));
                    return;
                }
            }
        };
        m.inv = Bukkit.createInventory(m, 45, Msg.bold(o.name() + " Abilities", Msg.hex(o.color())));
        frame(m.inv, "ui_border_dark");
        TextColor oc = Msg.hex(o.color());
        for (int i = 0; i < ABILITY_SLOTS.length; i++) {
            AbilityDef a = o.abilities().get(i);
            boolean unlocked = d.profile.isUnlocked(o.id(), a.slot());
            int need = plugin.mana.config().unlockAt[i];
            List<Component> lore = new ArrayList<>();
            if (unlocked) {
                lore.add(Msg.t(a.cls().name().charAt(0) + a.cls().name().substring(1).toLowerCase(Locale.ROOT) + (a.passive() ? " \u00b7 always on" : ""), Msg.GREY));
                lore.add(Component.empty());
                lore.addAll(wrap(a.description(), 38, Msg.WHITE));
                lore.add(Component.empty());
                lore.add(Msg.t(a.statsLine(), Msg.PURPLE));
                int ul = d.upgrades.getOrDefault(a.id(), 0);
                if (ul > 0) lore.add(Msg.t("Upgrade " + ul + "/" + plugin.getConfig().getInt("upgrades.max-level", 3) + ": cooldown " + plugin.crafting.cooldownText(a, ul), Msg.GOLD));
                lore.add(Component.empty());
                lore.add(Msg.t(a.passive() ? "Unlocked" : (d.selectedSlot == a.slot() ? "\u25b6 Selected" : "Click to select"), a.passive() ? Msg.GREEN : (d.selectedSlot == a.slot() ? Msg.GOLD : Msg.DARK)));
                m.inv.setItem(ABILITY_SLOTS[i], icon("ability_" + a.id(), Msg.bold(a.name(), oc), lore));
            } else {
                lore.add(Msg.t("Unlocks at " + need + " mana (you have " + d.profile.mana() + ")", Msg.RED));
                lore.add(Msg.t("Kill players to earn mana.", Msg.DARK));
                m.inv.setItem(ABILITY_SLOTS[i], icon("ui_locked", Msg.t("Locked \u00b7 slot " + a.slot(), Msg.GREY), lore));
            }
        }
        WeaponDef w = plugin.reg.weaponsByOrigin.get(o.id());
        List<Component> wl = new ArrayList<>();
        if (w != null) {
            wl.addAll(wrap(w.description(), 38, Msg.GREY));
            wl.add(Component.empty());
            wl.add(Msg.t(w.statsLine(), Msg.PURPLE));
            wl.add(Component.empty());
            wl.add(Msg.t(d.profile.weaponIssuedFor(o.id()) ? "Earned. Right-click it to use its special." : "Reach " + plugin.mana.config().weaponMana + " mana to earn it.", Msg.DARK));
            m.inv.setItem(31, icon("weapon_" + w.id(), Msg.bold(w.name(), Weapons.rarityColor(w.rarity())), wl));
        }
        m.inv.setItem(40, icon("ui_stats", Msg.t("Your stats", Msg.WHITE), null));
        m.inv.setItem(36, icon("ui_info", Msg.t("How to use abilities", Msg.WHITE), List.of(
            Msg.t("F: cast the selected ability", Msg.GREY), Msg.t("Shift + F: cycle abilities", Msg.GREY),
            Msg.t("Right-click weapon: weapon special", Msg.GREY), Msg.t("Passives are always on.", Msg.GREY))));
        m.inv.setItem(44, icon("ui_close", Msg.t("Close", Msg.RED), null));
        p.openInventory(m.inv);
    }

    // ------------------------------------------------------------------ stats

    void openStats(Player p) {
        PlayerData d = plugin.data(p);
        if (d == null) return;
        Menu m = new Menu() {
            @Override void click(Player pl, int slot) {
                if (slot == 22) pl.closeInventory();
                if (slot == 11) { pl.closeInventory(); plugin.cmd.top(pl, "kills"); }
            }
        };
        m.inv = Bukkit.createInventory(m, 27, Msg.bold("Your Stats", Msg.PURPLE));
        frame(m.inv, "ui_border_purple");
        int deaths = Math.max(1, d.profile.deaths());
        m.inv.setItem(13, icon("ui_stats", Msg.bold(p.getName(), Msg.WHITE), List.of(
            Msg.t("Mana " + d.profile.mana() + "/" + plugin.mana.config().max, Msg.PURPLE),
            Msg.t("Kills " + d.profile.rankedKills() + "  Deaths " + d.profile.deaths() + "  K/D " + String.format("%.2f", d.profile.rankedKills() / (double) deaths), Msg.WHITE),
            Msg.t("Streak " + d.profile.streak() + "  Best " + d.profile.bestStreak(), Msg.WHITE),
            Msg.t("Coins " + d.coins + (d.bounty > 0 ? "  Bounty " + d.bounty : ""), Msg.GOLD))));
        m.inv.setItem(11, icon("ui_leaderboard", Msg.t("Leaderboard (kills)", Msg.WHITE), List.of(Msg.t("Click to list the top players", Msg.DARK))));
        m.inv.setItem(22, icon("ui_close", Msg.t("Close", Msg.RED), null));
        p.openInventory(m.inv);
    }

    // ------------------------------------------------------------------ events

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Menu m)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() == e.getInventory()) Fx.sound(p.getLocation(), "negativesmp:ui.click", 0.5f, 1f);
        m.handle(e, p);
    }

    @EventHandler
    public void onClose(org.bukkit.event.inventory.InventoryCloseEvent e) {
        if (e.getInventory().getHolder() instanceof Menu m && e.getPlayer() instanceof Player p) m.close(p);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }
}
