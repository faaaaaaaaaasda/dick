package net.negativesmp.plugin;

import net.kyori.adventure.text.Component;
import net.negativesmp.core.origin.BossDef;
import net.negativesmp.core.origin.OriginDef;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;
import java.util.Map;

/** Boss reward items: Origin Essence, Boss Trophy and Heart Crystal. */
final class Items {
    private final NegativePlugin plugin;
    private final NamespacedKey keyKind;

    Items(NegativePlugin plugin) {
        this.plugin = plugin;
        this.keyKind = new NamespacedKey(plugin, "item_kind");
    }

    private ItemStack base(String model, Component name, List<Component> lore, String kind) {
        ItemStack it = new ItemStack(Material.PAPER);
        ItemMeta m = it.getItemMeta();
        m.setItemModel(new NamespacedKey(plugin, model));
        m.displayName(name);
        m.lore(lore);
        m.setEnchantmentGlintOverride(true);
        m.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
        m.getPersistentDataContainer().set(keyKind, PersistentDataType.STRING, kind);
        it.setItemMeta(m);
        return it;
    }

    ItemStack essence(OriginDef o) {
        List<Component> lore = Menus.wrap("Right-click to reset all of your ability and weapon cooldowns at once. Only the " + o.name() + " Origin can use it.", 38, Msg.GREY);
        lore.add(0, Msg.t("Boss reward \u00b7 " + o.name() + " only", Msg.hex(o.color())));
        return base("essence_" + o.id(), Msg.bold("Essence of " + o.name(), Msg.hex(o.color())), lore, "essence:" + o.id());
    }

    ItemStack trophy(BossDef b) {
        int coins = plugin.getConfig().getInt("bosses.trophy-coins", 250);
        List<Component> lore = Menus.wrap("Proof that you stood against " + b.name() + ". Right-click to trade it for " + coins + " coins.", 38, Msg.GREY);
        lore.add(0, Msg.t("Boss trophy", Msg.GOLD));
        return base("trophy_" + b.id(), Msg.bold(b.name() + " Trophy", Msg.GOLD), lore, "trophy:" + b.id());
    }

    ItemStack heartCrystal() {
        int cap = plugin.getConfig().getInt("bosses.heart-cap", 3);
        List<Component> lore = Menus.wrap("Right-click to gain one extra heart permanently. You can gain up to " + cap + ".", 38, Msg.GREY);
        lore.add(0, Msg.t("Rare boss reward", Msg.RED));
        return base("heart_crystal", Msg.bold("Heart Crystal", Msg.RED), lore, "heart");
    }

    String kindOf(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(keyKind, PersistentDataType.STRING);
    }

    void give(Player p, ItemStack it) {
        Map<Integer, ItemStack> left = p.getInventory().addItem(it);
        for (ItemStack s : left.values()) p.getWorld().dropItemNaturally(p.getLocation(), s);
    }

    /** Right-click handler. Returns true if the item was one of ours (so the event should be cancelled). */
    boolean use(Player p, ItemStack item) {
        String kind = kindOf(item);
        if (kind == null) return false;
        PlayerData d = plugin.data(p);
        if (d == null) return true;
        if (kind.startsWith("essence:")) {
            String id = kind.substring("essence:".length());
            OriginDef o = plugin.reg.origin(id);
            if (o == null) return true;
            if (!id.equals(d.profile.origin())) { Flash.send(p, Msg.t("This essence belongs to the " + o.name() + " Origin.", Msg.RED)); return true; }
            plugin.cooldowns.clear(p.getUniqueId());
            consume(p);
            Fx.particles(p.getLocation().add(0, 1, 0), o.particle2(), 50, 0.8);
            Fx.sound(p.getLocation(), "negativesmp:ui.unlock", 1f, 1.3f);
            p.sendMessage(Msg.ok("All of your cooldowns have been reset."));
        } else if (kind.startsWith("trophy:")) {
            long coins = plugin.getConfig().getInt("bosses.trophy-coins", 250);
            plugin.earn(p, d, coins);
            consume(p);
            plugin.store.save(d);
            Fx.sound(p.getLocation(), "negativesmp:ui.mana_gain", 0.8f, 1.2f);
            p.sendMessage(Msg.ok("Traded the trophy for " + coins + " coins."));
        } else if (kind.equals("heart")) {
            int cap = plugin.getConfig().getInt("bosses.heart-cap", 3);
            if (d.bonusHearts >= cap) { Flash.send(p, Msg.t("You already have the maximum of " + cap + " extra hearts.", Msg.RED)); return true; }
            d.bonusHearts++;
            consume(p);
            plugin.passives.refreshAttributes(p);
            plugin.engine.healSelf(p, 2);
            plugin.store.save(d);
            Fx.particles(p.getLocation().add(0, 1.5, 0), "TOTEM_OF_UNDYING", 40, 0.6);
            Fx.sound(p.getLocation(), "negativesmp:ui.mana_max", 1f, 1.2f);
            p.sendMessage(Msg.ok("You gained a heart permanently (" + d.bonusHearts + "/" + cap + ")."));
        }
        return true;
    }

    private void consume(Player p) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        hand.setAmount(hand.getAmount() - 1);
        p.getInventory().setItemInMainHand(hand.getAmount() <= 0 ? null : hand);
    }
}
