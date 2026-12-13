package net.negativesmp.core.origin;

/** One potion-style status. dur is seconds; 0 means "while the condition holds" (passives only). */
public record StatusSpec(String effect, int amp, double dur) {
    public String describe() {
        String[] roman = {"I", "II", "III", "IV", "V"};
        String lvl = amp >= 0 && amp < roman.length ? roman[amp] : String.valueOf(amp + 1);
        String name = Fmt.title(effect);
        return dur > 0 ? name + " " + lvl + " " + Fmt.num(dur) + "s" : name + " " + lvl;
    }
}
