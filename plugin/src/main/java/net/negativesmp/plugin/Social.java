package net.negativesmp.plugin;

import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerInteractEvent;

import java.util.*;

/** Teams with alliances, chunk claims and spawn protection. Saved to teams.json and claims.json. */
final class Social implements Listener {
    static final class Team {
        final String name;
        UUID leader;
        final Set<UUID> members = new LinkedHashSet<>();
        final Set<String> allies = new HashSet<>();
        Team(String name, UUID leader) { this.name = name; this.leader = leader; members.add(leader); }
    }

    static final class Claim {
        final UUID owner;
        final Set<UUID> trusted = new HashSet<>();
        Claim(UUID owner) { this.owner = owner; }
    }

    private final NegativePlugin plugin;
    final Map<String, Team> teams = new LinkedHashMap<>();
    final Map<UUID, String> teamOf = new HashMap<>();
    private final Map<UUID, String> invites = new HashMap<>();
    private final Set<String> allyRequests = new HashSet<>();
    final Map<String, Claim> claims = new HashMap<>();

    Social(NegativePlugin plugin) { this.plugin = plugin; }

    // ------------------------------------------------------------------ persistence

    void load() {
        teams.clear(); teamOf.clear(); claims.clear();
        if (plugin.store.readJson("teams.json") instanceof List<?> l) {
            for (Object o : l) {
                if (!(o instanceof Map<?, ?> m)) continue;
                try {
                    Team t = new Team(String.valueOf(m.get("name")), UUID.fromString(String.valueOf(m.get("leader"))));
                    if (m.get("members") instanceof List<?> ml) for (Object x : ml) { UUID u = UUID.fromString(String.valueOf(x)); t.members.add(u); }
                    if (m.get("allies") instanceof List<?> al) for (Object x : al) t.allies.add(String.valueOf(x));
                    teams.put(t.name.toLowerCase(Locale.ROOT), t);
                    for (UUID u : t.members) teamOf.put(u, t.name.toLowerCase(Locale.ROOT));
                } catch (IllegalArgumentException ignored) { }
            }
        }
        if (plugin.store.readJson("claims.json") instanceof List<?> l) {
            for (Object o : l) {
                if (!(o instanceof Map<?, ?> m)) continue;
                try {
                    Claim c = new Claim(UUID.fromString(String.valueOf(m.get("owner"))));
                    if (m.get("trusted") instanceof List<?> tl) for (Object x : tl) c.trusted.add(UUID.fromString(String.valueOf(x)));
                    claims.put(String.valueOf(m.get("chunk")), c);
                } catch (IllegalArgumentException ignored) { }
            }
        }
    }

    void save() {
        List<Object> tl = new ArrayList<>();
        for (Team t : teams.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", t.name); m.put("leader", t.leader.toString());
            List<String> ms = new ArrayList<>(); for (UUID u : t.members) ms.add(u.toString());
            m.put("members", ms); m.put("allies", new ArrayList<>(t.allies));
            tl.add(m);
        }
        plugin.store.writeJson("teams.json", tl);
        List<Object> cl = new ArrayList<>();
        for (Map.Entry<String, Claim> e : claims.entrySet()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("chunk", e.getKey()); m.put("owner", e.getValue().owner.toString());
            List<String> ts = new ArrayList<>(); for (UUID u : e.getValue().trusted) ts.add(u.toString());
            m.put("trusted", ts);
            cl.add(m);
        }
        plugin.store.writeJson("claims.json", cl);
    }

    // ------------------------------------------------------------------ teams

    boolean sameTeam(Player a, Player b) { return sameTeamUuid(a.getUniqueId(), b.getUniqueId()); }

    boolean sameTeamUuid(UUID a, UUID b) {
        if (a.equals(b)) return false;
        String ta = teamOf.get(a), tb = teamOf.get(b);
        if (ta == null || tb == null) return false;
        if (ta.equals(tb)) return true;
        Team x = teams.get(ta), y = teams.get(tb);
        return x != null && y != null && x.allies.contains(y.name.toLowerCase(Locale.ROOT)) && y.allies.contains(x.name.toLowerCase(Locale.ROOT));
    }

