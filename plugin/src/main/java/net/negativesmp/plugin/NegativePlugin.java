package net.negativesmp.plugin;

import net.negativesmp.core.CooldownTracker;
import net.negativesmp.core.ManaConfig;
import net.negativesmp.core.ManaService;
import net.negativesmp.core.WeaponLedger;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** NEGATIVE SMP: 20 Origins, 200 abilities, 20 exclusive weapons, mana progression and PvP systems. */
public final class NegativePlugin extends JavaPlugin {
    Registry reg;
    Store store;
    ManaService mana;
    WeaponLedger ledger;
    CooldownTracker cooldowns;
    AbilityEngine engine;
    Passives passives;
    Weapons weapons;
    Abilities abilities;
    Notifier notifier;
    Pvp pvp;
    Hud hud;
    Menus menus;
    Social social;
    Cmd cmd;
    Items items;
    Bosses bosses;
    Crafting crafting;
    Progress progress;
    Events events;
    Arenas arenas;
    Tournaments tournaments;
    Trading trading;
    Market market;
    Spawn spawn;
    Cmd2 cmd2;
    final Map<UUID, PlayerData> online = new ConcurrentHashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        try {
            reg = Registry.load(getClassLoader());
            store = new Store(this);
            ledger = new WeaponLedger(System::currentTimeMillis);
            store.loadLedger(ledger);
            cooldowns = new CooldownTracker(System::currentTimeMillis);
            mana = new ManaService(manaConfig(), ledger, System::currentTimeMillis);
        } catch (Exception ex) {
            getLogger().severe("NEGATIVE SMP could not start: " + ex.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        engine = new AbilityEngine(this);
        passives = new Passives(this);
        weapons = new Weapons(this);
        abilities = new Abilities(this);
        notifier = new Notifier(this);
        pvp = new Pvp(this);
        hud = new Hud(this);
        menus = new Menus(this);
        social = new Social(this);
        social.load();
        items = new Items(this);
        bosses = new Bosses(this);
        crafting = new Crafting(this);
        progress = new Progress(this);
        events = new Events(this);
        arenas = new Arenas(this);
        arenas.load();
        tournaments = new Tournaments(this);
        trading = new Trading(this);
        market = new Market(this);
        market.load();
        spawn = new Spawn(this);
        cmd2 = new Cmd2(this);
        cmd = new Cmd(this);

        for (String name : new String[]{"negative", "origin", "origins", "mana", "abilities", "balance", "pay", "daily", "bounty", "team", "claim", "boss", "recipes", "quests", "achievements", "event", "arena", "tournament", "trade", "shop", "spawn"}) {
            PluginCommand pc = getCommand(name);
            if (pc == null) { getLogger().severe("Command '" + name + "' is missing from plugin.yml"); continue; }
            pc.setExecutor(cmd);
            pc.setTabCompleter(cmd);
        }
        getServer().getPluginManager().registerEvents(new Listeners(this), this);
        getServer().getPluginManager().registerEvents(menus, this);
        getServer().getPluginManager().registerEvents(social, this);
        getServer().getPluginManager().registerEvents(bosses, this);
        getServer().getPluginManager().registerEvents(arenas, this);
        crafting.registerRecipes();

        verifyNames();
        hud.start();
        bosses.start();
        events.start();
        tournaments.start();
        getServer().getScheduler().runTaskTimer(this, () -> weapons.auditOnline(), 100L, 100L);
        getServer().getScheduler().runTaskTimer(this, this::saveAll, 6000L, 6000L);
        for (Player p : getServer().getOnlinePlayers()) attach(p);
        getLogger().info("NEGATIVE SMP enabled: " + reg.origins.size() + " Origins, " + reg.abilities.size() + " abilities, " + reg.weaponsById.size() + " weapons.");
    }

    @Override
    public void onDisable() {
        if (store == null) return;
        if (bosses != null) bosses.shutdown();
        if (events != null) events.shutdown();
        for (Player p : getServer().getOnlinePlayers()) hud.remove(p);
        saveAll();
    }

    /** The Origin data uses vanilla names written without a game to check them against. Report any this server does not know. */
    private void verifyNames() {
        java.util.List<String> bad = new java.util.ArrayList<>();
        for (net.negativesmp.core.origin.OriginDef o : reg.origins.values()) {
            for (String pn : new String[]{o.particle(), o.particle2()}) {
                try { org.bukkit.Particle.valueOf(pn); } catch (IllegalArgumentException ex) { bad.add("particle " + pn + " (" + o.id() + ")"); }
            }
        }
        for (String s : net.negativesmp.core.origin.EffectRegistry.STATUSES) {
            if (org.bukkit.potion.PotionEffectType.getByKey(org.bukkit.NamespacedKey.minecraft(s)) == null) bad.add("status " + s);
        }
        for (String m : net.negativesmp.core.origin.EffectRegistry.MOBS) {
            try { org.bukkit.entity.EntityType.valueOf(m); } catch (IllegalArgumentException ex) { bad.add("mob " + m); }
        }
        if (bad.isEmpty()) getLogger().info("All particle, status effect and mob names were found on this server.");
        else getLogger().warning("These names in the Origin data are not known to this server version and will be skipped or replaced: " + bad);
    }

    ManaConfig manaConfig() {
        ConfigurationSection s = getConfig().getConfigurationSection("mana");
        return ManaConfig.fromMap(s == null ? Map.of() : toMap(s));
    }

    private static Map<String, Object> toMap(ConfigurationSection s) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (String k : s.getKeys(false)) {
            Object v = s.get(k);
            m.put(k, v instanceof ConfigurationSection cs ? toMap(cs) : v);
        }
        return m;
    }

