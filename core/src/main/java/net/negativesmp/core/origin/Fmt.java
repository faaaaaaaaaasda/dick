package net.negativesmp.core.origin;

import java.util.Locale;

final class Fmt {
    private Fmt() {}

    static String num(double d) { return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d); }

    static String title(String id) {
        StringBuilder b = new StringBuilder();
        for (String w : id.toLowerCase(Locale.ROOT).split("_")) {
            if (w.isEmpty()) continue;
            if (b.length() > 0) b.append(' ');
            b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return b.toString();
    }
}
