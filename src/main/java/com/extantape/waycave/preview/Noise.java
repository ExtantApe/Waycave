package com.extantape.waycave.preview;

/** Smooth value noise from a seed, so one seed always draws the same rock. Values are in -1..1. */
public final class Noise {
    private final long seed;

    public Noise(long seed) { this.seed = mix(seed); }

    static long mix(long z) {
        z += 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private double at(long x, long y, long z) {
        long h = mix(seed ^ (x * 0x632BE59BD9B4E019L) ^ (y * 0x85157AF5L) ^ (z * 0x9E3779B97F4A7C15L));
        return ((h >>> 11) * 0x1.0p-53) * 2 - 1;
    }

    private static double fade(double t) { return t * t * (3 - 2 * t); }

    public double get(double x, double y, double z) {
        long x0 = (long) Math.floor(x), y0 = (long) Math.floor(y), z0 = (long) Math.floor(z);
        double fx = fade(x - x0), fy = fade(y - y0), fz = fade(z - z0);
        double a = lerp(fx, at(x0, y0, z0), at(x0 + 1, y0, z0)), b = lerp(fx, at(x0, y0 + 1, z0), at(x0 + 1, y0 + 1, z0));
        double c = lerp(fx, at(x0, y0, z0 + 1), at(x0 + 1, y0, z0 + 1)), d = lerp(fx, at(x0, y0 + 1, z0 + 1), at(x0 + 1, y0 + 1, z0 + 1));
        return lerp(fz, lerp(fy, a, b), lerp(fy, c, d));
    }

    public double get(double x, double z) { return get(x, 0.5, z); }

    /** A few octaves layered, still about -1..1. */
    public double fbm(double x, double y, double z, int octaves) {
        double sum = 0, amp = 1, norm = 0;
        for (int i = 0; i < octaves; i++) {
            sum += amp * get(x, y + i * 31.7, z);
            norm += amp;
            amp *= 0.5; x *= 2; y *= 2; z *= 2;
        }
        return sum / norm;
    }

    public double fbm(double x, double z, int octaves) { return fbm(x, 0.5, z, octaves); }

    static double lerp(double t, double a, double b) { return a + (b - a) * t; }
}
