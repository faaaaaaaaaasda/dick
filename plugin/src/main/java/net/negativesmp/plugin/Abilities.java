package net.negativesmp.plugin;

import net.negativesmp.core.origin.AbilityDef;
import net.negativesmp.core.origin.OriginDef;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/** Casting, selecting and cooldowns for Origin abilities. Cast with F; Shift+F cycles the selected ability. */
final class Abilities {
    private final NegativePlugin plugin;

    Abilities(NegativePlugin plugin) { this.plugin = plugin; }

    List<Integer> castable(PlayerData d) {
        List<Integer> out = new ArrayList<>();
        OriginDef o = plugin.reg.origin(d.profile.origin());
        if (o == null) return out;
        for (AbilityDef a : o.abilities()) if (!a.passive() && d.profile.isUnlocked(o.id(), a.slot())) out.add(a.slot());
        return out;
    }

    void ensureSelection(PlayerData d) {
        List<Integer> c = castable(d);
        if (!c.isEmpty() && !c.contains(d.selectedSlot)) d.selectedSlot = c.get(0);
    }

    void cycle(Player p) {
        PlayerData d = plugin.data(p);
        if (d == null) return;
        List<Integer> c = castable(d);
        if (c.isEmpty()) { Flash.send(p, Msg.t("No castable abilities unlocked yet", Msg.GREY)); return; }
        int idx = c.indexOf(d.selectedSlot);
        d.selectedSlot = c.get((idx + 1) % c.size());
        OriginDef o = plugin.reg.origin(d.profile.origin());
        Flash.send(p, Msg.t("Selected: " + o.abilities().get(d.selectedSlot - 1).name(), Msg.hex(o.color())));
        Fx.sound(p.getLocation(), "negativesmp:ui.click", 0.6f, 1.2f);
    }

    void cast(Player p, int slot) {
        PlayerData d = plugin.data(p);
        if (d == null) return;
        OriginDef o = plugin.reg.origin(d.profile.origin());
        if (o == null) { p.sendMessage(Msg.err("You have no Origin yet. Use /origin.")); return; }
        if (slot < 1 || slot > o.abilities().size()) return;
        AbilityDef a = o.abilities().get(slot - 1);
        if (a.passive()) { Flash.send(p, Msg.t(a.name() + " is passive and always active", Msg.GREY)); return; }
        if (!d.profile.isUnlocked(o.id(), slot)) {
            Flash.send(p, Msg.t(a.name() + " is locked: unlocks at " + plugin.mana.config().unlockAt[slot - 1] + " mana", Msg.RED));
            Fx.sound(p.getLocation(), "negativesmp:ui.error", 0.6f, 1f);
            return;
        }
        long cd = (long) (a.cooldown() * 1000 * plugin.crafting.cooldownFactor(d, a));
        if (!plugin.cooldowns.tryUse(p.getUniqueId(), a.id(), cd)) {
            Flash.send(p, Msg.t(a.name() + " ready in " + String.format("%.1f", plugin.cooldowns.remainingMs(p.getUniqueId(), a.id()) / 1000.0) + "s", Msg.GREY));
            return;
        }
        Fx.sound(p.getLocation(), "negativesmp:origin." + o.id() + ".cast", 1f, 0.8f + slot * 0.04f);
        Fx.castAnimation(p.getLocation(), o.particle(), o.particle2(), slot);
        plugin.progress.add(p, "casts", 1);
        Flash.send(p, Msg.t(a.name(), Msg.hex(o.color())));
        plugin.engine.run(new AbilityEngine.Ctx(p, o.particle(), o.particle2()), a.effects());
    }
}
