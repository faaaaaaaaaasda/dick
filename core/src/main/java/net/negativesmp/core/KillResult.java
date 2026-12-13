package net.negativesmp.core;

import java.util.List;

public record KillResult(boolean counted, Reason reason, List<ManaEvent> events) {
    public enum Reason { COUNTED, SELF, SAME_IP, SPAWN_KILL, VICTIM_NO_MANA, PAIR_COOLDOWN, RATE_LIMIT }
}
