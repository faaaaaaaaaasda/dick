package net.negativesmp.plugin;

import org.bukkit.Location;
import org.bukkit.Particle;

/** Particle and sound helpers. Unknown particle names fall back to CRIT instead of throwing. */
final class Fx {
    private Fx() {}

    static void particles(Location l, String name, int count, double spread) {
        if (l.getWorld() == null) return;
        Particle p;
        try {
            p = Particle.valueOf(name);
        } catch (IllegalArgumentException ex) {
            p = Particle.CRIT;
        }
        l.getWorld().spawnParticle(p, l, count, spread, spread, spread, 0.02);
    }

    static void ring(Location c, String particle, double radius, int points) {
        for (int i = 0; i < points; i++) {
            double a = 2 * Math.PI * i / points;
            particles(c.clone().add(Math.cos(a) * radius, 0.15, Math.sin(a) * radius), particle, 1, 0.02);
        }
    }

    /** Ten cast animations, one per ability slot, drawn in the Origin's two particles. */
    static void castAnimation(Location base, String p1, String p2, int pattern) {
        Location c = base.clone().add(0, 0.1, 0);
        switch (pattern) {
            case 1 -> ring(c, p1, 2.5, 24);
            case 2 -> { for (int i = 0; i < 14; i++) particles(c.clone().add(0, i * 0.22, 0), i % 2 == 0 ? p1 : p2, 1, 0.1); }
            case 3 -> { for (int i = 0; i < 40; i++) particles(c.clone().add(Math.cos(i * 0.5) * 1.5, i * 0.07, Math.sin(i * 0.5) * 1.5), p1, 1, 0.02); }
            case 4 -> { ring(c, p1, 1.8, 18); ring(c.clone().add(0, 1.5, 0), p2, 1.8, 18); }
            case 5 -> { for (int i = 0; i < 40; i++) { double a = i * 2.4, y = Math.cos(i * 0.16) * 1.4; double r = Math.sqrt(Math.max(0, 1.96 - y * y)) + 0.3; particles(c.clone().add(Math.cos(a) * r, 1.4 + y, Math.sin(a) * r), p2, 1, 0.02); } }
            case 6 -> { for (int arm = 0; arm < 4; arm++) for (int i = 1; i <= 6; i++) particles(c.clone().add(Math.cos(arm * Math.PI / 2) * i * 0.4, 0.8, Math.sin(arm * Math.PI / 2) * i * 0.4), p1, 1, 0.03); }
            case 7 -> { for (int i = 0; i < 40; i++) for (int s = 0; s < 2; s++) particles(c.clone().add(Math.cos(i * 0.4 + s * Math.PI) * 1.2, i * 0.07, Math.sin(i * 0.4 + s * Math.PI) * 1.2), s == 0 ? p1 : p2, 1, 0.02); }
            case 8 -> { for (int k = 0; k < 5; k++) { double a1 = k * 2 * Math.PI / 5, a2 = (k + 2) * 2 * Math.PI / 5; for (int i = 0; i <= 6; i++) { double t = i / 6.0; particles(c.clone().add((Math.cos(a1) * (1 - t) + Math.cos(a2) * t) * 2, 1.0, (Math.sin(a1) * (1 - t) + Math.sin(a2) * t) * 2), p1, 1, 0.02); } } }
            case 9 -> { for (int side = -1; side <= 1; side += 2) for (int i = 0; i < 12; i++) { double t = i / 11.0; particles(c.clone().add(side * (0.4 + t * 1.8), 0.8 + Math.sin(t * Math.PI) * 1.1, -0.3 * t), i % 2 == 0 ? p1 : p2, 1, 0.02); } }
            default -> { ring(c, p1, 3.5, 36); for (int i = 0; i < 16; i++) particles(c.clone().add(0, i * 0.2, 0), p2, 2, 0.15); particles(c.clone().add(0, 1, 0), p2, 30, 1.0); }
        }
    }

    static void sound(Location l, String key, float volume, float pitch) {
        if (l.getWorld() != null) l.getWorld().playSound(l, key, volume, pitch);
    }
}
