package net.negativesmp.plugin;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import net.negativesmp.core.origin.BossDef;
import net.negativesmp.core.origin.EffectSpec;
import net.negativesmp.core.origin.OriginDef;
import net.negativesmp.core.origin.StatusSpec;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.*;

/** World bosses: spawning, three phases, telegraphed attacks, health bar, damage tracking and loot. One boss at a time. */
final class Bosses implements Listener {
    static final String BOSS_TAG = "negsmp_boss";
    static final String ADD_TAG = "negsmp_bossadd";

    static final class Active {
        final BossDef def;
        final LivingEntity entity;
        final BossBar bar;
        final double maxHp;
        final long spawnedAt = System.currentTimeMillis();
        final Map<UUID, Double> damage = new HashMap<>();
        final Map<String, Long> cooldowns = new HashMap<>();
        final Set<UUID> viewers = new HashSet<>();
        final List<Entity> adds = new ArrayList<>();
        int phase = 1;
        long busyUntil;
        Active(BossDef def, LivingEntity entity, BossBar bar, double maxHp) { this.def = def; this.entity = entity; this.bar = bar; this.maxHp = maxHp; }
    }

    private final NegativePlugin plugin;
    private final Random rnd = new Random();
    private Active active;
    private long lastAuto = System.currentTimeMillis();
    private String lastBossId = "";

    Bosses(NegativePlugin plugin) { this.plugin = plugin; }

    private static long now() { return System.currentTimeMillis(); }

    Active active() { return active; }

    // ------------------------------------------------------------------ scheduling and spawning

