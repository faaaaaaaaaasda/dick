package net.negativesmp.core;

import java.util.*;

/** Everything NEGATIVE SMP persists about one player. Mutated only through ManaService / WeaponLedger. */
public final class PlayerProfile {
    private final UUID id;
    private int mana;
    private String origin;
    private final Map<String, TreeSet<Integer>> unlocked = new HashMap<>();
    private final Set<String> weaponIssued = new TreeSet<>();
    private int kills, rankedKills, deaths, streak, bestStreak;

    public PlayerProfile(UUID id) { this.id = Objects.requireNonNull(id); }

    public UUID id() { return id; }
    public int mana() { return mana; }
    public String origin() { return origin; }
    public int kills() { return kills; }
    public int rankedKills() { return rankedKills; }
    public int deaths() { return deaths; }
    public int streak() { return streak; }
    public int bestStreak() { return bestStreak; }
    public boolean weaponIssuedFor(String originId) { return weaponIssued.contains(originId); }
    public Set<Integer> unlockedSlots(String originId) {
        TreeSet<Integer> s = unlocked.get(originId);
        return s == null ? Set.of() : Collections.unmodifiableSet(s);
    }
    public boolean isUnlocked(String originId, int slot) { return unlockedSlots(originId).contains(slot); }

    void setMana(int m) { mana = m; }
    void setOrigin(String o) { origin = o; }
    boolean unlock(String originId, int slot) { return unlocked.computeIfAbsent(originId, k -> new TreeSet<>()).add(slot); }
    boolean lock(String originId, int slot) { TreeSet<Integer> s = unlocked.get(originId); return s != null && s.remove(slot); }
    void clearUnlocks(String originId) { unlocked.remove(originId); }
    void markWeaponIssued(String originId) { weaponIssued.add(originId); }
    void clearWeaponIssued(String originId) { weaponIssued.remove(originId); }
    void clearAllWeaponIssued() { weaponIssued.clear(); }
    public Set<String> weaponsIssued() { return Collections.unmodifiableSet(weaponIssued); }
    void recordDeath() { deaths++; streak = 0; }
    void recordKill() { kills++; }
    void recordRankedKill() { rankedKills++; streak++; if (streak > bestStreak) bestStreak = streak; }

    /** Plain-types snapshot, safe to hand to Bukkit's YamlConfiguration. */
    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id.toString());
        m.put("mana", mana);
        if (origin != null) m.put("origin", origin);
        Map<String, Object> u = new LinkedHashMap<>();
        for (Map.Entry<String, TreeSet<Integer>> e : unlocked.entrySet()) {
            if (!e.getValue().isEmpty()) u.put(e.getKey(), new ArrayList<>(e.getValue()));
        }
        m.put("unlocked", u);
        m.put("weapon-issued", new ArrayList<>(weaponIssued));
        m.put("kills", kills);
        m.put("ranked-kills", rankedKills);
        m.put("deaths", deaths);
        m.put("streak", streak);
        m.put("best-streak", bestStreak);
        return m;
    }

    public static PlayerProfile fromMap(Map<String, ?> m) {
        PlayerProfile p = new PlayerProfile(UUID.fromString(String.valueOf(m.get("id"))));
        p.mana = i(m, "mana");
        Object o = m.get("origin");
        p.origin = o == null ? null : String.valueOf(o);
        if (m.get("unlocked") instanceof Map<?, ?> um) {
            for (Map.Entry<?, ?> e : um.entrySet()) {
                if (e.getValue() instanceof Collection<?> c) {
                    for (Object s : c) if (s instanceof Number n) p.unlock(String.valueOf(e.getKey()), n.intValue());
                }
            }
        }
        if (m.get("weapon-issued") instanceof Collection<?> wc) for (Object w : wc) p.weaponIssued.add(String.valueOf(w));
        p.kills = i(m, "kills");
        p.rankedKills = i(m, "ranked-kills");
        p.deaths = i(m, "deaths");
        p.streak = i(m, "streak");
        p.bestStreak = i(m, "best-streak");
        return p;
    }

    private static int i(Map<String, ?> m, String k) { Object o = m.get(k); return o instanceof Number n ? n.intValue() : 0; }
}