    void team(Player p, String[] a) {
        String sub = a.length == 0 ? "info" : a[0].toLowerCase(Locale.ROOT);
        UUID id = p.getUniqueId();
        Team mine = teamOf.containsKey(id) ? teams.get(teamOf.get(id)) : null;
        switch (sub) {
            case "create" -> {
                if (a.length < 2) { p.sendMessage(Msg.err("Usage: /team create <name>")); return; }
                if (mine != null) { p.sendMessage(Msg.err("Leave your team first.")); return; }
                String name = a[1];
                if (!name.matches("[A-Za-z0-9_]{3,16}")) { p.sendMessage(Msg.err("Team names are 3-16 letters, digits or underscores.")); return; }
                if (teams.containsKey(name.toLowerCase(Locale.ROOT))) { p.sendMessage(Msg.err("That team name is taken.")); return; }
                Team t = new Team(name, id);
                teams.put(name.toLowerCase(Locale.ROOT), t); teamOf.put(id, name.toLowerCase(Locale.ROOT));
                save();
                p.sendMessage(Msg.ok("Team " + name + " created."));
            }
            case "invite" -> {
                if (mine == null || !mine.leader.equals(id)) { p.sendMessage(Msg.err("Only a team leader can invite.")); return; }
                Player t = a.length < 2 ? null : plugin.getServer().getPlayerExact(a[1]);
                if (t == null) { p.sendMessage(Msg.err("That player is not online.")); return; }
                if (teamOf.containsKey(t.getUniqueId())) { p.sendMessage(Msg.err("They are already in a team.")); return; }
                if (mine.members.size() >= plugin.getConfig().getInt("teams.max-members", 6)) { p.sendMessage(Msg.err("Your team is full.")); return; }
                invites.put(t.getUniqueId(), mine.name.toLowerCase(Locale.ROOT));
                t.sendMessage(Msg.ok(p.getName() + " invited you to team " + mine.name + ". Use /team accept."));
                p.sendMessage(Msg.ok("Invite sent."));
            }
            case "accept" -> {
                String inv = invites.remove(id);
                Team t = inv == null ? null : teams.get(inv);
                if (t == null) { p.sendMessage(Msg.err("You have no pending invite.")); return; }
                if (mine != null) { p.sendMessage(Msg.err("Leave your team first.")); return; }
                t.members.add(id); teamOf.put(id, inv);
                save();
                for (UUID u : t.members) { Player m = plugin.getServer().getPlayer(u); if (m != null) m.sendMessage(Msg.ok(p.getName() + " joined the team.")); }
            }
            case "leave" -> {
                if (mine == null) { p.sendMessage(Msg.err("You are not in a team.")); return; }
                if (mine.leader.equals(id) && mine.members.size() > 1) { p.sendMessage(Msg.err("Pass leadership with /team leader <player> or disband the team.")); return; }
                removeMember(mine, id);
                p.sendMessage(Msg.ok("You left the team."));
            }
            case "kick" -> {
                if (mine == null || !mine.leader.equals(id)) { p.sendMessage(Msg.err("Only a team leader can kick.")); return; }
                @SuppressWarnings("deprecation") org.bukkit.OfflinePlayer t = a.length < 2 ? null : plugin.getServer().getOfflinePlayerIfCached(a[1]);
                if (t == null || !mine.members.contains(t.getUniqueId()) || t.getUniqueId().equals(id)) { p.sendMessage(Msg.err("That player is not on your team.")); return; }
                removeMember(mine, t.getUniqueId());
                p.sendMessage(Msg.ok("Removed " + a[1] + "."));
            }
            case "leader" -> {
                if (mine == null || !mine.leader.equals(id)) { p.sendMessage(Msg.err("Only the leader can do that.")); return; }
                Player t = a.length < 2 ? null : plugin.getServer().getPlayerExact(a[1]);
                if (t == null || !mine.members.contains(t.getUniqueId())) { p.sendMessage(Msg.err("That player is not on your team (or not online).")); return; }
                mine.leader = t.getUniqueId(); save();
                p.sendMessage(Msg.ok(t.getName() + " is now the leader."));
            }
            case "disband" -> {
                if (mine == null || !mine.leader.equals(id)) { p.sendMessage(Msg.err("Only the leader can disband.")); return; }
                for (UUID u : new ArrayList<>(mine.members)) teamOf.remove(u);
                teams.remove(mine.name.toLowerCase(Locale.ROOT));
                for (Team t : teams.values()) t.allies.remove(mine.name.toLowerCase(Locale.ROOT));
                save();
                p.sendMessage(Msg.ok("Team disbanded."));
            }
            case "ally" -> {
                if (mine == null || !mine.leader.equals(id)) { p.sendMessage(Msg.err("Only a team leader can manage alliances.")); return; }
                Team other = a.length < 2 ? null : teams.get(a[1].toLowerCase(Locale.ROOT));
                if (other == null || other == mine) { p.sendMessage(Msg.err("No such team.")); return; }
                String me = mine.name.toLowerCase(Locale.ROOT), them = other.name.toLowerCase(Locale.ROOT);
                mine.allies.add(them);
                if (other.allies.contains(me)) { save(); p.sendMessage(Msg.ok("You are now allied with " + other.name + ".")); }
                else {
                    save();
                    p.sendMessage(Msg.ok("Alliance offered to " + other.name + ". Their leader must run /team ally " + mine.name + "."));
                    Player ol = plugin.getServer().getPlayer(other.leader);
                    if (ol != null) ol.sendMessage(Msg.ok(mine.name + " wants an alliance. Run /team ally " + mine.name + " to accept."));
                }
            }
            case "unally" -> {
                if (mine == null || !mine.leader.equals(id)) { p.sendMessage(Msg.err("Only a team leader can manage alliances.")); return; }
                Team other = a.length < 2 ? null : teams.get(a[1].toLowerCase(Locale.ROOT));
                if (other == null) { p.sendMessage(Msg.err("No such team.")); return; }
                mine.allies.remove(other.name.toLowerCase(Locale.ROOT)); other.allies.remove(mine.name.toLowerCase(Locale.ROOT));
                save();
                p.sendMessage(Msg.ok("Alliance with " + other.name + " ended."));
            }
            default -> {
                if (mine == null) { p.sendMessage(Msg.info("You are not in a team. /team create <name>")); return; }
                StringBuilder sb = new StringBuilder();
                for (UUID u : mine.members) {
                    PlayerData d = plugin.dataOrLoad(u);
                    sb.append(d != null && !d.name.isEmpty() ? d.name : u.toString().substring(0, 8)).append(u.equals(mine.leader) ? "*" : "").append(", ");
                }
                p.sendMessage(Msg.ok("Team " + mine.name + ": " + sb.substring(0, Math.max(0, sb.length() - 2))));
                if (!mine.allies.isEmpty()) p.sendMessage(Msg.info("Allies: " + String.join(", ", mine.allies)));
            }
        }
    }

