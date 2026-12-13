package net.negativesmp.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import net.negativesmp.core.ManaEvent;
import net.negativesmp.core.origin.AbilityDef;
import net.negativesmp.core.origin.OriginDef;
import net.negativesmp.core.origin.WeaponDef;
import org.bukkit.entity.Player;

import java.util.List;

/** Turns core ManaEvents into messages, titles, sounds and the weapon hand-out. */
final class Notifier {
    private final NegativePlugin plugin;

    Notifier(NegativePlugin plugin) { this.plugin = plugin; }

    void handle(List<ManaEvent> events) {
        boolean refresh = false;
        for (ManaEvent ev : events) {
            Player p = plugin.getServer().getPlayer(ev.player());
            if (p == null) {
                if (ev.type() == ManaEvent.Type.WEAPON_GRANTED) plugin.getLogger().severe("A weapon was issued to offline player " + ev.player() + " (serial " + ev.detail() + "). Re-issue it with /negative weapon give.");
                continue;
            }
            PlayerData d = plugin.data(p);
            switch (ev.type()) {
                case MANA_GAINED -> {
                    p.sendMessage(Msg.ok("Mana " + ev.detail() + "  (" + ev.value() + "/" + plugin.mana.config().max + ")"));
                    Fx.sound(p.getLocation(), "negativesmp:ui.mana_gain", 0.8f, 1f);
                    Fx.particles(p.getLocation().add(0, 1.5, 0), "ENCHANT", 25, 0.5);
                }
                case MANA_LOST -> {
                    p.sendMessage(Msg.info("Mana " + ev.detail() + "  (" + ev.value() + "/" + plugin.mana.config().max + ")"));
                    Fx.sound(p.getLocation(), "negativesmp:ui.mana_lose", 0.8f, 1f);
                }
                case MANA_MAX -> {
                    p.showTitle(Title.title(Msg.bold("MAX MANA", Msg.PURPLE), Msg.t("Your power is complete", Msg.GREY)));
                    Fx.sound(p.getLocation(), "negativesmp:ui.mana_max", 1f, 1f);
                }
                case ABILITY_UNLOCKED -> {
                    OriginDef o = plugin.reg.origin(ev.detail());
                    if (o == null || ev.value() < 1 || ev.value() > o.abilities().size()) break;
                    AbilityDef a = o.abilities().get(ev.value() - 1);
                    p.showTitle(Title.title(Msg.bold("Ability Unlocked", Msg.RED), Msg.t(a.name(), Msg.hex(o.color()))));
                    p.sendMessage(Msg.ok("Unlocked " + a.name() + (a.passive() ? " (passive, always on)" : " (use /abilities to select it, F to cast)")));
                    Fx.sound(p.getLocation(), "negativesmp:ui.unlock", 1f, 1f);
                    refresh = true;
                }
                case WEAPON_GRANTED -> {
                    WeaponDef w = d == null ? null : plugin.reg.weaponsByOrigin.get(d.profile.origin());
                    if (w == null) break;
                    plugin.weapons.give(p, w, ev.detail());
                    if (d != null) plugin.store.save(d);
                    plugin.saveLedger();
                    p.showTitle(Title.title(Msg.bold(w.name(), Weapons.rarityColor(w.rarity())), Msg.t("Your Origin weapon is yours", Msg.GREY)));
                    plugin.getServer().broadcast(Msg.ok(p.getName() + " has reached full power and claimed the " + w.name() + "."));
                    Fx.sound(p.getLocation(), "negativesmp:ui.weapon_granted", 1f, 1f);
                }
            }
        }
        java.util.Set<java.util.UUID> saved = new java.util.HashSet<>();
        for (ManaEvent ev : events) {
            PlayerData pd = plugin.online.get(ev.player());
            if (pd != null && saved.add(ev.player())) plugin.store.save(pd);
        }
        for (java.util.UUID id : saved) {
            Player pp = plugin.getServer().getPlayer(id);
            PlayerData pd = plugin.online.get(id);
            if (pp == null || pd == null) continue;
            plugin.progress.max(pp, "mana_max", pd.profile.mana());
            OriginDef po = plugin.reg.origin(pd.profile.origin());
            if (po != null) plugin.progress.max(pp, "abilities_unlocked", pd.profile.unlockedSlots(po.id()).size());
        }
        if (refresh) {
            for (ManaEvent ev : events) {
                Player p = plugin.getServer().getPlayer(ev.player());
                if (p != null) plugin.passives.refreshAttributes(p);
            }
        }
    }
}
