package net.negativesmp.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.negativesmp.core.origin.AbilityDef;
import net.negativesmp.core.origin.Content;
import net.negativesmp.core.origin.EffectSpec;
import net.negativesmp.core.origin.OriginDef;
import net.negativesmp.core.origin.StatusSpec;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.inventory.meta.components.EquippableComponent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.*;

/** Custom items, recipes, armor sets, enchantment tomes, upgrade runes, mana crystals, and the recipe viewer. */
final class Crafting {
    record Mod(Attribute attr, double amount, AttributeModifier.Operation op) {}

    private final NegativePlugin plugin;
    private final NamespacedKey keyId, keyEnch, keyEnchLines;
    private final Map<String, Content.Item> items = new LinkedHashMap<>();
    private final Map<String, Content.Enchant> enchants = new LinkedHashMap<>();
    private final List<NamespacedKey> recipeKeys = new ArrayList<>();

    Crafting(NegativePlugin plugin) {
        this.plugin = plugin;
        keyId = new NamespacedKey(plugin, "content_id");
        keyEnch = new NamespacedKey(plugin, "enchants");
        keyEnchLines = new NamespacedKey(plugin, "enchant_lines");
        for (Content.Item i : plugin.reg.content.items()) items.put(i.id(), i);
        for (Content.Enchant e : plugin.reg.content.enchants()) enchants.put(e.id(), e);
    }

    // ------------------------------------------------------------------ item factory

