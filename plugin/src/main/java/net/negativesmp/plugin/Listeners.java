package net.negativesmp.plugin;

import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import io.papermc.paper.event.player.PlayerArmorChangeEvent;
import net.kyori.adventure.text.Component;
import net.negativesmp.core.WeaponLedger;
import net.negativesmp.core.origin.OriginDef;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.Iterator;
import java.util.UUID;

/** Game events: join/quit, damage and passives, deaths and mana, ability casting, weapon rules, chat. */
final class Listeners implements Listener {
    private final NegativePlugin plugin;

    Listeners(NegativePlugin plugin) { this.plugin = plugin; }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) { plugin.attach(e.getPlayer()); }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) { plugin.detach(e.getPlayer()); }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        PlayerData d = plugin.data(p);
        if (d == null) return;
        d.aliveSince = System.currentTimeMillis();
        d.combatUntil = 0;
        Location arenaLoc = plugin.arenas.respawnLocation(p);
        if (arenaLoc != null) e.setRespawnLocation(arenaLoc);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> { plugin.passives.refreshAttributes(p); plugin.hud.refresh(p); }, 2L);
    }

    // ------------------------------------------------------------------ damage

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        Entity victimEntity = e.getEntity();
        Player attacker = null;
        Entity source = null;
        boolean melee = false;
        if (e instanceof EntityDamageByEntityEvent be) {
            Entity damager = be.getDamager();
            source = damager;
            if (damager instanceof Player pl) {
                attacker = pl;
                melee = e.getCause() == DamageCause.ENTITY_ATTACK || e.getCause() == DamageCause.ENTITY_SWEEP_ATTACK;
            } else if (damager instanceof Projectile pr && pr.getShooter() instanceof Player pl) {
                attacker = pl;
                source = pl;
            }
        }
        if (attacker != null && victimEntity instanceof Player vp && !attacker.equals(vp) && plugin.social.sameTeam(attacker, vp)) {
            e.setCancelled(true);
            return;
        }
        boolean ability = plugin.engine.inAbility;
        PlayerData ad = attacker == null ? null : plugin.data(attacker);
        if (attacker != null && ad != null) {
            if (melee) {
                ItemStack hand = attacker.getInventory().getItemInMainHand();
                if (plugin.weapons.serialOf(hand) != null && plugin.weapons.statusFor(attacker, hand) != WeaponLedger.Status.VALID) {
                    e.setCancelled(true);
                    Flash.send(attacker, Msg.t("This weapon does not answer to you.", Msg.RED));
                    return;
                }
            }
            double mult = plugin.engine.markMultiplier(attacker, victimEntity);
            if (!ability) mult *= plugin.passives.dealtMultiplier(attacker, ad);
            if (mult != 1) e.setDamage(e.getDamage() * mult);
            if (melee && !ability && victimEntity instanceof LivingEntity lv) plugin.crafting.onAttack(attacker, lv, e);
        }
        if (victimEntity instanceof Player vp) {
            PlayerData vd = plugin.data(vp);
            if (vd != null) {
                double dmg = e.getDamage() * plugin.passives.takenMultiplier(vd, e.getCause());
                if (attacker != null) dmg *= 1 - plugin.crafting.bulwarkReduction(vp);
                dmg = plugin.engine.incoming(vp, e.getCause(), dmg, source);
                if (dmg <= 0) { e.setCancelled(true); return; }
                e.setDamage(dmg);
                plugin.getServer().getScheduler().runTaskLater(plugin, () -> plugin.passives.checkLowHp(vp), 1L);
            }
            if (attacker != null && !attacker.equals(vp) && !(plugin.arenas.inSession(attacker) && plugin.arenas.inSession(vp))) plugin.pvp.tag(attacker, vp);
        }
        if (attacker != null && ad != null && !ability && melee && victimEntity instanceof LivingEntity victim) {
            plugin.passives.onHit(attacker, ad, victim);
            plugin.weapons.onHit(attacker, attacker.getInventory().getItemInMainHand(), victim);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent e) {
        Player v = e.getEntity();
        PlayerData vd = plugin.data(v);
        if (vd == null) return;
        if (plugin.arenas.handleDeath(e)) return;
        Iterator<ItemStack> it = e.getDrops().iterator();
        while (it.hasNext()) {
            ItemStack s = it.next();
            if (plugin.weapons.serialOf(s) != null) { e.getItemsToKeep().add(s); it.remove(); }
        }
        plugin.engine.forget(v.getUniqueId());
        if (vd.combatLogged) { vd.combatLogged = false; return; }
        Player k = v.getKiller();
        if (k == null && plugin.pvp.inCombat(vd) && vd.lastAttacker != null) k = plugin.getServer().getPlayer(vd.lastAttacker);
        if (k != null && !k.equals(v)) plugin.pvp.handleKill(k, v, e);
        vd.combatUntil = 0;
        vd.lastAttacker = null;
    }

    @EventHandler
    public void onEntityDeath(EntityDeathEvent e) {
        if (plugin.engine.ownerOf(e.getEntity()) != null) { e.getDrops().clear(); e.setDroppedExp(0); }
    }

    @EventHandler
    public void onTarget(EntityTargetLivingEntityEvent e) {
        if (!(e.getTarget() instanceof Player t)) return;
        String owner = plugin.engine.ownerOf(e.getEntity());
        if (owner == null) return;
        UUID ou = UUID.fromString(owner);
        if (ou.equals(t.getUniqueId()) || plugin.social.sameTeamUuid(ou, t.getUniqueId())) e.setCancelled(true);
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        if (plugin.engine.roots.isEmpty() || !plugin.engine.isRooted(e.getPlayer().getUniqueId())) return;
        Location f = e.getFrom(), t = e.getTo();
        if (t == null) return;
        if (f.getX() != t.getX() || f.getZ() != t.getZ() || t.getY() > f.getY()) {
            Location n = f.clone();
            n.setYaw(t.getYaw());
            n.setPitch(t.getPitch());
            e.setTo(n);
        }
    }

    // ------------------------------------------------------------------ casting

    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        PlayerData d = plugin.data(p);
        if (d == null) return;
        e.setCancelled(true);
        if (d.profile.origin() == null) { Flash.send(p, Msg.t("Choose an Origin first: /origin", Msg.RED)); return; }
        if (p.isSneaking()) plugin.abilities.cycle(p);
        else plugin.abilities.cast(p, d.selectedSlot);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Action a = e.getAction();
        if (a != Action.RIGHT_CLICK_AIR && a != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack it = e.getItem();
        if (it != null && plugin.crafting.use(e.getPlayer(), it)) { e.setCancelled(true); return; }
        if (it != null && plugin.items.kindOf(it) != null) { e.setCancelled(true); plugin.items.use(e.getPlayer(), it); return; }
        if (it == null || plugin.weapons.serialOf(it) == null) return;
        if (a == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null && e.getClickedBlock().getType().isInteractable()) return;
        plugin.weapons.castSpecial(e.getPlayer(), it);
    }

    @EventHandler
    public void onCraft(CraftItemEvent e) {
        if (e.getWhoClicked() instanceof Player p && plugin.crafting.idOf(e.getCurrentItem()) != null) plugin.progress.add(p, "crafts", 1);
    }

    @EventHandler
    public void onArmorChange(PlayerArmorChangeEvent e) {
        Player p = e.getPlayer();
        plugin.getServer().getScheduler().runTask(plugin, () -> plugin.passives.refreshAttributes(p));
    }

    // ------------------------------------------------------------------ weapon rules

    @EventHandler(ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        ItemStack stack = e.getItem().getItemStack();
        String serial = plugin.weapons.serialOf(stack);
        if (serial == null) return;
        WeaponLedger.Status st = plugin.weapons.statusFor(p, stack);
        if (st == WeaponLedger.Status.VALID) return;
        e.setCancelled(true);
        if (st == WeaponLedger.Status.UNKNOWN || st == WeaponLedger.Status.REVOKED) e.getItem().remove();
        Flash.send(p, Msg.t("That weapon is not yours.", Msg.RED));
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (plugin.weapons.serialOf(e.getItemDrop().getItemStack()) == null) return;
        e.setCancelled(true);
        e.getPlayer().sendActionBar(Msg.t("Origin weapons are bound to you and cannot be dropped.", Msg.GREY));
    }

    @EventHandler
    public void onOpen(InventoryOpenEvent e) {
        switch (e.getInventory().getType()) {
            case CHEST, BARREL, SHULKER_BOX, HOPPER, DISPENSER, DROPPER -> {
                if (!(e.getInventory().getHolder() instanceof Menus.Menu)) plugin.weapons.audit(e.getInventory());
            }
            default -> { }
        }
    }

    // ------------------------------------------------------------------ chat

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        PlayerData d = plugin.data(e.getPlayer());
        OriginDef o = d == null ? null : plugin.reg.origin(d.profile.origin());
        e.renderer(ChatRenderer.viewerUnaware((source, name, message) -> {
            Component tag = o == null ? Component.empty() : Msg.t("[" + o.name() + "] ", Msg.hex(o.color()));
            return tag.append(Msg.t(source.getName(), Msg.WHITE)).append(Msg.t(" \u00bb ", Msg.DARK)).append(message.colorIfAbsent(Msg.GREY));
        }));
    }
}
