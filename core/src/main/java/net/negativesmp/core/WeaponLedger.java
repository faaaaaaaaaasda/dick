package net.negativesmp.core;

import java.util.*;
import java.util.function.LongSupplier;

/**
 * The single source of truth for exclusive weapons. Every weapon item carries a serial in its
 * PersistentDataContainer; an item is only genuine if the ledger knows the serial and it is not revoked.
 * Copies (creative, dupe glitches, forged serials) are found by audit() and must be destroyed by the plugin.
 */
public final class WeaponLedger {
    public enum Status { VALID, UNKNOWN, REVOKED, WRONG_OWNER, WRONG_ORIGIN }

    public record Entry(String serial, UUID owner, String origin, long issuedAt, boolean revoked) {
        Entry withRevoked() { return new Entry(serial, owner, origin, issuedAt, true); }
    }

    /** One weapon item found somewhere. holder is null for items in containers or on the ground. */
    public record Sighting(String serial, UUID holder, String holderOrigin, String where, boolean inOwnerInventory) {}

    private final Map<String, Entry> entries = new LinkedHashMap<>();
    private final LongSupplier clock;

    public WeaponLedger(LongSupplier clock) { this.clock = clock; }

    /** Issues the weapon for (player, origin) exactly once. Empty if it was already issued. */
    public synchronized Optional<String> issue(PlayerProfile p, String origin) {
        if (p.weaponIssuedFor(origin)) return Optional.empty();
        p.markWeaponIssued(origin);
        return Optional.of(mint(p.id(), origin));
    }

    /** Admin path: revokes the old weapon(s) for this Origin and issues a fresh one. */
    public synchronized String reissue(PlayerProfile p, String origin) {
        revoke(p.id(), origin);
        p.markWeaponIssued(origin);
        return mint(p.id(), origin);
    }

    public synchronized int revoke(UUID owner, String origin) {
        int n = 0;
        for (Entry e : new ArrayList<>(entries.values())) {
            if (!e.revoked() && e.owner().equals(owner) && e.origin().equals(origin)) {
                entries.put(e.serial(), e.withRevoked());
                n++;
            }
        }
        return n;
    }

    public synchronized int revokeAll(UUID owner) {
        int n = 0;
        for (Entry e : new ArrayList<>(entries.values())) {
            if (!e.revoked() && e.owner().equals(owner)) { entries.put(e.serial(), e.withRevoked()); n++; }
        }
        return n;
    }

    public synchronized Status validate(String serial, UUID holder, String holderOrigin) {
        Entry e = entries.get(serial);
        if (e == null) return Status.UNKNOWN;
        if (e.revoked()) return Status.REVOKED;
        if (holder != null) {
            if (!holder.equals(e.owner())) return Status.WRONG_OWNER;
            if (!e.origin().equals(holderOrigin)) return Status.WRONG_ORIGIN;
        }
        return Status.VALID;
    }

    public synchronized List<Entry> activeFor(UUID owner) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : entries.values()) if (!e.revoked() && e.owner().equals(owner)) out.add(e);
        return out;
    }

    /** Returns every sighting the plugin must delete: invalid items plus all but one copy of any duplicated serial. */
    public synchronized List<Sighting> audit(Collection<Sighting> sightings) {
        List<Sighting> destroy = new ArrayList<>();
        Map<String, List<Sighting>> valid = new LinkedHashMap<>();
        for (Sighting s : sightings) {
            if (validate(s.serial(), s.holder(), s.holderOrigin()) != Status.VALID) destroy.add(s);
            else valid.computeIfAbsent(s.serial(), k -> new ArrayList<>()).add(s);
        }
        for (List<Sighting> copies : valid.values()) {
            if (copies.size() < 2) continue;
            int keep = 0;
            for (int i = 0; i < copies.size(); i++) if (copies.get(i).inOwnerInventory()) { keep = i; break; }
            for (int i = 0; i < copies.size(); i++) if (i != keep) destroy.add(copies.get(i));
        }
        return destroy;
    }

    public synchronized List<Map<String, Object>> snapshot() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Entry e : entries.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("serial", e.serial());
            m.put("owner", e.owner().toString());
            m.put("origin", e.origin());
            m.put("issued-at", e.issuedAt());
            m.put("revoked", e.revoked());
            out.add(m);
        }
        return out;
    }

    public synchronized void restore(Collection<? extends Map<?, ?>> data) {
        entries.clear();
        for (Map<?, ?> m : data) {
            String serial = String.valueOf(m.get("serial"));
            long at = m.get("issued-at") instanceof Number n ? n.longValue() : 0L;
            boolean revoked = m.get("revoked") instanceof Boolean b && b;
            entries.put(serial, new Entry(serial, UUID.fromString(String.valueOf(m.get("owner"))), String.valueOf(m.get("origin")), at, revoked));
        }
    }

    private String mint(UUID owner, String origin) {
        String s = UUID.randomUUID().toString().replace("-", "");
        entries.put(s, new Entry(s, owner, origin, clock.getAsLong(), false));
        return s;
    }
}
