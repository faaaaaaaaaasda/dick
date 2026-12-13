package net.negativesmp.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.negativesmp.core.WeaponLedger;
import net.negativesmp.core.origin.OriginDef;
import net.negativesmp.core.origin.StatusSpec;
import net.negativesmp.core.origin.WeaponDef;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;

/** Builds weapon items, enforces ownership, destroys copies, and fires weapon specials. */
final class Weapons {
    private final NegativePlugin plugin;
    private final NamespacedKey keySerial, keyId;

    Weapons(NegativePlugin plugin) {
        this.plugin = plugin;
        this.keySerial = new NamespacedKey(plugin, "weapon_serial");
        this.keyId = new NamespacedKey(plugin, "weapon_id");
    }

    static TextColor rarityColor(String rarity) {
        return switch (rarity) {
            case "CURSED" -> Msg.RED;
            case "ABYSSAL" -> Msg.PURPLE;
            default -> Msg.WHITE;
        };
    }

    ItemStack create(WeaponDef w, String serial) {
        ItemStack item = new ItemStack(Material.NETHERITE_SWORD);
        ItemMeta m = item.getItemMeta();
        TextColor rc = rarityColor(w.rarity());
        m.displayName(Msg.t(w.name(), rc).decorate(TextDecoration.BOLD));
        List<Component> lore = new ArrayList<>();
        lore.add(Msg.t(w.rarity() + " \u00b7 " + w.origin().toUpperCase(Locale.ROOT) + " ORIGIN WEAPON", rc));
        lore.add(Component.empty());
        lore.add(Msg.t(w.description(), Msg.GREY));
        lore.add(Component.empty());
        lore.add(Msg.t("Damage " + trim(w.damage()) + "  \u00b7  Speed " + trim(w.attackSpeed()), Msg.WHITE));
        lore.add(Msg.t("Right-click: " + w.specialName() + " (" + trim(w.specialCooldown()) + "s cooldown)", Msg.PURPLE));
        if (w.hitIgnite() > 0 || !w.hitTarget().isEmpty() || !w.hitSelf().isEmpty()) {
            StringBuilder sb = new StringBuilder(Math.round(w.hitChance() * 100) + "% on hit: ");
            List<String> parts = new ArrayList<>();
            if (w.hitIgnite() > 0) parts.add("ignite " + trim(w.hitIgnite()) + "s");
            for (StatusSpec s : w.hitTarget()) parts.add(s.describe());
            for (StatusSpec s : w.hitSelf()) parts.add("you gain " + s.describe());
            lore.add(Msg.t(sb + String.join(", ", parts), Msg.GREY));
        }
        lore.add(Component.empty());
        lore.add(Msg.t("Bound to its owner. Cannot be dropped or duplicated.", Msg.DARK));
        m.lore(lore);
        m.setItemModel(new NamespacedKey(plugin, "weapon_" + w.id()));
        m.setUnbreakable(true);
        m.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE);
        m.setEnchantmentGlintOverride(true);
        m.addAttributeModifier(Attribute.ATTACK_DAMAGE, new AttributeModifier(new NamespacedKey(plugin, "w_dmg_" + w.id()), w.damage() - 1, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
        m.addAttributeModifier(Attribute.ATTACK_SPEED, new AttributeModifier(new NamespacedKey(plugin, "w_spd_" + w.id()), w.attackSpeed() - 4, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
        m.getPersistentDataContainer().set(keySerial, PersistentDataType.STRING, serial);
        m.getPersistentDataContainer().set(keyId, PersistentDataType.STRING, w.id());
        item.setItemMeta(m);
        return item;
    }

    private static String trim(double d) { return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d); }

    String serialOf(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(keySerial, PersistentDataType.STRING);
    }

    WeaponDef defOf(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        String id = item.getItemMeta().getPersistentDataContainer().get(keyId, PersistentDataType.STRING);
        return id == null ? null : plugin.reg.weaponsById.get(id);
    }

    void give(Player p, WeaponDef w, String serial) {
        Map<Integer, ItemStack> left = p.getInventory().addItem(create(w, serial));
        for (ItemStack s : left.values()) p.getWorld().dropItemNaturally(p.getLocation(), s);
    }

    WeaponLedger.Status statusFor(Player p, ItemStack item) {
        String serial = serialOf(item);
        PlayerData d = plugin.data(p);
        if (serial == null || d == null) return WeaponLedger.Status.UNKNOWN;
        return plugin.ledger.validate(serial, p.getUniqueId(), d.profile.origin());
    }

    /** Right-click special. */
    void castSpecial(Player p, ItemStack item) {
        WeaponDef w = defOf(item);
        if (w == null) return;
        WeaponLedger.Status st = statusFor(p, item);
        if (st != WeaponLedger.Status.VALID) { Flash.send(p, Msg.t("This weapon does not answer to you.", Msg.RED)); return; }
        String key = "weapon:" + w.id();
        long cd = (long) (w.specialCooldown() * 1000);
        if (!plugin.cooldowns.tryUse(p.getUniqueId(), key, cd)) {
            Flash.send(p, Msg.t(w.specialName() + " ready in " + String.format("%.1f", plugin.cooldowns.remainingMs(p.getUniqueId(), key) / 1000.0) + "s", Msg.GREY));
            return;
        }
        OriginDef o = plugin.reg.origin(w.origin());
        Fx.sound(p.getLocation(), "negativesmp:weapon." + w.id() + ".special", 1f, 1f);
        Flash.send(p, Msg.t(w.specialName(), rarityColor(w.rarity())));
        Fx.castAnimation(p.getLocation(), o.particle(), o.particle2(), 1 + Math.abs(w.id().hashCode()) % 10);
        plugin.progress.add(p, "casts", 1);
        plugin.engine.run(new AbilityEngine.Ctx(p, o.particle(), o.particle2()), w.special());
    }

    /** On-hit effects for the weapon in the attacker's hand. */
    void onHit(Player attacker, ItemStack hand, org.bukkit.entity.LivingEntity victim) {
        WeaponDef w = defOf(hand);
        if (w == null || Math.random() >= w.hitChance()) return;
        if (w.hitIgnite() > 0) victim.setFireTicks((int) (w.hitIgnite() * 20));
        for (StatusSpec s : w.hitTarget()) plugin.engine.status(victim, s);
        for (StatusSpec s : w.hitSelf()) plugin.engine.status(attacker, s);
        OriginDef o = plugin.reg.origin(w.origin());
        Fx.particles(victim.getLocation().add(0, 1, 0), o.particle(), 10, 0.4);
    }

    // ------------------------------------------------------------------ anti-duplication

    /** Scans every online player's inventory and ender chest and removes invalid or duplicated weapon items. */
    void auditOnline() { audit(null); }

    /** Also checks a container someone just opened. */
    void audit(Inventory container) {
        List<WeaponLedger.Sighting> seen = new ArrayList<>();
        Map<String, Runnable> removers = new HashMap<>();
        Map<String, UUID> notify = new HashMap<>();
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            PlayerData d = plugin.data(p);
            if (d == null) continue;
            scan(p.getInventory(), "inventory", p.getUniqueId(), d.profile.origin(), seen, removers, notify, p.getName());
            scan(p.getEnderChest(), "enderchest", p.getUniqueId(), d.profile.origin(), seen, removers, notify, p.getName());
        }
        if (container != null) scan(container, "container", null, null, seen, removers, notify, "container");
        if (seen.isEmpty()) return;
        for (WeaponLedger.Sighting s : plugin.ledger.audit(seen)) {
            Runnable r = removers.get(s.where());
            if (r == null) continue;
            r.run();
            plugin.getLogger().warning("Removed an invalid or duplicated weapon (" + s.serial() + ") from " + s.where());
            UUID owner = notify.get(s.where());
            Player op = owner == null ? null : plugin.getServer().getPlayer(owner);
            if (op != null) op.sendMessage(Msg.err("A weapon that was invalid or a copy was removed from your inventory."));
        }
    }

    private void scan(Inventory inv, String label, UUID holder, String holderOrigin, List<WeaponLedger.Sighting> seen,
                      Map<String, Runnable> removers, Map<String, UUID> notify, String who) {
        ItemStack[] contents = inv.getContents();
        for (int i = 0; i < contents.length; i++) {
            String serial = serialOf(contents[i]);
            if (serial == null) continue;
            final int slot = i;
            String where = label + ":" + who + ":" + slot;
            boolean inOwner = holder != null && plugin.ledger.validate(serial, holder, holderOrigin) == WeaponLedger.Status.VALID;
            seen.add(new WeaponLedger.Sighting(serial, holder, holderOrigin, where, inOwner));
            removers.put(where, () -> inv.setItem(slot, null));
            notify.put(where, holder);
        }
    }

    /** Admin: remove every weapon item the player carries and revoke them. */
    int removeFrom(Player target) {
        int n = 0;
        for (Inventory inv : new Inventory[]{target.getInventory(), target.getEnderChest()}) {
            ItemStack[] c = inv.getContents();
            for (int i = 0; i < c.length; i++) {
                if (serialOf(c[i]) != null) { inv.setItem(i, null); n++; }
            }
        }
        plugin.ledger.revokeAll(target.getUniqueId());
        plugin.saveLedger();
        return n;
    }
}
