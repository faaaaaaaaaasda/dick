package net.negativesmp.plugin;

import net.kyori.adventure.text.Component;
import net.negativesmp.core.origin.EffectRegistry;
import net.negativesmp.core.origin.EffectSpec;
import net.negativesmp.core.origin.StatusSpec;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.*;

/** Implements each of the 27 active effect types once. Abilities and weapon specials are lists of these. */
final class AbilityEngine {
    record Ctx(Player p, String particle, String particle2) {}
    static final class Shield { double left; final long until; Shield(double left, long until) { this.left = left; this.until = until; } }
    record Reflect(double ratio, long until) {}
    record Mark(UUID owner, double pct, long until) {}
    record Snap(Location loc, double health, long time) {}

    static final String OWNER_TAG = "negsmp_owner_";

    final NegativePlugin plugin;
    final Map<UUID, Long> invuln = new HashMap<>(), roots = new HashMap<>(), noFall = new HashMap<>();
    final Map<UUID, Shield> shields = new HashMap<>();
    final Map<UUID, Reflect> reflects = new HashMap<>();
    final Map<UUID, Mark> marks = new HashMap<>();
    final Map<UUID, Deque<Snap>> history = new HashMap<>();
    /** True while the engine itself is dealing damage, so passive on-hit effects and reflection do not trigger from it. */
    boolean inAbility;

    AbilityEngine(NegativePlugin plugin) { this.plugin = plugin; }

    static long now() { return System.currentTimeMillis(); }

    void run(Ctx c, List<EffectSpec> effects) {
        for (EffectSpec e : effects) {
            try {
                apply(c, e);
            } catch (RuntimeException ex) {
                plugin.getLogger().warning("Effect " + e.type() + " failed for " + c.p().getName() + ": " + ex);
            }
        }
    }

    private void apply(Ctx c, EffectSpec e) {
        switch (e.type()) {
            case "DASH" -> dash(c, e);
            case "BLINK" -> blink(c, e);
            case "LEAP" -> leap(c, e);
            case "PROJECTILE" -> projectile(c, e);
            case "BEAM" -> beam(c, e);
            case "BURST" -> burst(c, e);
            case "CONE" -> cone(c, e);
            case "ZONE" -> zone(c, e);
            case "SELF_BUFF" -> { for (StatusSpec s : e.statuses("status")) status(c.p(), s); Fx.particles(c.p().getLocation().add(0, 1, 0), c.particle2(), 12, 0.4); }
            case "AREA_DEBUFF" -> { double r = e.num("radius", 6); Fx.ring(c.p().getLocation(), c.particle2(), r, 28); for (LivingEntity le : enemies(c.p(), c.p().getLocation(), r)) for (StatusSpec s : e.statuses("status")) status(le, s); }
            case "HEAL" -> heal(c, e);
            case "SHIELD" -> shield(c, e);
            case "REFLECT" -> { reflects.put(c.p().getUniqueId(), new Reflect(e.num("ratio", .3), now() + (long) (e.num("duration", 2) * 1000))); Fx.particles(c.p().getLocation().add(0, 1, 0), c.particle2(), 20, 0.6); }
            case "INVULN" -> { invuln.put(c.p().getUniqueId(), now() + (long) (e.num("duration", 1) * 1000)); Fx.particles(c.p().getLocation().add(0, 1, 0), c.particle(), 25, 0.6); }
            case "PULL" -> pushPull(c, e, true);
            case "PUSH" -> pushPull(c, e, false);
            case "SUMMON" -> summon(c, e);
            case "MARK" -> mark(c, e);
            case "CLEANSE" -> cleanse(c.p());
            case "LIFE_DRAIN" -> drain(c, e);
            case "SWAP" -> swap(c, e);
            case "DECOY" -> decoy(c, e);
            case "ROOT" -> root(c, e);
            case "REWIND" -> rewind(c, e);
            case "LIGHTNING" -> lightning(c, e);
            case "LAUNCH" -> launch(c, e);
            case "TRAIL" -> trail(c, e);
            default -> plugin.getLogger().warning("No implementation for effect type " + e.type());
        }
    }