    private void removeMember(Team t, UUID id) {
        t.members.remove(id);
        teamOf.remove(id);
        if (t.members.isEmpty()) {
            teams.remove(t.name.toLowerCase(Locale.ROOT));
            for (Team o : teams.values()) o.allies.remove(t.name.toLowerCase(Locale.ROOT));
        }
        save();
    }

    // ------------------------------------------------------------------ claims

    static String key(Chunk c) { return c.getWorld().getName() + ";" + c.getX() + ";" + c.getZ(); }

    void claim(Player p, String[] a) {
        String sub = a.length == 0 ? "claim" : a[0].toLowerCase(Locale.ROOT);
        Chunk ch = p.getLocation().getChunk();
        String k = key(ch);
        Claim c = claims.get(k);
        switch (sub) {
            case "claim" -> {
                if (c != null) { p.sendMessage(Msg.err("This chunk is already claimed.")); return; }
                if (nearSpawn(p.getLocation())) { p.sendMessage(Msg.err("You cannot claim land this close to spawn.")); return; }
                int max = plugin.getConfig().getInt("claims.max-chunks-per-player", 9);
                long mine = claims.values().stream().filter(x -> x.owner.equals(p.getUniqueId())).count();
                if (mine >= max) { p.sendMessage(Msg.err("You have reached the limit of " + max + " claimed chunks.")); return; }
                claims.put(k, new Claim(p.getUniqueId()));
                save();
                p.sendMessage(Msg.ok("Chunk claimed (" + (mine + 1) + "/" + max + ")."));
            }
            case "unclaim" -> {
                if (c == null || (!c.owner.equals(p.getUniqueId()) && !p.hasPermission("negative.claim.bypass"))) { p.sendMessage(Msg.err("You do not own this chunk.")); return; }
                claims.remove(k); save();
                p.sendMessage(Msg.ok("Chunk released."));
            }
            case "trust", "untrust" -> {
                if (c == null || !c.owner.equals(p.getUniqueId())) { p.sendMessage(Msg.err("You do not own this chunk.")); return; }
                Player t = a.length < 2 ? null : plugin.getServer().getPlayerExact(a[1]);
                if (t == null) { p.sendMessage(Msg.err("That player is not online.")); return; }
                if (sub.equals("trust")) c.trusted.add(t.getUniqueId()); else c.trusted.remove(t.getUniqueId());
                save();
                p.sendMessage(Msg.ok((sub.equals("trust") ? "Trusted " : "Removed trust from ") + t.getName() + " on this chunk."));
            }
            default -> {
                if (c == null) p.sendMessage(Msg.info("This chunk is unclaimed."));
                else {
                    PlayerData od = plugin.dataOrLoad(c.owner);
                    p.sendMessage(Msg.info("Claimed by " + (od != null && !od.name.isEmpty() ? od.name : c.owner.toString().substring(0, 8)) + ". Trusted: " + c.trusted.size()));
                }
            }
        }
    }

