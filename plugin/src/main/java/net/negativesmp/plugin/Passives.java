package net.negativesmp.plugin;

import net.negativesmp.core.origin.*;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;

import java.util.*;

/** Passive abilities and Origin weaknesses: attributes, damage multipliers, environment effects and on-hit/kill triggers. */
final class Passives {
    private static final String PREFIX = "origin_";
    private static final Map<String, Attribute> ATTRS = new LinkedHashMap<>();
    static {
        ATTRS.put("max_health", Attribute.MAX_HEALTH);
        ATTRS.put("movement_speed", Attribute.MOVEMENT_SPEED);
        ATTRS.put("armor", Attribute.ARMOR);
        ATTRS.put("armor_toughness", Attribute.ARMOR_TOUGHNESS);
        ATTRS.put("attack_damage", Attribute.ATTACK_DAMAGE);
        ATTRS.put("knockback_resistance", Attribute.KNOCKBACK_RESISTANCE);
        ATTRS.put("jump_strength", Attribute.JUMP_STRENGTH);
        ATTRS.put("safe_fall_distance", Attribute.SAFE_FALL_DISTANCE);
        ATTRS.put("step_height", Attribute.STEP_HEIGHT);
    }

    static Attribute attribute(String name) { return ATTRS.get(name); }

    private final NegativePlugin plugin;

    Passives(NegativePlugin plugin) { this.plugin = plugin; }

    /** Passive effects in force right now: unlocked passive abilities plus all of the Origin's weaknesses. */
    List<EffectSpec> active(PlayerData d) {
        OriginDef o = plugin.reg.origin(d.profile.origin());
        if (o == null) return List.of();
        List<EffectSpec> out = new ArrayList<>();
        for (AbilityDef a : o.abilities()) if (a.passive() && d.profile.isUnlocked(o.id(), a.slot())) out.addAll(a.effects());
        for (OriginDef.Weakness w : o.weaknesses()) if (w.effect() != null) out.add(w.effect());
        return out;
    }

    void refreshAttributes(Player p) {
        PlayerData d = plugin.data(p);
        if (d == null) return;
        String ns = new NamespacedKey(plugin, "x").getNamespace();
        for (Attribute at : ATTRS.values()) {
            AttributeInstance ai = p.getAttribute(at);
            if (ai == null) continue;
            for (AttributeModifier m : new ArrayList<>(ai.getModifiers())) {
                if (m.getKey().getNamespace().equals(ns) && m.getKey().getKey().startsWith(PREFIX)) ai.removeModifier(m);
            }
        }
        int i = 0;
        for (EffectSpec e : active(d)) {
            if (!e.type().equals("P_ATTR")) continue;
            Attribute at = ATTRS.get(e.str("attribute"));
            AttributeInstance ai = at == null ? null : p.getAttribute(at);
            if (ai == null) continue;
            AttributeModifier.Operation op = "MULT".equals(e.str("op")) ? AttributeModifier.Operation.ADD_SCALAR : AttributeModifier.Operation.ADD_NUMBER;
            ai.addModifier(new AttributeModifier(new NamespacedKey(plugin, PREFIX + (i++)), e.num("amount", 0), op));
        }
        for (Crafting.Mod mod : plugin.crafting.extraModifiers(p)) {
            AttributeInstance ai = p.getAttribute(mod.attr());
            if (ai != null) ai.addModifier(new AttributeModifier(new NamespacedKey(plugin, PREFIX + (i++)), mod.amount(), mod.op()));
        }
        if (d.bonusHearts > 0) {
            AttributeInstance mh = p.getAttribute(Attribute.MAX_HEALTH);
            if (mh != null) mh.addModifier(new AttributeModifier(new NamespacedKey(plugin, PREFIX + "bonus"), d.bonusHearts * 2.0, AttributeModifier.Operation.ADD_NUMBER));
        }
        double max = AbilityEngine.maxHealth(p);
        if (p.getHealth() > max) p.setHealth(max);
    }

    /** Runs once a second for every online player. */
    void tick(Player p) {
        PlayerData d = plugin.data(p);
        if (d == null || d.profile.origin() == null) return;
        for (EffectSpec e : active(d)) {
            switch (e.type()) {
                case "P_ENV" -> {
                    if (test(p, e.str("condition"))) for (StatusSpec s : e.statuses("status")) plugin.engine.status(p, new StatusSpec(s.effect(), s.amp(), s.effect().equals("night_vision") ? 15 : 4));
                }
                case "P_REGEN" -> {
                    if (test(p, e.str("condition"))) plugin.engine.healSelf(p, e.num("hp_per_sec", 0.1));
                }
                case "P_AURA" -> {
                    double r = e.num("radius", 5);
                    boolean allies = "ALLY".equals(e.str("target"));
                    if (allies) {
                        for (Player o : p.getWorld().getPlayers()) {
                            if (o.getLocation().distanceSquared(p.getLocation()) <= r * r && (o.equals(p) || plugin.social.sameTeam(p, o))) {
                                for (StatusSpec s : e.statuses("status")) plugin.engine.status(o, new StatusSpec(s.effect(), s.amp(), 4));
                            }
                        }
                    } else {
                        for (LivingEntity le : plugin.engine.enemies(p, p.getLocation(), r)) for (StatusSpec s : e.statuses("status")) plugin.engine.status(le, new StatusSpec(s.effect(), s.amp(), 4));
                    }
                }
                default -> { }
            }
        }
    }