    /** Returns null on success, or a message describing why the new config was rejected (the old one stays in force). */
    String reloadAll() {
        reloadConfig();
        try {
            mana = new ManaService(manaConfig(), ledger, System::currentTimeMillis);
        } catch (IllegalArgumentException ex) {
            return "config.yml was not applied: " + ex.getMessage();
        }
        social.load();
        for (Player p : getServer().getOnlinePlayers()) hud.refresh(p);
        return null;
    }

    PlayerData data(Player p) { return online.get(p.getUniqueId()); }

    PlayerData dataOrLoad(UUID id) {
        PlayerData d = online.get(id);
        if (d != null) return d;
        OfflinePlayer op = getServer().getOfflinePlayer(id);
        PlayerData loaded = store.load(id);
        if (loaded.name.isEmpty() && op.getName() != null) loaded.name = op.getName();
        return loaded;
    }

    /** Gives coins from play (kills, bosses, quests, tournaments) and counts them toward "coins earned". */
    void earn(Player p, PlayerData d, long coins) {
        if (coins <= 0) return;
        d.coins += coins;
        progress.add(p, "coins_earned", coins);
    }

    void saveLedger() { store.saveLedger(ledger); }

    void saveAll() {
        for (PlayerData d : online.values()) store.save(d);
        saveLedger();
        if (social != null) social.save();
    }

    void attach(Player p) {
        PlayerData d = store.load(p.getUniqueId());
        d.name = p.getName();
        d.aliveSince = System.currentTimeMillis();
        online.put(p.getUniqueId(), d);
        abilities.ensureSelection(d);
        passives.refreshAttributes(p);
        hud.refresh(p);
        progress.rollover(d);
        crafting.discover(p);
        events.show(p);
        if (d.profile.origin() == null) {
            getServer().getScheduler().runTaskLater(this, () -> {
                PlayerData cur = data(p);
                if (p.isOnline() && cur != null && cur.profile.origin() == null) menus.openOrigins(p);
            }, 40L);
        }
    }

    void detach(Player p) {
        PlayerData d = data(p);
        if (d == null) return;
        arenas.onQuit(p);
        trading.cancelFor(p);
        if (pvp.inCombat(d) && !p.isDead() && getConfig().getBoolean("pvp.kill-combat-loggers", true)) {
            d.combatLogged = true;
            Player k = d.lastAttacker == null ? null : getServer().getPlayer(d.lastAttacker);
            getServer().broadcast(Msg.err(p.getName() + " logged out in combat and was slain."));
            if (k != null && !k.equals(p)) pvp.handleKill(k, p, null);
            p.setHealth(0);
        }
        store.save(d);
        online.remove(p.getUniqueId());
        engine.forget(p.getUniqueId());
        Flash.clear(p.getUniqueId());
        hud.remove(p);
    }
}