    ItemStack create(String id, int amount) {
        Content.Item it = items.get(id);
        if (it == null) throw new IllegalArgumentException("Unknown item " + id);
        Material mat = switch (it.kind()) {
            case "POTION" -> Material.POTION;
            case "WEAPON" -> Material.NETHERITE_SWORD;
            case "ARMOR" -> Material.valueOf("NETHERITE_" + it.str("base"));
            default -> Material.PAPER;
        };
        ItemStack stack = new ItemStack(mat);
        stack.setAmount(amount);
        ItemMeta m = stack.getItemMeta();
        TextColor color = Msg.hex(it.color());
        boolean rare = List.of("BOSS_CORE", "RUNE", "TOME", "CRYSTAL", "WEAPON", "ARMOR").contains(it.kind());
        m.displayName(rare ? Msg.bold(it.name(), color) : Msg.t(it.name(), color));
        List<Component> lore = new ArrayList<>();
        lore.add(Msg.t(label(it), Msg.GREY));
        lore.addAll(Menus.wrap(it.desc(), 38, Msg.GREY));
        m.setItemModel(new NamespacedKey(plugin, it.id()));
        m.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
        if (List.of("BOSS_CORE", "RUNE", "TOME", "CRYSTAL").contains(it.kind())) m.setEnchantmentGlintOverride(true);
        switch (it.kind()) {
            case "POTION" -> {
                PotionMeta pm = (PotionMeta) m;
                pm.setColor(Color.fromRGB(Integer.parseInt(it.color().substring(1), 16)));
                lore.add(Component.empty());
                for (StatusSpec s : it.effects()) {
                    PotionEffectType t = PotionEffectType.getByKey(NamespacedKey.minecraft(s.effect()));
                    if (t != null) pm.addCustomEffect(new PotionEffect(t, (int) (s.dur() * 20), s.amp(), false, true, true), true);
                    lore.add(Msg.t(s.describe(), Msg.PURPLE));
                }
            }
            case "WEAPON" -> {
                m.setUnbreakable(false);
                m.addAttributeModifier(Attribute.ATTACK_DAMAGE, new AttributeModifier(new NamespacedKey(plugin, "c_dmg_" + id), it.num("damage") - 1, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
                m.addAttributeModifier(Attribute.ATTACK_SPEED, new AttributeModifier(new NamespacedKey(plugin, "c_spd_" + id), it.num("speed") - 4, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
                lore.add(Component.empty());
                lore.add(Msg.t("Damage " + trim(it.num("damage")) + "  \u00b7  Speed " + trim(it.num("speed")), Msg.WHITE));
            }
            case "ARMOR" -> {
                EquipmentSlot slot = EquipmentSlot.valueOf(it.str("slot"));
                EquipmentSlotGroup group = switch (it.str("slot")) { case "HEAD" -> EquipmentSlotGroup.HEAD; case "CHEST" -> EquipmentSlotGroup.CHEST; case "LEGS" -> EquipmentSlotGroup.LEGS; default -> EquipmentSlotGroup.FEET; };
                addMod(m, Attribute.ARMOR, "armor", id, it.num("armor"), AttributeModifier.Operation.ADD_NUMBER, group);
                addMod(m, Attribute.ARMOR_TOUGHNESS, "tough", id, it.num("toughness"), AttributeModifier.Operation.ADD_NUMBER, group);
                if (it.num("health") > 0) addMod(m, Attribute.MAX_HEALTH, "hp", id, it.num("health"), AttributeModifier.Operation.ADD_NUMBER, group);
                if (it.num("speed") > 0) addMod(m, Attribute.MOVEMENT_SPEED, "spd", id, it.num("speed"), AttributeModifier.Operation.ADD_SCALAR, group);
                EquippableComponent eq = m.getEquippable();
                eq.setSlot(slot);
                eq.setModel(new NamespacedKey(plugin, it.str("set")));
                m.setEquippable(eq);
                Content.ArmorSet set = setOf(it.str("set"));
                lore.add(Component.empty());
                lore.add(Msg.t("Armor " + trim(it.num("armor")) + (it.num("toughness") > 0 ? "  \u00b7  Toughness " + trim(it.num("toughness")) : "") + (it.num("health") > 0 ? "  \u00b7  +" + trim(it.num("health") / 2) + " heart" : "") + (it.num("speed") > 0 ? "  \u00b7  +" + Math.round(it.num("speed") * 100) + "% speed" : ""), Msg.WHITE));
                if (set != null) lore.add(Msg.t("Full " + set.name() + " set: " + setBonusText(set), Msg.PURPLE));
            }
            case "RUNE" -> lore.add(Msg.t("Right-click: upgrade your selected ability (max level " + plugin.getConfig().getInt("upgrades.max-level", 3) + ").", Msg.PURPLE));
            case "TOME" -> lore.add(Msg.t("Hold the item in your off-hand, then right-click.", Msg.PURPLE));
            default -> { }
        }
        m.lore(lore);
        m.getPersistentDataContainer().set(keyId, PersistentDataType.STRING, id);
        stack.setItemMeta(m);
        return stack;
    }

    private void addMod(ItemMeta m, Attribute a, String tag, String id, double amount, AttributeModifier.Operation op, EquipmentSlotGroup g) {
        if (amount == 0) return;
        m.addAttributeModifier(a, new AttributeModifier(new NamespacedKey(plugin, "c_" + tag + "_" + id), amount, op, g));
    }

    private static String label(Content.Item it) {
        return switch (it.kind()) {
            case "MATERIAL" -> "Crafting material";
            case "BOSS_CORE" -> "Boss core";
            case "FRAGMENT" -> "Origin fragment";
            case "CRYSTAL" -> "Mana crystal";
            case "RUNE" -> "Upgrade rune";
            case "TOME" -> "Enchantment tome";
            case "POTION" -> "Potion";
            case "WEAPON" -> "Weapon";
            default -> "Armor";
        };
    }

    private static String trim(double d) { return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d); }

    private Content.ArmorSet setOf(String id) {
        for (Content.ArmorSet s : plugin.reg.content.sets()) if (s.id().equals(id)) return s;
        return null;
    }

    private String setBonusText(Content.ArmorSet s) {
        StringBuilder b = new StringBuilder();
        for (EffectSpec e : s.bonus()) {
            if (b.length() > 0) b.append(", ");
            double amt = e.num("amount", 0);
            String attr = e.str("attribute").replace('_', ' ');
            b.append("MULT".equals(e.str("op")) ? "+" + Math.round(amt * 100) + "% " + attr : "+" + trim(amt) + " " + attr);
        }
        return b.toString();
    }

    String idOf(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(keyId, PersistentDataType.STRING);
    }

    // ------------------------------------------------------------------ recipes

    void registerRecipes() {
        for (NamespacedKey k : recipeKeys) plugin.getServer().removeRecipe(k);
        recipeKeys.clear();
        for (Content.Recipe r : plugin.reg.content.recipes()) {
            try {
                NamespacedKey key = new NamespacedKey(plugin, "recipe_" + r.id());
                ItemStack result = create(r.output(), r.count());
                Recipe built;
                if (r.type().equals("SHAPED")) {
                    ShapedRecipe sr = new ShapedRecipe(key, result);
                    sr.shape(r.pattern().toArray(new String[0]));
                    for (Map.Entry<String, String> e : r.key().entrySet()) sr.setIngredient(e.getKey().charAt(0), choice(e.getValue()));
                    built = sr;
                } else {
                    ShapelessRecipe sl = new ShapelessRecipe(key, result);
                    for (String ing : r.ingredients()) sl.addIngredient(choice(ing));
                    built = sl;
                }
                plugin.getServer().addRecipe(built);
                recipeKeys.add(key);
            } catch (RuntimeException ex) {
                plugin.getLogger().warning("Recipe " + r.id() + " was not registered: " + ex.getMessage());
            }
        }
        plugin.getLogger().info("Registered " + recipeKeys.size() + " of " + plugin.reg.content.recipes().size() + " custom recipes.");
    }

    private RecipeChoice choice(String token) {
        if (token.startsWith("item:")) return new RecipeChoice.ExactChoice(create(token.substring(5), 1));
        Material m = Material.matchMaterial(token);
        if (m == null) throw new IllegalArgumentException("unknown vanilla material " + token);
        return new RecipeChoice.MaterialChoice(m);
    }

    void discover(Player p) { p.discoverRecipes(recipeKeys); }

    // ------------------------------------------------------------------ armor sets and armor enchantments (runtime attribute modifiers)

    List<Mod> extraModifiers(Player p) {
        List<Mod> out = new ArrayList<>();
        ItemStack[] pieces = {p.getInventory().getHelmet(), p.getInventory().getChestplate(), p.getInventory().getLeggings(), p.getInventory().getBoots()};
        Map<String, Integer> setCount = new HashMap<>();
        for (ItemStack s : pieces) {
            Content.Item it = items.get(idOf(s));
            if (it != null && it.kind().equals("ARMOR")) setCount.merge(it.str("set"), 1, Integer::sum);
        }
        for (Content.ArmorSet set : plugin.reg.content.sets()) {
            if (setCount.getOrDefault(set.id(), 0) < 4) continue;
            for (EffectSpec e : set.bonus()) {
                Attribute a = Passives.attribute(e.str("attribute"));
                if (a != null) out.add(new Mod(a, e.num("amount", 0), "MULT".equals(e.str("op")) ? AttributeModifier.Operation.ADD_SCALAR : AttributeModifier.Operation.ADD_NUMBER));
            }
        }
        Map<String, Integer> boots = levels(pieces[3]), chest = levels(pieces[1]);
        if (boots.containsKey("fleetfoot")) out.add(new Mod(Attribute.MOVEMENT_SPEED, enchants.get("fleetfoot").perLevel() * boots.get("fleetfoot"), AttributeModifier.Operation.ADD_SCALAR));
        if (chest.containsKey("vitality")) out.add(new Mod(Attribute.MAX_HEALTH, enchants.get("vitality").perLevel() * chest.get("vitality"), AttributeModifier.Operation.ADD_NUMBER));
        return out;
    }

    // ------------------------------------------------------------------ enchantments

    Map<String, Integer> levels(ItemStack item) {
        Map<String, Integer> out = new LinkedHashMap<>();
        if (item == null || !item.hasItemMeta()) return out;
        String raw = item.getItemMeta().getPersistentDataContainer().get(keyEnch, PersistentDataType.STRING);
        if (raw == null || raw.isBlank()) return out;
        for (String part : raw.split(";")) {
            String[] kv = part.split(":");
            if (kv.length == 2 && enchants.containsKey(kv[0])) {
                try { out.put(kv[0], Integer.parseInt(kv[1])); } catch (NumberFormatException ignored) { }
            }
        }
        return out;
    }

    private boolean eligible(Content.Enchant e, ItemStack item) {
        if (item == null || plugin.weapons.serialOf(item) != null) return false;
        String t = item.getType().name();
        return switch (e.target()) {
            case "WEAPON" -> t.endsWith("_SWORD") || t.endsWith("_AXE");
            case "ARMOR" -> t.endsWith("_HELMET") || t.endsWith("_CHESTPLATE") || t.endsWith("_LEGGINGS") || t.endsWith("_BOOTS");
            case "BOOTS" -> t.endsWith("_BOOTS");
            default -> t.endsWith("_CHESTPLATE");
        };
    }

    private static final String[] ROMAN = {"", "I", "II", "III"};

    private boolean applyTome(Player p, ItemStack tome, Content.Enchant e) {
        ItemStack off = p.getInventory().getItemInOffHand();
        if (!eligible(e, off)) { Flash.send(p, Msg.t("Hold a valid " + e.target().toLowerCase(Locale.ROOT) + " in your off-hand (Origin weapons cannot be enchanted).", Msg.RED)); return true; }
        Map<String, Integer> lv = levels(off);
        int cur = lv.getOrDefault(e.id(), 0);
        if (cur >= e.maxLevel()) { Flash.send(p, Msg.t(e.name() + " is already at its maximum level.", Msg.RED)); return true; }
        lv.put(e.id(), cur + 1);
        ItemMeta m = off.getItemMeta();
        StringBuilder raw = new StringBuilder();
        for (Map.Entry<String, Integer> en : lv.entrySet()) { if (raw.length() > 0) raw.append(';'); raw.append(en.getKey()).append(':').append(en.getValue()); }
        m.getPersistentDataContainer().set(keyEnch, PersistentDataType.STRING, raw.toString());
        List<Component> lore = m.lore() == null ? new ArrayList<>() : new ArrayList<>(m.lore());
        Integer old = m.getPersistentDataContainer().get(keyEnchLines, PersistentDataType.INTEGER);
        for (int i = 0; old != null && i < old && !lore.isEmpty(); i++) lore.remove(lore.size() - 1);
        for (Map.Entry<String, Integer> en : lv.entrySet()) lore.add(Msg.t("\u25c6 " + enchants.get(en.getKey()).name() + " " + ROMAN[Math.min(3, en.getValue())], Msg.GOLD));
        m.getPersistentDataContainer().set(keyEnchLines, PersistentDataType.INTEGER, lv.size());
        m.lore(lore);
        off.setItemMeta(m);
        p.getInventory().setItemInOffHand(off);
        consumeOne(p);
        plugin.passives.refreshAttributes(p);
        plugin.progress.add(p, "enchants", 1);
        Fx.particles(p.getLocation().add(0, 1.2, 0), "ENCHANT", 40, 0.6);
        Fx.sound(p.getLocation(), "negativesmp:ui.unlock", 1f, 1.1f);
        p.sendMessage(Msg.ok(e.name() + " " + ROMAN[cur + 1] + " applied."));
        return true;
    }

    /** Weapon enchantments, run from the damage handler for melee hits. */
    void onAttack(Player attacker, LivingEntity victim, org.bukkit.event.entity.EntityDamageEvent ev) {
        ItemStack hand = attacker.getInventory().getItemInMainHand();
        Map<String, Integer> lv = levels(hand);
        if (lv.isEmpty()) return;
        Integer ex = lv.get("executioner");
        if (ex != null) {
            org.bukkit.attribute.AttributeInstance mh = victim.getAttribute(Attribute.MAX_HEALTH);
            if (mh != null && victim.getHealth() <= 0.35 * mh.getValue()) ev.setDamage(ev.getDamage() * (1 + enchants.get("executioner").perLevel() * ex));
        }
        Integer ls = lv.get("lifesteal");
        if (ls != null) plugin.engine.healSelf(attacker, Math.min(4, ev.getDamage() * enchants.get("lifesteal").perLevel() * ls));
        Integer vn = lv.get("venomous");
        if (vn != null && Math.random() < enchants.get("venomous").perLevel() * vn) plugin.engine.status(victim, new StatusSpec("poison", 0, 4));
    }

    /** Fraction of player-dealt damage removed by Bulwark across worn armor (capped). */
    double bulwarkReduction(Player victim) {
        int total = 0;
        for (ItemStack s : new ItemStack[]{victim.getInventory().getHelmet(), victim.getInventory().getChestplate(), victim.getInventory().getLeggings(), victim.getInventory().getBoots()}) total += levels(s).getOrDefault("bulwark", 0);
        return Math.min(0.30, total * enchants.get("bulwark").perLevel());
    }

    // ------------------------------------------------------------------ runes, crystals, use

    /** Right-click handler for runes, tomes and crystals. Returns true if the item was handled. */
    boolean use(Player p, ItemStack item) {
        Content.Item it = items.get(idOf(item));
        if (it == null) return false;
        PlayerData d = plugin.data(p);
        if (d == null) return false;
        switch (it.kind()) {
            case "TOME" -> { return applyTome(p, item, enchants.get(it.str("enchant"))); }
            case "CRYSTAL" -> { Flash.send(p, Msg.t("Keep it in your inventory. It shatters to save 1 mana if a player kills you.", Msg.PURPLE)); return true; }
            case "RUNE" -> {
                OriginDef o = plugin.reg.origin(d.profile.origin());
                if (o == null || !o.id().equals(it.str("origin"))) { Flash.send(p, Msg.t("This rune belongs to another Origin.", Msg.RED)); return true; }
                plugin.abilities.ensureSelection(d);
                AbilityDef a = o.abilities().get(d.selectedSlot - 1);
                if (a.passive() || !d.profile.isUnlocked(o.id(), a.slot())) { Flash.send(p, Msg.t("Select an unlocked, castable ability first (Shift+F or /abilities).", Msg.RED)); return true; }
                int max = plugin.getConfig().getInt("upgrades.max-level", 3), lvl = d.upgrades.getOrDefault(a.id(), 0);
                if (lvl >= max) { Flash.send(p, Msg.t(a.name() + " is already at its maximum upgrade level.", Msg.RED)); return true; }
                d.upgrades.put(a.id(), lvl + 1);
                consumeOne(p);
                plugin.progress.add(p, "upgrades", 1);
                plugin.store.save(d);
                Fx.particles(p.getLocation().add(0, 1.2, 0), o.particle2(), 40, 0.6);
                Fx.sound(p.getLocation(), "negativesmp:ui.unlock", 1f, 1.2f);
                p.sendMessage(Msg.ok(a.name() + " upgraded to level " + (lvl + 1) + "/" + max + ": cooldown " + cooldownText(a, lvl + 1) + "."));
                return true;
            }
            default -> { return false; }
        }
    }

    double cooldownFactor(PlayerData d, AbilityDef a) {
        double per = plugin.getConfig().getDouble("upgrades.cooldown-reduction-per-level", 0.08);
        return 1.0 - per * Math.min(d.upgrades.getOrDefault(a.id(), 0), plugin.getConfig().getInt("upgrades.max-level", 3));
    }

    String cooldownText(AbilityDef a, int level) {
        double per = plugin.getConfig().getDouble("upgrades.cooldown-reduction-per-level", 0.08);
        return trim(Math.round(a.cooldown() * (1 - per * level) * 10) / 10.0) + "s";
    }

    private void consumeOne(Player p) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        hand.setAmount(hand.getAmount() - 1);
        p.getInventory().setItemInMainHand(hand.getAmount() <= 0 ? null : hand);
    }

    boolean hasCrystal(Player p) {
        for (ItemStack s : p.getInventory().getContents()) if ("mana_crystal".equals(idOf(s))) return true;
        return false;
    }

    /** Used when the victim's death drops can still be edited (a normal death). */
    boolean consumeFromDrops(List<ItemStack> drops) {
        for (ItemStack s : drops) {
            if ("mana_crystal".equals(idOf(s))) {
                s.setAmount(s.getAmount() - 1);
                if (s.getAmount() <= 0) drops.remove(s);
                return true;
            }
        }
        return false;
    }

    boolean consumeFromInventory(Player p) {
        ItemStack[] c = p.getInventory().getContents();
        for (int i = 0; i < c.length; i++) {
            if ("mana_crystal".equals(idOf(c[i]))) {
                c[i].setAmount(c[i].getAmount() - 1);
                p.getInventory().setItem(i, c[i].getAmount() <= 0 ? null : c[i]);
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ recipe viewer

    void openRecipes(Player p, int page) {
        List<Content.Recipe> crafted = plugin.reg.content.recipes();
        List<Content.Item> dropOnly = new ArrayList<>();
        for (Content.Item i : plugin.reg.content.items()) if (List.of("BOSS_CORE", "FRAGMENT").contains(i.kind()) || i.id().equals("negative_shard")) dropOnly.add(i);
        int per = 45, total = crafted.size() + dropOnly.size(), pages = Math.max(1, (total + per - 1) / per);
        int pg = Math.max(0, Math.min(page, pages - 1));
        Menus.Menu m = new Menus.Menu() {
            @Override void click(Player pl, int slot) {
                int idx = pg * per + slot;
                if (slot == 45 && pg > 0) { later(() -> openRecipes(pl, pg - 1)); return; }
                if (slot == 53 && pg < pages - 1) { later(() -> openRecipes(pl, pg + 1)); return; }
                if (slot == 49) { pl.closeInventory(); return; }
                if (slot < 45 && idx < crafted.size()) later(() -> openDetail(pl, crafted.get(idx), pg));
            }
        };
        m.inv = Bukkit.createInventory(m, 54, Msg.bold("Recipes " + (pg + 1) + "/" + pages, Msg.PURPLE));
        for (int i = 0; i < 45; i++) {
            int idx = pg * per + i;
            if (idx < crafted.size()) {
                ItemStack out = create(crafted.get(idx).output(), crafted.get(idx).count());
                ItemMeta im = out.getItemMeta();
                List<Component> lore = im.lore() == null ? new ArrayList<>() : new ArrayList<>(im.lore());
                lore.add(Component.empty());
                lore.add(Msg.t("Click to see the recipe", Msg.DARK));
                im.lore(lore);
                out.setItemMeta(im);
                m.inv.setItem(i, out);
            } else if (idx < total) {
                Content.Item it = dropOnly.get(idx - crafted.size());
                m.inv.setItem(i, create(it.id(), 1));
            }
        }
        m.inv.setItem(45, plugin.menus.icon("ui_prev", Msg.t(pg > 0 ? "Previous page" : " ", Msg.GREY), null));
        m.inv.setItem(49, plugin.menus.icon("ui_close", Msg.t("Close", Msg.RED), List.of(Msg.t("Craft these at a normal crafting table.", Msg.GREY), Msg.t("Last page: materials that only drop (shards from kills and bosses, fragments from kills, cores from bosses).", Msg.DARK))));
        m.inv.setItem(53, plugin.menus.icon("ui_next", Msg.t(pg < pages - 1 ? "Next page" : " ", Msg.GREY), null));
        p.openInventory(m.inv);
    }

    private void later(Runnable r) { plugin.getServer().getScheduler().runTask(plugin, r); }

    private ItemStack ingredientIcon(String token) {
        if (token.startsWith("item:")) return create(token.substring(5), 1);
        Material mat = Material.matchMaterial(token);
        return new ItemStack(mat == null ? Material.PAPER : mat);
    }

    private void openDetail(Player p, Content.Recipe r, int backPage) {
        Menus.Menu m = new Menus.Menu() {
            @Override void click(Player pl, int slot) { if (slot == 22) later(() -> openRecipes(pl, backPage)); }
        };
        m.inv = Bukkit.createInventory(m, 36, Msg.bold("Recipe", Msg.PURPLE));
        for (int i = 0; i < 36; i++) m.inv.setItem(i, plugin.menus.icon("ui_border_dark", Component.text(" "), null));
        int[] grid = {10, 11, 12, 19, 20, 21, 28, 29, 30};
        for (int g : grid) m.inv.setItem(g, null);
        if (r.type().equals("SHAPED")) {
            for (int row = 0; row < r.pattern().size(); row++) {
                String line = r.pattern().get(row);
                for (int col = 0; col < line.length(); col++) {
                    char ch = line.charAt(col);
                    if (ch != ' ') m.inv.setItem(grid[row * 3 + col], ingredientIcon(r.key().get(String.valueOf(ch))));
                }
            }
        } else {
            for (int i = 0; i < r.ingredients().size() && i < 9; i++) m.inv.setItem(grid[i], ingredientIcon(r.ingredients().get(i)));
        }
        m.inv.setItem(24, create(r.output(), r.count()));
        m.inv.setItem(22, plugin.menus.icon("ui_back", Msg.t("Back", Msg.WHITE), List.of(Msg.t(r.type().equals("SHAPED") ? "Shaped: keep this layout" : "Shapeless: any arrangement", Msg.GREY))));
        p.openInventory(m.inv);
    }
}