    double takenMultiplier(PlayerData d, DamageCause cause) {
        String name = causeName(cause);
        double m = 1;
        for (EffectSpec e : active(d)) if (e.type().equals("P_DMG_TAKEN") && name.equals(e.str("cause"))) m *= e.num("mult", 1);
        return m;
    }

    double dealtMultiplier(Player p, PlayerData d) {
        double m = 1;
        for (EffectSpec e : active(d)) if (e.type().equals("P_DMG_DEALT") && test(p, e.str("condition"))) m *= e.num("mult", 1);
        return m;
    }

    void onHit(Player attacker, PlayerData d, LivingEntity victim) {
        for (EffectSpec e : active(d)) {
            if (!e.type().equals("P_ON_HIT") || Math.random() >= e.num("chance", 0)) continue;
            for (StatusSpec s : e.statuses("target_status")) plugin.engine.status(victim, s);
            for (StatusSpec s : e.statuses("self_status")) plugin.engine.status(attacker, s);
        }
    }

    void onKill(Player killer, PlayerData d) {
        for (EffectSpec e : active(d)) {
            if (!e.type().equals("P_ON_KILL")) continue;
            if (e.num("heal", 0) > 0) plugin.engine.healSelf(killer, e.num("heal", 0));
            for (StatusSpec s : e.statuses("status")) plugin.engine.status(killer, s);
        }
    }

    void checkLowHp(Player p) {
        PlayerData d = plugin.data(p);
        if (d == null || !p.isOnline() || p.isDead()) return;
        int i = 0;
        for (EffectSpec e : active(d)) {
            if (!e.type().equals("P_LOW_HP")) continue;
            String key = "lowhp:" + (i++);
            if (p.getHealth() <= e.num("threshold", 0.3) * AbilityEngine.maxHealth(p)
                && plugin.cooldowns.tryUse(p.getUniqueId(), key, (long) (e.num("internal_cd", 120) * 1000))) {
                for (StatusSpec s : e.statuses("status")) plugin.engine.status(p, s);
                Flash.send(p, Msg.t("Your Origin's power surges!", Msg.PURPLE));
                Fx.particles(p.getLocation().add(0, 1, 0), "TOTEM_OF_UNDYING", 30, 0.6);
            }
        }
    }

    static String causeName(DamageCause c) {
        return switch (c) {
            case FIRE, FIRE_TICK, LAVA, HOT_FLOOR, CAMPFIRE -> "FIRE";
            case FALL -> "FALL";
            case BLOCK_EXPLOSION, ENTITY_EXPLOSION -> "EXPLOSION";
            case MAGIC, DRAGON_BREATH -> "MAGIC";
            case PROJECTILE -> "PROJECTILE";
            case DROWNING -> "DROWNING";
            case LIGHTNING -> "LIGHTNING";
            case FREEZE -> "FREEZE";
            case ENTITY_ATTACK, ENTITY_SWEEP_ATTACK -> "MELEE";
            case POISON -> "POISON";
            case WITHER -> "WITHER";
            default -> "OTHER";
        };
    }

    static boolean test(Player p, String cond) {
        World w = p.getWorld();
        Location l = p.getLocation();
        Block feet = l.getBlock();
        boolean overworld = w.getEnvironment() == World.Environment.NORMAL;
        long time = w.getTime();
        boolean night = overworld && time >= 13000 && time <= 23000;
        boolean skyExposed = p.getEyeLocation().getBlock().getLightFromSky() >= 15;
        double temp = w.getTemperature(l.getBlockX(), l.getBlockY(), l.getBlockZ());
        double max = AbilityEngine.maxHealth(p);
        return switch (cond) {
            case "NIGHT" -> night;
            case "DAY" -> overworld && !night;
            case "LOW_HP" -> p.getHealth() <= 0.4 * max;
            case "FULL_HP" -> p.getHealth() >= max - 0.01;
            case "SNEAKING" -> p.isSneaking();
            case "SPRINTING" -> p.isSprinting();
            case "IN_WATER" -> p.isInWater();
            case "NOT_IN_WATER" -> !p.isInWater();
            case "IN_RAIN" -> w.hasStorm() && skyExposed && temp >= 0.15;
            case "IN_SUNLIGHT" -> overworld && !night && !w.hasStorm() && skyExposed;
            case "IN_DARKNESS" -> feet.getLightLevel() <= 4;
            case "ON_FIRE" -> p.getFireTicks() > 0;
            case "IN_NETHER" -> w.getEnvironment() == World.Environment.NETHER;
            case "IN_END" -> w.getEnvironment() == World.Environment.THE_END;
            case "AIRBORNE" -> !p.isOnGround() && !p.isInWater();
            case "ON_SAND" -> l.clone().subtract(0, 0.1, 0).getBlock().getType().name().contains("SAND");
            case "IN_SNOW" -> temp < 0.15;
            case "UNDERGROUND" -> feet.getLightFromSky() == 0 && l.getY() < w.getSeaLevel();
            case "THUNDERSTORM" -> w.isThundering();
            default -> false;
        };
    }
}