    private boolean nearSpawn(Location l) {
        int r = plugin.getConfig().getInt("claims.spawn-protect-radius", 64);
        if (l.getWorld() == null || l.getWorld().getEnvironment() != org.bukkit.World.Environment.NORMAL) return false;
        Location s = l.getWorld().getSpawnLocation();
        double dx = l.getX() - s.getX(), dz = l.getZ() - s.getZ();
        return dx * dx + dz * dz <= (double) r * r;
    }

    private boolean allowed(Player p, Location l) {
        if (p.hasPermission("negative.claim.bypass")) return true;
        if (nearSpawn(l)) { Flash.send(p, Msg.t("Spawn is protected", Msg.RED)); return false; }
        Claim c = claims.get(key(l.getChunk()));
        if (c == null || c.owner.equals(p.getUniqueId()) || c.trusted.contains(p.getUniqueId())) return true;
        Flash.send(p, Msg.t("This land is claimed", Msg.RED));
        return false;
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) { if (!allowed(e.getPlayer(), e.getBlock().getLocation())) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) { if (!allowed(e.getPlayer(), e.getBlock().getLocation())) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onBucket(PlayerBucketEmptyEvent e) { if (!allowed(e.getPlayer(), e.getBlock().getLocation())) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null) return;
        if (!e.getClickedBlock().getType().isInteractable()) return;
        Claim c = claims.get(key(e.getClickedBlock().getChunk()));
        if (c == null) return;
        Player p = e.getPlayer();
        if (p.hasPermission("negative.claim.bypass") || c.owner.equals(p.getUniqueId()) || c.trusted.contains(p.getUniqueId())) return;
        Flash.send(p, Msg.t("This land is claimed", Msg.RED));
        e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(b -> claims.containsKey(key(b.getChunk())) || nearSpawn(b.getLocation()));
    }
}
