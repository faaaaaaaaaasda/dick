package net.negativesmp.core.origin;

import java.util.*;

/** One building block of an ability: a type plus its parameters. The Bukkit layer implements each type once. */
public record EffectSpec(String type, Map<String, Object> params) {
    public double num(String name, double dflt) {
        return params.get(name) instanceof Number n ? n.doubleValue() : dflt;
    }

    public String str(String name) { return params.get(name) instanceof String s ? s : ""; }

    public List<StatusSpec> statuses(String name) {
        List<StatusSpec> out = new ArrayList<>();
        if (params.get(name) instanceof List<?> l) {
            for (Object o : l) {
                if (o instanceof Map<?, ?> m) {
                    String eff = m.get("effect") instanceof String s ? s : "";
                    int amp = m.get("amp") instanceof Number n ? n.intValue() : 0;
                    double dur = m.get("dur") instanceof Number n ? n.doubleValue() : 0;
                    out.add(new StatusSpec(eff, amp, dur));
                }
            }
        }
        return out;
    }

    /** Player-facing description generated from the parameters, so lore can never disagree with behaviour. */
    public String describe() {
        StringBuilder b = new StringBuilder(Fmt.title(type));
        for (Map.Entry<String, Object> e : params.entrySet()) {
            Object v = e.getValue();
            if (v instanceof List<?>) {
                List<String> parts = new ArrayList<>();
                for (StatusSpec s : statuses(e.getKey())) parts.add(s.describe());
                if (!parts.isEmpty()) b.append(" [").append(String.join(", ", parts)).append("]");
            } else if (v instanceof Number n) {
                b.append(' ').append(e.getKey().replace('_', ' ')).append(' ').append(Fmt.num(n.doubleValue()));
            } else if (v instanceof Boolean bo) {
                if (bo) b.append(' ').append(e.getKey().replace('_', ' '));
            } else {
                b.append(' ').append(String.valueOf(v).toLowerCase(java.util.Locale.ROOT));
            }
        }
        return b.toString();
    }
}