    // ------------------------------------------------------------------ movement

    private void dash(Ctx c, EffectSpec e) {
        Player p = c.p();
        double dist = e.num("dist", 5), dmg = e.num("dmg", 0);
        long inv = (long) (e.num("invuln", 0) * 1000);
        if (inv > 0) invuln.put(p.getUniqueId(), now() + inv);
        Vector dir = p.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() < 1e-6) dir = p.getEyeLocation().getDirection().setY(0);
        final Vector step = dir.normalize().multiply(1.5);
        final int steps = (int) Math.ceil(dist / 1.5);
        final Set<UUID> hit = new HashSet<>();
        noFall.put(p.getUniqueId(), now() + 3000);
        new BukkitRunnable() {
            int i = 0;
            @Override public void run() {
                if (!p.isOnline()) { cancel(); return; }
                Location next = p.getLocation().add(step);
                if (!clear(next)) { cancel(); return; }
                p.teleport(next);
                Fx.particles(next.clone().add(0, 1, 0), c.particle(), 8, 0.3);
                for (LivingEntity le : enemies(p, next, 1.8)) if (hit.add(le.getUniqueId())) hurt(p, le, dmg);
                if (++i >= steps) cancel();
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private void blink(Ctx c, EffectSpec e) {
        Player p = c.p();
        Fx.particles(p.getLocation().add(0, 1, 0), c.particle(), 25, 0.4);
        Location dest = along(p, p.getEyeLocation().getDirection(), e.num("range", 8));
        noFall.put(p.getUniqueId(), now() + 3000);
        p.teleport(dest);
        Fx.particles(dest.clone().add(0, 1, 0), c.particle2(), 25, 0.4);
    }

    private void leap(Ctx c, EffectSpec e) {
        Player p = c.p();
        double up = e.num("up", 1), fwd = e.num("fwd", 0), radius = e.num("slam_radius", 0), dmg = e.num("slam_dmg", 0);
        Vector dir = p.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() > 1e-6) dir.normalize().multiply(fwd);
        p.setVelocity(dir.setY(up));
        noFall.put(p.getUniqueId(), now() + 8000);
        if (dmg <= 0 && radius <= 0) return;
        new BukkitRunnable() {
            int t = 0;
            @Override public void run() {
                t++;
                if (!p.isOnline() || t > 100) { cancel(); return; }
                if (t > 5 && p.isOnGround()) {
                    cancel();
                    p.setFallDistance(0);
                    Location l = p.getLocation();
                    Fx.ring(l, c.particle(), Math.max(2, radius), 24);
                    Fx.particles(l, c.particle2(), 30, radius / 2);
                    for (LivingEntity le : enemies(p, l, Math.max(2, radius))) { hurt(p, le, dmg); knock(le, l, 0.8); }
                }
            }
        }.runTaskTimer(plugin, 4L, 1L);
    }

    // ------------------------------------------------------------------ damage shapes

    private void projectile(Ctx c, EffectSpec e) {
        Player p = c.p();
        double dmg = e.num("dmg", 0), speed = e.num("speed", 1.5), range = e.num("range", 20), radius = e.num("radius", 0), ignite = e.num("ignite", 0);
        List<StatusSpec> st = e.statuses("status");
        Location pos = p.getEyeLocation();
        Vector dir = pos.getDirection().normalize();
        pos.add(dir.clone().multiply(0.8));
        new BukkitRunnable() {
            double travelled = 0;
            @Override public void run() {
                double moved = 0;
                while (moved < speed) {
                    pos.add(dir.clone().multiply(0.5));
                    moved += 0.5;
                    travelled += 0.5;
                    Fx.particles(pos, c.particle(), 2, 0.05);
                    if (!pos.getBlock().isPassable()) { detonate(p, c, pos, radius, dmg, ignite, st, null); cancel(); return; }
                    LivingEntity hit = firstEnemy(p, pos, 0.9);
                    if (hit != null) { detonate(p, c, pos, radius, dmg, ignite, st, hit); cancel(); return; }
                    if (travelled >= range) { cancel(); return; }
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private void detonate(Player p, Ctx c, Location at, double radius, double dmg, double ignite, List<StatusSpec> st, LivingEntity direct) {
        Fx.particles(at, c.particle2(), 20, Math.max(0.3, radius / 2));
        Set<LivingEntity> targets = new LinkedHashSet<>();
        if (direct != null) targets.add(direct);
        if (radius > 0) targets.addAll(enemies(p, at, radius));
        for (LivingEntity le : targets) affect(p, le, dmg, ignite, st, at, 0.4);
    }

    private void beam(Ctx c, EffectSpec e) {
        Player p = c.p();
        double dmg = e.num("dmg", 4), range = e.num("range", 15), ignite = e.num("ignite", 0);
        boolean pierce = e.params().get("pierce") instanceof Boolean b && b;
        List<StatusSpec> st = e.statuses("status");
        Location pos = p.getEyeLocation();
        Vector dir = pos.getDirection().normalize();
        Set<UUID> hit = new HashSet<>();
        for (double d = 0.5; d <= range; d += 0.5) {
            pos.add(dir.clone().multiply(0.5));
            if (!pos.getBlock().isPassable()) break;
            Fx.particles(pos, c.particle(), 1, 0.03);
            for (LivingEntity le : enemies(p, pos, 0.8)) {
                if (!hit.add(le.getUniqueId())) continue;
                affect(p, le, dmg, ignite, st, p.getLocation(), 0.3);
                if (!pierce) return;
            }
        }
    }

    private void burst(Ctx c, EffectSpec e) {
        Player p = c.p();
        double r = e.num("radius", 5), dmg = e.num("dmg", 0), kb = e.num("kb", 0), ignite = e.num("ignite", 0);
        List<StatusSpec> st = e.statuses("status");
        Location l = p.getLocation();
        Fx.ring(l, c.particle(), r, 36);
        Fx.ring(l, c.particle2(), r * 0.6, 24);
        Fx.particles(l.clone().add(0, 1, 0), c.particle2(), 30, r / 3);
        for (LivingEntity le : enemies(p, l, r)) affect(p, le, dmg, ignite, st, l, kb);
    }

    private void cone(Ctx c, EffectSpec e) {
        Player p = c.p();
        double range = e.num("range", 6), angle = e.num("angle", 60), dmg = e.num("dmg", 0), kb = e.num("kb", 0), ignite = e.num("ignite", 0);
        List<StatusSpec> st = e.statuses("status");
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection().normalize();
        for (double d = 1; d <= range; d += 1) {
            for (int k = -2; k <= 2; k++) {
                Vector side = dir.clone().rotateAroundY(Math.toRadians(k * angle / 5.0));
                Fx.particles(eye.clone().add(side.multiply(d)), c.particle(), 1, 0.05);
            }
        }
        for (LivingEntity le : enemies(p, eye, range)) {
            Vector v = le.getLocation().add(0, le.getHeight() / 2, 0).toVector().subtract(eye.toVector());
            if (v.lengthSquared() < 1e-6 || Math.toDegrees(dir.angle(v)) <= angle / 2.0) affect(p, le, dmg, ignite, st, p.getLocation(), kb);
        }
    }

    private void zone(Ctx c, EffectSpec e) {
        Player p = c.p();
        double r = e.num("radius", 5), tick = e.num("tick_dmg", 0), ignite = e.num("ignite", 0);
        int total = (int) (e.num("duration", 5) * 20);
        List<StatusSpec> st = e.statuses("status");
        Location center = "TARGET".equals(e.str("at")) ? target(p, 25) : p.getLocation().clone();
        new BukkitRunnable() {
            int t = 0;
            @Override public void run() {
                if (t >= total) { cancel(); return; }
                Fx.ring(center, c.particle(), r, 24);
                Fx.particles(center.clone().add(0, 0.5, 0), c.particle2(), 6, r / 2);
                for (LivingEntity le : enemies(p, center, r)) {
                    if (t % 20 == 0 && tick > 0) hurt(p, le, tick);
                    if (t % 20 == 0 && ignite > 0) le.setFireTicks((int) (ignite * 20));
                    for (StatusSpec s : st) status(le, s);
                }
                t += 10;
            }
        }.runTaskTimer(plugin, 0L, 10L);
    }

    private void trail(Ctx c, EffectSpec e) {
        Player p = c.p();
        double tick = e.num("tick_dmg", 0), ignite = e.num("ignite", 0);
        int total = (int) (e.num("duration", 4) * 20);
        List<StatusSpec> st = e.statuses("status");
        Deque<Location> spots = new ArrayDeque<>();
        Deque<Integer> born = new ArrayDeque<>();
        new BukkitRunnable() {
            int t = 0;
            @Override public void run() {
                if (!p.isOnline() || t >= total + 40) { cancel(); return; }
                if (t < total) { spots.addLast(p.getLocation().clone()); born.addLast(t); }
                while (!born.isEmpty() && t - born.peekFirst() > 40) { born.removeFirst(); spots.removeFirst(); }
                for (Location s : spots) {
                    Fx.particles(s.clone().add(0, 0.2, 0), c.particle2(), 1, 0.2);
                    for (LivingEntity le : enemies(p, s, 1.5)) {
                        if (tick > 0) hurt(p, le, tick / 4.0);
                        if (ignite > 0) le.setFireTicks((int) (ignite * 20));
                        for (StatusSpec ss : st) status(le, ss);
                    }
                }
                t += 5;
            }
        }.runTaskTimer(plugin, 0L, 5L);
    }

    private void lightning(Ctx c, EffectSpec e) {
        Player p = c.p();
        double range = e.num("range", 20), dmg = e.num("dmg", 4);
        int chain = (int) e.num("chain", 0);
        LivingEntity cur = targetEntity(p, range);
        Location at = cur != null ? cur.getLocation() : target(p, range);
        if (cur == null) cur = nearest(p, at, 3);
        p.getWorld().strikeLightningEffect(at);
        Set<UUID> hit = new HashSet<>();
        if (cur == null) return;
        hit.add(cur.getUniqueId());
        hurt(p, cur, dmg);
        for (int i = 0; i < chain; i++) {
            LivingEntity next = null;
            double best = 36;
            for (LivingEntity le : enemies(p, cur.getLocation(), 6)) {
                double d = le.getLocation().distanceSquared(cur.getLocation());
                if (!hit.contains(le.getUniqueId()) && d < best) { best = d; next = le; }
            }
            if (next == null) break;
            hit.add(next.getUniqueId());
            p.getWorld().strikeLightningEffect(next.getLocation());
            hurt(p, next, dmg * 0.6);
            cur = next;
        }
    }

    private void drain(Ctx c, EffectSpec e) {
        Player p = c.p();
        double r = e.num("radius", 5), dmg = e.num("dmg", 3), ratio = e.num("heal_ratio", .5);
        boolean any = false;
        for (LivingEntity le : enemies(p, p.getLocation(), r)) {
            hurt(p, le, dmg);
            Fx.particles(le.getLocation().add(0, 1, 0), c.particle(), 8, 0.3);
            any = true;
        }
        Fx.ring(p.getLocation(), c.particle2(), r, 28);
        if (any) healSelf(p, dmg * ratio);
    }

    // ------------------------------------------------------------------ defence and support

    private void heal(Ctx c, EffectSpec e) {
        Player p = c.p();
        double amount = e.num("amount", 2), radius = e.num("radius", 0);
        healSelf(p, amount);
        Fx.particles(p.getLocation().add(0, 1, 0), "HAPPY_VILLAGER", 12, 0.5);
        if (radius > 0) {
            for (Player o : p.getWorld().getPlayers()) {
                if (!o.equals(p) && o.getLocation().distanceSquared(p.getLocation()) <= radius * radius && plugin.social.sameTeam(p, o)) {
                    healSelf(o, amount);
                    Fx.particles(o.getLocation().add(0, 1, 0), "HAPPY_VILLAGER", 12, 0.5);
                }
            }
        }
    }

    void healSelf(Player p, double amount) {
        p.setHealth(Math.min(maxHealth(p), p.getHealth() + amount));
    }

    static double maxHealth(Player p) {
        AttributeInstance ai = p.getAttribute(Attribute.MAX_HEALTH);
        return ai == null ? 20 : ai.getValue();
    }

    private void shield(Ctx c, EffectSpec e) {
        Player p = c.p();
        long until = now() + (long) (e.num("duration", 8) * 1000);
        shields.put(p.getUniqueId(), new Shield(e.num("absorb", 6), until));
        new BukkitRunnable() {
            @Override public void run() {
                Shield s = shields.get(p.getUniqueId());
                if (!p.isOnline() || s == null || s.left <= 0 || now() > s.until) { shields.remove(p.getUniqueId()); cancel(); return; }
                Fx.particles(p.getLocation().add(0, 1, 0), c.particle2(), 4, 0.6);
            }
        }.runTaskTimer(plugin, 0L, 10L);
    }

    private void cleanse(Player p) {
        for (PotionEffect pe : new ArrayList<>(p.getActivePotionEffects())) {
            if (EffectRegistry.DEBUFFS.contains(pe.getType().getKey().getKey())) p.removePotionEffect(pe.getType());
        }
        p.setFireTicks(0);
        Fx.particles(p.getLocation().add(0, 1, 0), "END_ROD", 15, 0.5);
    }

    private void pushPull(Ctx c, EffectSpec e, boolean pull) {
        Player p = c.p();
        double r = e.num("radius", 6), strength = e.num("strength", 1);
        Fx.ring(p.getLocation(), c.particle2(), r, 28);
        for (LivingEntity le : enemies(p, p.getLocation(), r)) {
            Vector v = p.getLocation().toVector().subtract(le.getLocation().toVector());
            if (v.lengthSquared() < 1e-6) v = new Vector(0, 0.1, 0);
            v.normalize().multiply(strength * 0.6).setY(0.25);
            le.setVelocity(pull ? v : v.multiply(-1).setY(0.35));
        }
    }

    private void summon(Ctx c, EffectSpec e) {
        Player p = c.p();
        EntityType type = EntityType.valueOf(e.str("mob"));
        int count = (int) e.num("count", 1);
        long ticks = (long) (e.num("duration", 10) * 20);
        for (int i = 0; i < count; i++) {
            Location l = p.getLocation().add(Math.cos(i * 2.1) * 1.5, 0, Math.sin(i * 2.1) * 1.5);
            Entity en = p.getWorld().spawnEntity(l, type);
            en.addScoreboardTag(OWNER_TAG + p.getUniqueId());
            Fx.particles(l.clone().add(0, 1, 0), c.particle(), 15, 0.4);
            if (en instanceof LivingEntity le) le.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, (int) ticks + 40, 0, true, false, false));
            if (en instanceof Wolf w) w.setAngry(true);
            if (en instanceof Mob m) m.setTarget(nearest(p, l, 16));
            new BukkitRunnable() {
                @Override public void run() {
                    if (!en.isValid() || !p.isOnline()) { cancel(); return; }
                    if (en instanceof Mob m) {
                        LivingEntity cur = m.getTarget();
                        if (cur == null || cur.isDead() || !isEnemy(p, cur)) m.setTarget(nearest(p, en.getLocation(), 16));
                    }
                }
            }.runTaskTimer(plugin, 10L, 20L);
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                if (en.isValid()) { Fx.particles(en.getLocation().add(0, 1, 0), c.particle(), 15, 0.4); en.remove(); }
            }, ticks);
        }
    }

    private void decoy(Ctx c, EffectSpec e) {
        Player p = c.p();
        long ticks = (long) (e.num("duration", 4) * 20);
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        if (head.getItemMeta() instanceof SkullMeta sm) { sm.setOwningPlayer(p); head.setItemMeta(sm); }
        ItemStack chest = p.getInventory().getChestplate() == null ? null : p.getInventory().getChestplate().clone();
        ItemStack legs = p.getInventory().getLeggings() == null ? null : p.getInventory().getLeggings().clone();
        ArmorStand stand = p.getWorld().spawn(p.getLocation(), ArmorStand.class, a -> {
            a.setInvulnerable(true);
            a.setArms(true);
            a.setBasePlate(false);
            a.customName(Component.text(p.getName()));
            a.setCustomNameVisible(true);
            if (a.getEquipment() != null) { a.getEquipment().setHelmet(head); a.getEquipment().setChestplate(chest); a.getEquipment().setLeggings(legs); }
        });
        Fx.particles(p.getLocation().add(0, 1, 0), c.particle(), 25, 0.5);
        p.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, Math.min((int) ticks, 60), 0, true, false, false));
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (stand.isValid()) { Fx.particles(stand.getLocation().add(0, 1, 0), c.particle(), 20, 0.4); stand.remove(); }
        }, ticks);
    }

    // ------------------------------------------------------------------ targeted utility

    private void mark(Ctx c, EffectSpec e) {
        Player p = c.p();
        LivingEntity t = targetEntity(p, e.num("range", 20));
        if (t == null) { Flash.send(p, Msg.t("No target in sight", Msg.GREY)); return; }
        long dur = (long) (e.num("duration", 8) * 1000);
        marks.put(t.getUniqueId(), new Mark(p.getUniqueId(), e.num("bonus_pct", 20), now() + dur));
        t.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, (int) (dur / 50), 0, true, false, false));
        Fx.particles(t.getLocation().add(0, 1, 0), c.particle(), 20, 0.5);
    }

    private void root(Ctx c, EffectSpec e) {
        Player p = c.p();
        LivingEntity t = targetEntity(p, e.num("range", 12));
        if (t == null) { Flash.send(p, Msg.t("No target in sight", Msg.GREY)); return; }
        long dur = (long) (e.num("duration", 2) * 1000);
        roots.put(t.getUniqueId(), now() + dur);
        t.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, (int) (dur / 50), 6, true, true, true));
        Fx.particles(t.getLocation().add(0, 1, 0), c.particle(), 25, 0.5);
    }

    private void swap(Ctx c, EffectSpec e) {
        Player p = c.p();
        LivingEntity t = targetEntity(p, e.num("range", 12));
        if (t == null) { Flash.send(p, Msg.t("No target in sight", Msg.GREY)); return; }
        Location a = p.getLocation(), b = t.getLocation();
        Fx.particles(a.clone().add(0, 1, 0), c.particle(), 20, 0.4);
        Fx.particles(b.clone().add(0, 1, 0), c.particle(), 20, 0.4);
        p.teleport(b);
        t.teleport(a);
    }

    private void launch(Ctx c, EffectSpec e) {
        Player p = c.p();
        LivingEntity t = targetEntity(p, e.num("range", 8));
        if (t == null) { Flash.send(p, Msg.t("No target in sight", Msg.GREY)); return; }
        t.setVelocity(new Vector(0, e.num("up", 1), 0));
        Fx.particles(t.getLocation(), c.particle(), 20, 0.5);
    }

    private void rewind(Ctx c, EffectSpec e) {
        Player p = c.p();
        Deque<Snap> h = history.get(p.getUniqueId());
        if (h == null || h.isEmpty()) return;
        long cutoff = now() - (long) (e.num("seconds", 4) * 1000);
        Snap pick = null;
        for (Snap s : h) if (s.time() <= cutoff) pick = s;
        if (pick == null) pick = h.peekFirst();
        Fx.particles(p.getLocation().add(0, 1, 0), c.particle(), 25, 0.5);
        if (pick.loc().getWorld() == p.getWorld()) p.teleport(pick.loc());
        if (pick.health() > p.getHealth()) p.setHealth(Math.min(maxHealth(p), pick.health()));
        noFall.put(p.getUniqueId(), now() + 3000);
        Fx.particles(p.getLocation().add(0, 1, 0), c.particle2(), 25, 0.5);
    }

    void recordHistory(Player p) {
        Deque<Snap> h = history.computeIfAbsent(p.getUniqueId(), k -> new ArrayDeque<>());
        h.addLast(new Snap(p.getLocation().clone(), p.getHealth(), now()));
        while (h.size() > 12) h.removeFirst();
    }

    // ------------------------------------------------------------------ damage hooks (called by CombatListener)

    /** Returns the damage the victim should actually take after invulnerability, fall immunity, shields and reflection. */
    double incoming(Player victim, org.bukkit.event.entity.EntityDamageEvent.DamageCause cause, double damage, Entity attacker) {
        UUID id = victim.getUniqueId();
        long t = now();
        Long inv = invuln.get(id);
        if (inv != null && t < inv) return 0;
        if (cause == org.bukkit.event.entity.EntityDamageEvent.DamageCause.FALL) {
            Long nf = noFall.get(id);
            if (nf != null && t < nf) return 0;
        }
        Shield s = shields.get(id);
        if (s != null && t <= s.until && s.left > 0) {
            double absorbed = Math.min(s.left, damage);
            s.left -= absorbed;
            damage -= absorbed;
            Fx.particles(victim.getLocation().add(0, 1, 0), "CRIT", 6, 0.4);
        }
        Reflect r = reflects.get(id);
        if (r != null && t <= r.until && !inAbility && attacker instanceof LivingEntity le && !le.equals(victim)) {
            hurt(victim, le, damage * r.ratio);
        }
        return damage;
    }

    /** Extra damage multiplier from the attacker's Mark on this victim. */
    double markMultiplier(Player attacker, Entity victim) {
        Mark m = marks.get(victim.getUniqueId());
        if (m == null) return 1;
        if (now() > m.until()) { marks.remove(victim.getUniqueId()); return 1; }
        return m.owner().equals(attacker.getUniqueId()) ? 1 + m.pct() / 100.0 : 1;
    }

    boolean isRooted(UUID id) {
        Long r = roots.get(id);
        if (r == null) return false;
        if (now() > r) { roots.remove(id); return false; }
        return true;
    }

    void forget(UUID id) {
        invuln.remove(id); roots.remove(id); noFall.remove(id); shields.remove(id); reflects.remove(id); marks.remove(id); history.remove(id);
    }

    // ------------------------------------------------------------------ shared helpers

    void hurt(Player by, LivingEntity t, double amount) {
        if (amount <= 0) return;
        boolean prev = inAbility;
        inAbility = true;
        try {
            t.setNoDamageTicks(0);
            t.damage(amount, by);
        } finally {
            inAbility = prev;
        }
    }

    private void affect(Player p, LivingEntity t, double dmg, double ignite, List<StatusSpec> st, Location from, double kb) {
        hurt(p, t, dmg);
        if (ignite > 0) t.setFireTicks((int) (ignite * 20));
        for (StatusSpec s : st) status(t, s);
        if (kb > 0) knock(t, from, kb);
    }

    private void knock(LivingEntity t, Location from, double strength) {
        Vector v = t.getLocation().toVector().subtract(from.toVector());
        v.setY(0);
        if (v.lengthSquared() < 1e-6) v = new Vector(0, 0, 0);
        else v.normalize();
        t.setVelocity(t.getVelocity().add(v.multiply(strength * 0.6).setY(0.3)));
    }

    void status(LivingEntity t, StatusSpec s) {
        PotionEffectType type = PotionEffectType.getByKey(NamespacedKey.minecraft(s.effect()));
        if (type == null) { plugin.getLogger().warning("Unknown status effect '" + s.effect() + "' in Origin data"); return; }
        int ticks = s.dur() > 0 ? (int) Math.round(s.dur() * 20) : 60;
        t.addPotionEffect(new PotionEffect(type, ticks, s.amp(), true, true, true));
    }

    boolean isEnemy(Player caster, Entity e) {
        if (!(e instanceof LivingEntity le) || e.equals(caster) || e instanceof ArmorStand || le.isDead()) return false;
        if (e instanceof Player o) {
            if (o.getGameMode() == GameMode.SPECTATOR || o.getGameMode() == GameMode.CREATIVE) return false;
            return !plugin.social.sameTeam(caster, o);
        }
        String owner = ownerOf(e);
        if (owner != null) {
            UUID ou = UUID.fromString(owner);
            return !ou.equals(caster.getUniqueId()) && !plugin.social.sameTeamUuid(caster.getUniqueId(), ou);
        }
        return e instanceof Enemy;
    }

    String ownerOf(Entity e) {
        for (String tag : e.getScoreboardTags()) if (tag.startsWith(OWNER_TAG)) return tag.substring(OWNER_TAG.length());
        return null;
    }

    List<LivingEntity> enemies(Player caster, Location center, double r) {
        List<LivingEntity> out = new ArrayList<>();
        if (center.getWorld() == null) return out;
        for (LivingEntity le : center.getWorld().getNearbyLivingEntities(center, r)) if (isEnemy(caster, le)) out.add(le);
        return out;
    }

    private LivingEntity firstEnemy(Player caster, Location at, double r) {
        List<LivingEntity> l = enemies(caster, at, r);
        return l.isEmpty() ? null : l.get(0);
    }

    LivingEntity nearest(Player caster, Location at, double r) {
        LivingEntity best = null;
        double bd = Double.MAX_VALUE;
        for (LivingEntity le : enemies(caster, at, r)) {
            double d = le.getLocation().distanceSquared(at);
            if (d < bd) { bd = d; best = le; }
        }
        return best;
    }

    private LivingEntity targetEntity(Player p, double range) {
        RayTraceResult r = p.getWorld().rayTrace(p.getEyeLocation(), p.getEyeLocation().getDirection(), range, FluidCollisionMode.NEVER, true, 0.6, en -> isEnemy(p, en));
        return r != null && r.getHitEntity() instanceof LivingEntity le ? le : null;
    }

    private Location target(Player p, double range) {
        RayTraceResult r = p.getWorld().rayTrace(p.getEyeLocation(), p.getEyeLocation().getDirection(), range, FluidCollisionMode.NEVER, true, 0.5, en -> isEnemy(p, en));
        if (r != null) return r.getHitPosition().toLocation(p.getWorld());
        return p.getEyeLocation().add(p.getEyeLocation().getDirection().multiply(range));
    }

    private Location along(Player p, Vector dir, double range) {
        Location last = p.getLocation();
        Vector d = dir.clone().normalize();
        for (double s = 0.5; s <= range; s += 0.5) {
            Location n = p.getLocation().add(d.clone().multiply(s));
            if (!clear(n)) break;
            last = n;
        }
        return last;
    }

    private static boolean clear(Location l) {
        return l.getBlock().isPassable() && l.clone().add(0, 1, 0).getBlock().isPassable();
    }
}
