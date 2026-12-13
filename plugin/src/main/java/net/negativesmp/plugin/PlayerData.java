package net.negativesmp.plugin;

import net.negativesmp.core.PlayerProfile;
import org.bukkit.scoreboard.Scoreboard;

import java.util.*;

/** One player's saved progress (core profile + economy/social extras) and short-lived runtime state. */
final class PlayerData {
    final PlayerProfile profile;
    long coins;
    int bounty;
    long lastDailyDay = -1;
    int dailyStreak;
    int selectedSlot = 1;
    int bonusHearts;
    final Map<String, Long> counters = new HashMap<>();
    final Set<String> achievements = new HashSet<>();
    final Map<String, Integer> upgrades = new HashMap<>();
    final Map<String, Long> questProgress = new HashMap<>();
    final Set<String> questDone = new HashSet<>();
    String dailyKey = "", weeklyKey = "";
    double playSeconds;
    String name = "";

    // runtime only
    long aliveSince = System.currentTimeMillis();
    long combatUntil;
    UUID lastAttacker;
    boolean combatLogged;
    Scoreboard board;

    PlayerData(PlayerProfile profile) { this.profile = profile; }

    Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("profile", profile.toMap());
        m.put("coins", coins);
        m.put("bounty", bounty);
        m.put("last-daily-day", lastDailyDay);
        m.put("daily-streak", dailyStreak);
        m.put("selected-slot", selectedSlot);
        m.put("bonus-hearts", bonusHearts);
        m.put("counters", new LinkedHashMap<>(counters));
        m.put("achievements", new ArrayList<>(achievements));
        m.put("upgrades", new LinkedHashMap<>(upgrades));
        m.put("quest-progress", new LinkedHashMap<>(questProgress));
        m.put("quest-done", new ArrayList<>(questDone));
        m.put("daily-key", dailyKey);
        m.put("weekly-key", weeklyKey);
        return m;
    }

    static PlayerData fromMap(Map<String, ?> m) {
        @SuppressWarnings("unchecked") Map<String, ?> p = (Map<String, ?>) m.get("profile");
        PlayerData d = new PlayerData(PlayerProfile.fromMap(p));
        d.name = m.get("name") instanceof String s ? s : "";
        d.coins = m.get("coins") instanceof Number n ? n.longValue() : 0;
        d.bounty = m.get("bounty") instanceof Number n ? n.intValue() : 0;
        d.lastDailyDay = m.get("last-daily-day") instanceof Number n ? n.longValue() : -1;
        d.dailyStreak = m.get("daily-streak") instanceof Number n ? n.intValue() : 0;
        d.bonusHearts = m.get("bonus-hearts") instanceof Number n ? Math.max(0, n.intValue()) : 0;
        if (m.get("counters") instanceof Map<?, ?> cm) for (Map.Entry<?, ?> e : cm.entrySet()) if (e.getValue() instanceof Number n) d.counters.put(String.valueOf(e.getKey()), n.longValue());
        if (m.get("achievements") instanceof Collection<?> ac) for (Object x : ac) d.achievements.add(String.valueOf(x));
        if (m.get("upgrades") instanceof Map<?, ?> um) for (Map.Entry<?, ?> e : um.entrySet()) if (e.getValue() instanceof Number n) d.upgrades.put(String.valueOf(e.getKey()), n.intValue());
        if (m.get("quest-progress") instanceof Map<?, ?> qm) for (Map.Entry<?, ?> e : qm.entrySet()) if (e.getValue() instanceof Number n) d.questProgress.put(String.valueOf(e.getKey()), n.longValue());
        if (m.get("quest-done") instanceof Collection<?> qd) for (Object x : qd) d.questDone.add(String.valueOf(x));
        d.dailyKey = m.get("daily-key") instanceof String s ? s : "";
        d.weeklyKey = m.get("weekly-key") instanceof String s ? s : "";
        d.selectedSlot = m.get("selected-slot") instanceof Number n ? Math.max(1, Math.min(10, n.intValue())) : 1;
        return d;
    }
}
