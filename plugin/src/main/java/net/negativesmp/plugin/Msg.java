package net.negativesmp.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;

/** Dark-fantasy palette and message helpers: black, dark red, dark purple, white, dark grey. */
final class Msg {
    static final TextColor RED = TextColor.color(0x9B1C2A);
    static final TextColor PURPLE = TextColor.color(0x7A3FA8);
    static final TextColor WHITE = TextColor.color(0xEDEDF2);
    static final TextColor GREY = TextColor.color(0x8A8A96);
    static final TextColor DARK = TextColor.color(0x55555F);
    static final TextColor GREEN = TextColor.color(0x58B368);
    static final TextColor GOLD = TextColor.color(0xD4AF37);

    private Msg() {}

    static Component t(String s, TextColor c) { return Component.text(s, c).decoration(TextDecoration.ITALIC, false); }
    static Component bold(String s, TextColor c) { return t(s, c).decorate(TextDecoration.BOLD); }

    static Component prefix() { return bold("NEGATIVE", RED).append(bold(" SMP ", PURPLE)).append(t("\u00bb ", DARK)); }
    static Component ok(String s) { return prefix().append(t(s, WHITE)); }
    static Component err(String s) { return prefix().append(t(s, RED)); }
    static Component info(String s) { return prefix().append(t(s, GREY)); }

    static TextColor hex(String h) {
        TextColor c = TextColor.fromHexString(h);
        return c == null ? WHITE : c;
    }
}