    void start() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 20L, 10L);
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::autoSpawn, 1200L, 1200L);
    }

    void shutdown() {
        if (active != null) {
            for (Player p : plugin.getServer().getOnlinePlayers()) p.hideBossBar(active.bar);
            for (Entity e : active.adds) if (e.isValid()) e.remove();
            if (active.entity.isValid()) active.entity.remove();
            active = null;
        }
    }

    private void autoSpawn() {
        if (active != null || !plugin.getConfig().getBoolean("bosses.enabled", true)) return;
        int minutes = plugin.getConfig().getInt("bosses.auto-spawn-minutes", 90);
        if (minutes <= 0 || now() - lastAuto < minutes * 60_000L) return;
        if (plugin.getServer().getOnlinePlayers().size() < plugin.getConfig().getInt("bosses.min-players-online", 3)) return;
        List<BossDef> pool = new ArrayList<>(plugin.reg.bosses.values());
        if (pool.size() > 1) pool.removeIf(b -> b.id().equals(lastBossId));
        BossDef def = pool.get(rnd.nextInt(pool.size()));
        Location at = randomSpot();
        if (at == null) return;
        lastAuto = now();
        spawn(def, at);
    }

    Location randomSpot() {
        World w = plugin.getServer().getWorld(plugin.getConfig().getString("bosses.world", "world"));
        if (w == null) return null;
        Location sp = w.getSpawnLocation();
        int radius = plugin.getConfig().getInt("bosses.spawn-radius", 600);
        for (int i = 0; i < 12; i++) {
            double a = rnd.nextDouble() * Math.PI * 2, dist = 100 + rnd.nextDouble() * Math.max(10, radius - 100);
            int x = (int) (sp.getX() + Math.cos(a) * dist), z = (int) (sp.getZ() + Math.sin(a) * dist);
            int y = w.getHighestBlockYAt(x, z);
            Material m = w.getBlockAt(x, y, z).getType();
            if (m == Material.WATER || m == Material.LAVA || m.name().contains("LEAVES")) continue;
            return new Location(w, x + 0.5, y + 1, z + 0.5);
        }
        return null;
    }

    /** Returns null on success or a message describing why it could not spawn. */
    String spawn(BossDef def, Location at) {
        if (active != null) return "A boss is already active: " + active.def.name() + ". Use /negative boss despawn first.";
        if (at.getWorld() == null) return "No world to spawn in.";
        Entity en = at.getWorld().spawnEntity(at, EntityType.valueOf(def.entity()));
        if (!(en instanceof LivingEntity le)) { en.remove(); return "That mob type cannot be a boss on this server."; }
        double perPlayer = plugin.getConfig().getDouble("bosses.health-per-extra-player", 0.1);
        double scale = Math.min(2.0, 1 + perPlayer * Math.max(0, plugin.getServer().getOnlinePlayers().size() - 1));
        double hp = Math.min(2000, def.health() * scale);   // stays under the server's default max-health attribute limit
        setBase(le, Attribute.MAX_HEALTH, hp);
        le.setHealth(hp);
        setBase(le, Attribute.ATTACK_DAMAGE, def.attack());
        setBase(le, Attribute.ARMOR, def.armor());
        setBase(le, Attribute.KNOCKBACK_RESISTANCE, 0.7);
        le.customName(Msg.bold(def.name(), Msg.hex(plugin.reg.origin(def.theme()).color())));
        le.setCustomNameVisible(true);
        le.setRemoveWhenFarAway(false);
        le.setPersistent(true);
        le.setGlowing(true);
        le.addScoreboardTag(BOSS_TAG);
        le.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 20 * 3600, 0, true, false, false));
        BossBar bar = BossBar.bossBar(Msg.bold(def.name(), Msg.WHITE), 1f, BossBar.Color.valueOf(def.color()), BossBar.Overlay.NOTCHED_10);
        active = new Active(def, le, bar, hp);
        lastBossId = def.id();
        OriginDef theme = plugin.reg.origin(def.theme());
        Fx.particles(at.clone().add(0, 1, 0), theme.particle(), 80, 1.5);
        for (Player p : plugin.getServer().getOnlinePlayers()) Fx.sound(p.getLocation(), "negativesmp:boss.spawn", 1f, 1f);
        plugin.getServer().broadcast(Msg.ok(def.name() + " has risen near " + round50(at.getX()) + ", " + round50(at.getZ()) + " in " + at.getWorld().getName() + "!"));
        return null;
    }

    private static long round50(double v) { return Math.round(v / 50.0) * 50; }

    void despawn(String why) {
        Active a = active;
        if (a == null) return;
        cleanup(a);
        if (a.entity.isValid()) a.entity.remove();
        plugin.getServer().broadcast(Msg.info(a.def.name() + " " + why));
    }

    private void setBase(LivingEntity e, Attribute at, double v) {
        AttributeInstance ai = e.getAttribute(at);
        if (ai != null) ai.setBaseValue(v);
    }

    private void cleanup(Active a) {
        for (Player p : plugin.getServer().getOnlinePlayers()) p.hideBossBar(a.bar);
        for (Entity e : a.adds) if (e.isValid()) e.remove();
        if (active == a) active = null;
    }

    // ------------------------------------------------------------------ main loop

    private void tick() {
        Active a = active;
        if (a == null) return;
        try {
            if (!a.entity.isValid()) { cleanup(a); plugin.getServer().broadcast(Msg.info(a.def.name() + " vanished.")); return; }
            long limit = plugin.getConfig().getInt("bosses.despawn-minutes", 25) * 60_000L;
            if (limit > 0 && now() - a.spawnedAt > limit) { despawn("grew bored and withdrew into the dark."); return; }
            double frac = Math.max(0, Math.min(1, a.entity.getHealth() / a.maxHp));
            a.bar.progress((float) frac);
            updateViewers(a);
            retarget(a);
            int ph = frac <= a.def.phases().get(1) ? 3 : frac <= a.def.phases().get(0) ? 2 : 1;
            if (ph > a.phase) enterPhase(a, ph);
            if (now() >= a.busyUntil) chooseAbility(a);
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("Boss tick failed: " + ex);
        }
    }

    private void updateViewers(Active a) {
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            boolean near = p.getWorld().equals(a.entity.getWorld()) && p.getLocation().distanceSquared(a.entity.getLocation()) <= 80 * 80;
            if (near && a.viewers.add(p.getUniqueId())) p.showBossBar(a.bar);
            else if (!near && a.viewers.remove(p.getUniqueId())) p.hideBossBar(a.bar);
        }
    }

    private List<Player> playersIn(Location c, double r) {
        List<Player> out = new ArrayList<>();
        if (c.getWorld() == null) return out;
        for (Player p : c.getWorld().getPlayers()) {
            GameMode g = p.getGameMode();
            if (p.isDead() || g == GameMode.SPECTATOR || g == GameMode.CREATIVE) continue;
            if (p.getLocation().distanceSquared(c) <= r * r) out.add(p);
        }
        return out;
    }

    private Player nearestPlayer(Location c, double r) {
        Player best = null;
        double bd = Double.MAX_VALUE;
        for (Player p : playersIn(c, r)) {
            double d = p.getLocation().distanceSquared(c);
            if (d < bd) { bd = d; best = p; }
        }
        return best;
    }

    private void retarget(Active a) {
        if (!(a.entity instanceof Mob m)) return;
        LivingEntity cur = m.getTarget();
        boolean ok = cur instanceof Player tp && !tp.isDead() && tp.getGameMode() != GameMode.CREATIVE && tp.getGameMode() != GameMode.SPECTATOR
            && tp.getWorld().equals(a.entity.getWorld()) && tp.getLocation().distanceSquared(a.entity.getLocation()) <= 50 * 50;
        if (!ok) m.setTarget(nearestPlayer(a.entity.getLocation(), 40));
    }

    private void enterPhase(Active a, int ph) {
        a.phase = ph;
        List<List<StatusSpec>> buffs = a.def.phaseBuffs();
        if (ph - 2 < buffs.size()) for (StatusSpec s : buffs.get(ph - 2)) plugin.engine.status(a.entity, s);
        OriginDef theme = plugin.reg.origin(a.def.theme());
        Fx.particles(a.entity.getLocation().add(0, 1.5, 0), theme.particle2(), 80, 1.2);
        for (Player p : playersIn(a.entity.getLocation(), 80)) {
            p.showTitle(Title.title(Msg.bold("PHASE " + ph, Msg.RED), Msg.t(a.def.name() + " grows stronger", Msg.GREY)));
            Fx.sound(p.getLocation(), "negativesmp:boss.phase", 1f, 1f);
        }
    }

    private void chooseAbility(Active a) {
        Player target = nearestPlayer(a.entity.getLocation(), 30);
        if (target == null) return;
        List<BossDef.Ability> ready = new ArrayList<>();
        for (BossDef.Ability ab : a.def.abilities()) {
            Long until = a.cooldowns.get(ab.name());
            if (ab.fromPhase() <= a.phase && (until == null || now() >= until)) ready.add(ab);
        }
        if (ready.isEmpty()) return;
        BossDef.Ability ab = ready.get(rnd.nextInt(ready.size()));
        a.cooldowns.put(ab.name(), now() + (long) (ab.cooldown() * 1000));
        a.busyUntil = now() + (long) ((ab.telegraph() + 2.0) * 1000);
        execute(a, ab, target);
    }

    // ------------------------------------------------------------------ attacks

    private boolean alive(Active a) { return active == a && a.entity.isValid(); }

    private void execute(Active a, BossDef.Ability ab, Player target) {
        EffectSpec e = ab.effect();
        int ticks = (int) Math.round(ab.telegraph() * 20);
        OriginDef theme = plugin.reg.origin(a.def.theme());
        String p1 = theme.particle(), p2 = theme.particle2();
        for (Player v : playersIn(a.entity.getLocation(), 60)) Flash.send(v, Msg.t(a.def.name() + ": " + ab.name(), Msg.RED));
        Fx.sound(a.entity.getLocation(), "negativesmp:origin." + theme.id() + ".cast", 1.5f, 0.7f);
        switch (e.type()) {
            case "SLAM" -> {
                Location c = a.entity.getLocation().clone();
                double r = e.num("radius", 5);
                telegraph(a, c, r, ticks, p1, () -> {
                    burst(c, r, p1, p2);
                    for (Player p : playersIn(c, r)) { hit(a, p, e.num("dmg", 6)); knock(p, c, e.num("kb", 1)); }
                });
            }
            case "CHARGE" -> charge(a, e, target, ticks, p1);
            case "VOLLEY" -> {
                telegraphOn(a, a.entity.getLocation(), 2, ticks, p1);
                runLater(ticks, () -> {
                    int n = (int) e.num("count", 4);
                    for (int i = 0; i < n; i++) {
                        runLater(i * 4, () -> {
                            if (!alive(a)) return;
                            Player t = nearestPlayer(a.entity.getLocation(), 35);
                            if (t == null) return;
                            Location from = a.entity.getEyeLocation();
                            Vector dir = t.getLocation().add(0, 1, 0).toVector().subtract(from.toVector()).normalize();
                            dir.add(new Vector((rnd.nextDouble() - 0.5) * 0.12, (rnd.nextDouble() - 0.5) * 0.08, (rnd.nextDouble() - 0.5) * 0.12)).normalize();
                            shoot(a, from, dir, e.num("speed", 1.5), e.num("dmg", 4), p1);
                        });
                    }
                });
            }
            case "SUMMON" -> {
                telegraphOn(a, a.entity.getLocation(), 3, ticks, p2);
                runLater(ticks, () -> { if (alive(a)) summon(a, e, p1); });
            }
            case "LIGHTNING" -> {
                int n = (int) e.num("strikes", 3);
                double r = e.num("radius", 2.5);
                List<Player> pool = playersIn(a.entity.getLocation(), 40);
                if (pool.isEmpty()) return;
                for (int i = 0; i < n; i++) {
                    Location c = pool.get(rnd.nextInt(pool.size())).getLocation().clone();
                    int delay = i * 5;
                    runLater(delay, () -> telegraph(a, c, r, ticks, p1, () -> {
                        c.getWorld().strikeLightningEffect(c);
                        Fx.particles(c.clone().add(0, 1, 0), p2, 20, r / 2);
                        for (Player p : playersIn(c, r)) hit(a, p, e.num("dmg", 5));
                    }));
                }
            }
            case "PULL" -> {
                double r = e.num("radius", 10);
                telegraph(a, a.entity.getLocation().clone(), r, ticks, p2, () -> {
                    Location c = a.entity.getLocation();
                    for (Player p : playersIn(c, r)) {
                        Vector v = c.toVector().subtract(p.getLocation().toVector());
                        if (v.lengthSquared() < 1e-6) continue;
                        p.setVelocity(v.normalize().multiply(e.num("strength", 1.5) * 0.7).setY(0.3));
                    }
                });
            }
            case "ZONE" -> {
                Location c = target.getLocation().clone();
                double r = e.num("radius", 4);
                telegraph(a, c, r, ticks, p1, () -> zone(a, e, c, p1, p2));
            }
            case "BLINK_SLAM" -> {
                Location c = target.getLocation().clone();
                double r = e.num("radius", 5);
                telegraph(a, c, r, ticks, p1, () -> {
                    if (!alive(a)) return;
                    a.entity.teleport(c);
                    burst(c, r, p1, p2);
                    for (Player p : playersIn(c, r)) { hit(a, p, e.num("dmg", 9)); knock(p, c, 1.5); }
                });
            }
            case "DRAIN" -> {
                double r = e.num("radius", 7);
                telegraph(a, a.entity.getLocation().clone(), r, ticks, p1, () -> {
                    if (!alive(a)) return;
                    int healed = 0;
                    for (Player p : playersIn(a.entity.getLocation(), r)) {
                        hit(a, p, e.num("dmg", 3));
                        Fx.particles(p.getLocation().add(0, 1, 0), p1, 12, 0.3);
                        if (healed++ < 3) a.entity.setHealth(Math.min(a.maxHp, a.entity.getHealth() + a.maxHp * e.num("heal_pct", 0.02)));
                    }
                });
            }
            case "NOVA" -> {
                double r = e.num("radius", 8);
                telegraph(a, a.entity.getLocation().clone(), r, ticks, p1, () -> {
                    if (!alive(a)) return;
                    Location c = a.entity.getLocation();
                    burst(c, r, p1, p2);
                    for (Player p : playersIn(c, r)) {
                        hit(a, p, e.num("dmg", 0));
                        for (StatusSpec s : e.statuses("status")) plugin.engine.status(p, s);
                        if (e.num("ignite", 0) > 0) p.setFireTicks((int) (e.num("ignite", 0) * 20));
                    }
                });
            }
            default -> plugin.getLogger().warning("Boss attack type not implemented: " + e.type());
        }
    }

    private void runLater(int ticks, Runnable r) {
        if (ticks <= 0) r.run();
        else plugin.getServer().getScheduler().runTaskLater(plugin, r, ticks);
    }

    /** Draws a warning ring for the given time, then runs the effect. */
    private void telegraph(Active a, Location c, double radius, int ticks, String particle, Runnable then) {
        new BukkitRunnable() {
            int t = 0;
            @Override public void run() {
                if (!alive(a)) { cancel(); return; }
                Fx.ring(c, particle, radius, Math.max(16, (int) (radius * 6)));
                t += 4;
                if (t >= ticks) { cancel(); then.run(); }
            }
        }.runTaskTimer(plugin, 0L, 4L);
    }

    private void telegraphOn(Active a, Location c, double radius, int ticks, String particle) {
        telegraph(a, c, radius, ticks, particle, () -> { });
    }

    private void burst(Location c, double r, String p1, String p2) {
        Fx.ring(c, p1, r, Math.max(24, (int) (r * 8)));
        Fx.ring(c, p2, r * 0.6, 24);
        Fx.particles(c.clone().add(0, 1, 0), p2, 40, r / 3);
    }

    private void hit(Active a, Player p, double dmg) {
        if (dmg <= 0 || p.isDead()) return;
        p.setNoDamageTicks(0);
        p.damage(dmg, a.entity);
    }

    private void knock(Player p, Location from, double strength) {
        Vector v = p.getLocation().toVector().subtract(from.toVector()).setY(0);
        if (v.lengthSquared() < 1e-6) return;
        p.setVelocity(p.getVelocity().add(v.normalize().multiply(strength * 0.6).setY(0.35)));
    }

    private void charge(Active a, EffectSpec e, Player target, int ticks, String particle) {
        Location from = a.entity.getLocation().clone();
        Vector dir = target.getLocation().toVector().subtract(from.toVector()).setY(0);
        if (dir.lengthSquared() < 1e-6) return;
        dir.normalize();
        double dist = e.num("dist", 12), dmg = e.num("dmg", 8);
        for (double d = 1; d <= dist; d += 1) Fx.particles(from.clone().add(dir.clone().multiply(d)).add(0, 0.2, 0), particle, 1, 0.1);
        runLater(ticks, () -> {
            if (!alive(a)) return;
            Set<UUID> hit = new HashSet<>();
            new BukkitRunnable() {
                int t = 0;
                @Override public void run() {
                    if (!alive(a) || t++ >= 12) { cancel(); return; }
                    a.entity.setVelocity(dir.clone().multiply(Math.min(1.6, dist / 9.0)).setY(0.05));
                    Fx.particles(a.entity.getLocation().add(0, 1, 0), particle, 6, 0.4);
                    for (Player p : playersIn(a.entity.getLocation(), 2.4)) if (hit.add(p.getUniqueId())) { hit(a, p, dmg); knock(p, a.entity.getLocation(), 1.2); }
                }
            }.runTaskTimer(plugin, 0L, 1L);
        });
    }

    private void shoot(Active a, Location start, Vector dir, double speed, double dmg, String particle) {
        Location pos = start.clone();
        new BukkitRunnable() {
            double travelled = 0;
            @Override public void run() {
                if (!alive(a)) { cancel(); return; }
                double moved = 0;
                while (moved < speed) {
                    pos.add(dir.clone().multiply(0.5));
                    moved += 0.5;
                    travelled += 0.5;
                    Fx.particles(pos, particle, 2, 0.05);
                    if (!pos.getBlock().isPassable() || travelled > 40) { cancel(); return; }
                    List<Player> hit = playersIn(pos, 0.9);
                    if (!hit.isEmpty()) { hit(a, hit.get(0), dmg); Fx.particles(pos, particle, 12, 0.3); cancel(); return; }
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private void summon(Active a, EffectSpec e, String particle) {
        a.adds.removeIf(x -> !x.isValid());
        int room = 10 - a.adds.size();
        int n = Math.min((int) e.num("count", 3), room);
        for (int i = 0; i < n; i++) {
            Location l = a.entity.getLocation().add(Math.cos(i * 2.0) * 3, 0, Math.sin(i * 2.0) * 3);
            Entity add = l.getWorld().spawnEntity(l, EntityType.valueOf(e.str("mob")));
            add.addScoreboardTag(ADD_TAG);
            a.adds.add(add);
            Fx.particles(l.clone().add(0, 1, 0), particle, 15, 0.4);
            if (add instanceof LivingEntity le) le.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 20 * 120, 0, true, false, false));
            if (add instanceof Mob m) m.setTarget(nearestPlayer(l, 30));
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> { if (add.isValid()) add.remove(); }, 20L * 90);
        }
    }

    private void zone(Active a, EffectSpec e, Location c, String p1, String p2) {
        double r = e.num("radius", 4), tick = e.num("tick_dmg", 1), ignite = e.num("ignite", 0);
        int total = (int) (e.num("duration", 6) * 20);
        List<StatusSpec> st = e.statuses("status");
        new BukkitRunnable() {
            int t = 0;
            @Override public void run() {
                if (!alive(a) || t >= total) { cancel(); return; }
                Fx.ring(c, p1, r, 20);
                Fx.particles(c.clone().add(0, 0.5, 0), p2, 6, r / 2);
                for (Player p : playersIn(c, r)) {
                    if (t % 20 == 0) hit(a, p, tick);
                    if (ignite > 0 && t % 20 == 0) p.setFireTicks((int) (ignite * 20));
                    for (StatusSpec s : st) plugin.engine.status(p, s);
                }
                t += 10;
            }
        }.runTaskTimer(plugin, 0L, 10L);
    }

    // ------------------------------------------------------------------ damage tracking and loot

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBossHurt(EntityDamageByEntityEvent e) {
        Active a = active;
        if (a == null || !e.getEntity().getUniqueId().equals(a.entity.getUniqueId())) return;
        Entity d = e.getDamager();
        Player p = null;
        if (d instanceof Player pl) p = pl;
        else if (d instanceof Projectile pr && pr.getShooter() instanceof Player pl) p = pl;
        else {
            String owner = plugin.engine.ownerOf(d);
            if (owner != null) p = plugin.getServer().getPlayer(UUID.fromString(owner));
        }
        if (p != null) { a.damage.merge(p.getUniqueId(), e.getFinalDamage(), Double::sum); plugin.progress.add(p, "boss_damage", Math.round(e.getFinalDamage())); }
    }

    @EventHandler
    public void onDeath(EntityDeathEvent e) {
        Active a = active;
        if (a != null && e.getEntity().getUniqueId().equals(a.entity.getUniqueId())) {
            e.getDrops().clear();
            e.setDroppedExp(0);
            victory(a, e.getEntity().getLocation());
        } else if (e.getEntity().getScoreboardTags().contains(ADD_TAG)) {
            e.getDrops().clear();
            e.setDroppedExp(0);
        }
    }

    private void victory(Active a, Location where) {
        cleanup(a);
        OriginDef theme = plugin.reg.origin(a.def.theme());
        Fx.particles(where.clone().add(0, 1.5, 0), "TOTEM_OF_UNDYING", 120, 1.5);
        for (Player p : plugin.getServer().getOnlinePlayers()) Fx.sound(p.getLocation(), "negativesmp:boss.death", 1f, 1f);
        List<Map.Entry<UUID, Double>> ranked = new ArrayList<>(a.damage.entrySet());
        ranked.sort((x, y) -> Double.compare(y.getValue(), x.getValue()));
        double minShare = plugin.getConfig().getDouble("bosses.min-damage-fraction", 0.02) * a.maxHp;
        int heartCap = plugin.getConfig().getInt("bosses.heart-cap", 3);
        StringBuilder top = new StringBuilder();
        int rank = 0;
        for (Map.Entry<UUID, Double> en : ranked) {
            if (en.getValue() < minShare) continue;
            Player p = plugin.getServer().getPlayer(en.getKey());
            PlayerData d = p == null ? null : plugin.data(p);
            if (d == null) continue;
            if (rank < 3) top.append(rank + 1).append(". ").append(p.getName()).append(" (").append(Math.round(en.getValue())).append(")  ");
            double lootMult = plugin.events.mult("boss_loot");
            long coins = Math.round((a.def.coinsMin() + rnd.nextInt(Math.max(1, a.def.coinsMax() - a.def.coinsMin() + 1))) * lootMult);
            plugin.earn(p, d, coins);
            int shards = (int) Math.round((2 + (rank < 3 ? 2 : 0)) * lootMult * plugin.events.mult("shards"));
            if (shards > 0) { plugin.items.give(p, plugin.crafting.create("negative_shard", shards)); p.sendMessage(Msg.ok("You found " + shards + " Negative Shards.")); }
            plugin.progress.add(p, "boss_kills", 1);
            p.sendMessage(Msg.ok("You earned " + coins + " coins for fighting " + a.def.name() + "."));
            if (rank < 3) {
                plugin.items.give(p, plugin.items.trophy(a.def));
                plugin.items.give(p, plugin.crafting.create("core_" + a.def.id(), 1));
                p.sendMessage(Msg.ok("You received the Core of " + a.def.name().replace("The ", "") + "."));
                p.sendMessage(Msg.ok("You received a " + a.def.name() + " Trophy."));
            }
            OriginDef own = plugin.reg.origin(d.profile.origin());
            if (own != null && rnd.nextDouble() < a.def.essenceChance()) {
                plugin.items.give(p, plugin.items.essence(own));
                p.sendMessage(Msg.ok("The boss left an Essence of " + own.name() + " for you."));
            }
            if (rank < 3 && d.bonusHearts < heartCap && rnd.nextDouble() < a.def.heartChance()) {
                plugin.items.give(p, plugin.items.heartCrystal());
                plugin.getServer().broadcast(Msg.ok(p.getName() + " found a rare Heart Crystal!"));
            }
            plugin.store.save(d);
            rank++;
        }
        plugin.getServer().broadcast(Msg.ok(a.def.name() + " has fallen!" + (top.length() > 0 ? " Top damage: " + top : "")));
    }
}
