package net.negativesmp.plugin;

import net.kyori.adventure.text.Component;
import net.negativesmp.core.KillResult;
import net.negativesmp.core.ManaEvent;
import net.negativesmp.core.origin.OriginDef;
import net.negativesmp.core.origin.WeaponDef;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemStack;

import java.net.InetSocketAddress;
import java.util.List;
import java.util.Random;

/** Kill handling, anti-farm reporting, kill messages, bounties and combat tagging. */
final class Pvp {
    private final NegativePlugin plugin;
    private final Random random = new Random();

    Pvp(NegativePlugin plugin) { this.plugin = plugin; }

    boolean inCombat(PlayerData d) { return d.combatUntil > System.currentTimeMillis(); }

    void tag(Player a, Player b) {
        long until = System.currentTimeMillis() + plugin.getConfig().getInt("pvp.combat-tag-seconds", 15) * 1000L;
        PlayerData da = plugin.data(a), db = plugin.data(b);
        if (da != null) { boolean first = !inCombat(da); da.combatUntil = until; da.lastAttacker = b.getUniqueId(); if (first) Flash.send(a, Msg.t("In combat: do not log out", Msg.RED)); }
        if (db != null) { boolean first = !inCombat(db); db.combatUntil = until; db.lastAttacker = a.getUniqueId(); if (first) Flash.send(b, Msg.t("In combat: do not log out", Msg.RED)); }
    }

    private static String ip(Player p) {
        InetSocketAddress a = p.getAddress();
        return a == null || a.getAddress() == null ? p.getUniqueId().toString() : a.getAddress().getHostAddress();
    }

    void handleKill(Player killer, Player victim, PlayerDeathEvent ev) {
        PlayerData kd = plugin.data(killer), vd = plugin.data(victim);
        if (kd == null || vd == null) return;
        long alive = System.currentTimeMillis() - vd.aliveSince;
        boolean shielded = plugin.crafting.hasCrystal(victim);
        KillResult r = plugin.mana.recordKill(kd.profile, vd.profile, ip(killer).equals(ip(victim)), alive, shielded);
        if (r.events().stream().anyMatch(x -> x.type() == ManaEvent.Type.MANA_SHIELDED)) {
            boolean used = ev != null ? plugin.crafting.consumeFromDrops(ev.getDrops()) : plugin.crafting.consumeFromInventory(victim);
            if (used) {
                victim.sendMessage(Msg.ok("Your Mana Crystal shattered and kept your mana safe."));
                Fx.particles(victim.getLocation().add(0, 1, 0), "ENCHANT", 40, 0.6);
            } else {
                plugin.notifier.handle(plugin.mana.removeMana(vd.profile, plugin.mana.config().deathLoss));
            }
        }
        plugin.notifier.handle(r.events());
        plugin.passives.onKill(killer, kd);
        if (r.counted()) {
            long reward = Math.round(plugin.getConfig().getLong("economy.kill-reward", 20) * plugin.events.mult("coins"));
            plugin.earn(killer, kd, reward);
            killer.sendMessage(Msg.info("+" + reward + " coins"));
            if (vd.bounty > 0) {
                long pay = Math.round(vd.bounty * plugin.events.mult("bounty"));
                plugin.earn(killer, kd, pay);
                plugin.getServer().broadcast(Msg.ok(killer.getName() + " claimed the " + pay + " coin bounty on " + victim.getName() + "."));
                vd.bounty = 0;
            }
            double shardChance = plugin.getConfig().getDouble("crafting.shard-chance", 0.15) * plugin.events.mult("shards");
            if (random.nextDouble() < shardChance) {
                plugin.items.give(killer, plugin.crafting.create("negative_shard", 1));
                killer.sendMessage(Msg.info("You found a Negative Shard."));
            }
            OriginDef vo = plugin.reg.origin(vd.profile.origin());
            if (vo != null && random.nextDouble() < plugin.getConfig().getDouble("crafting.fragment-chance", 0.25)) {
                plugin.items.give(killer, plugin.crafting.create("fragment_" + vo.id(), 1));
                killer.sendMessage(Msg.info("You took a Fragment of " + vo.name() + "."));
            }
            plugin.progress.add(killer, "kills", 1);
            plugin.progress.max(killer, "streak_max", kd.profile.streak());
            int step = plugin.getConfig().getInt("pvp.streak-announce-every", 5);
            int streak = kd.profile.streak();
            if (step > 0 && streak >= step && streak % step == 0) {
                int add = streak * plugin.getConfig().getInt("pvp.bounty-per-streak", 50);
                kd.bounty = Math.max(kd.bounty, add);
                plugin.getServer().broadcast(Msg.ok(killer.getName() + " is on a " + streak + " kill streak. Bounty: " + kd.bounty + " coins."));
            }
        } else {
            killer.sendMessage(Msg.info("No mana gained from that kill: " + reason(r.reason())));
        }
        if (ev != null) ev.deathMessage(killMessage(killer, victim));
    }

    private static String reason(KillResult.Reason r) {
        return switch (r) {
            case SAME_IP -> "same network address as the victim";
            case SPAWN_KILL -> "the victim had only just spawned";
            case VICTIM_NO_MANA -> "the victim has no mana";
            case PAIR_COOLDOWN -> "you recently killed this player";
            case RATE_LIMIT -> "you have gained mana from too many kills this hour";
            default -> "the kill did not count";
        };
    }

    private Component killMessage(Player killer, Player victim) {
        List<String> templates = plugin.getConfig().getStringList("pvp.kill-messages");
        if (templates.isEmpty()) templates = List.of("{killer} killed {victim} with {weapon}");
        String t = templates.get(random.nextInt(templates.size()));
        ItemStack hand = killer.getInventory().getItemInMainHand();
        WeaponDef w = plugin.weapons.defOf(hand);
        String weapon = w != null ? w.name() : (hand.getType() == Material.AIR ? "bare hands" : hand.getType().name().toLowerCase().replace('_', ' '));
        return Msg.t(t.replace("{killer}", killer.getName()).replace("{victim}", victim.getName()).replace("{weapon}", weapon), Msg.GREY);
    }
}
