package app.mrgemstar.keys;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Statistical checks, plain Java. False-alarm rate is about one in a million per check. */
final class Randomness {
    private Randomness() {}

    /** Every key must be equally likely to land in every position. */
    static void checkPositions(String alphabet, List<char[]> layouts) {
        int n = alphabet.length();
        long[][] counts = new long[n][n];
        for (char[] layout : layouts) {
            boolean[] seen = new boolean[n];
            for (int pos = 0; pos < n; pos++) {
                int k = alphabet.indexOf(layout[pos]);
                if (k < 0 || seen[k]) fail("not a permutation: " + new String(layout));
                seen[k] = true;
                counts[pos][k]++;
            }
        }
        checkMatrix("key positions are biased", counts, layouts.size());
    }

    /** Knowing an earlier layout must not help guess a later one. */
    static void checkIndependence(List<char[]> layouts) {
        int n = layouts.get(0).length;
        for (int lag = 1; lag <= 5; lag++) {
            long[][] moves = new long[n][n]; // [old position][new position]
            for (int s = lag; s < layouts.size(); s++) {
                String now = new String(layouts.get(s));
                for (int pos = 0; pos < n; pos++) {
                    moves[pos][now.indexOf(layouts.get(s - lag)[pos])]++;
                }
            }
            checkMatrix("layout predicts the one " + lag + " later", moves, layouts.size() - lag);
        }
    }

    static void checkNoRepeats(List<char[]> layouts) {
        Set<String> seen = new HashSet<>();
        for (char[] layout : layouts) {
            if (!seen.add(new String(layout))) fail("repeated layout: " + new String(layout));
        }
    }

    /** For characters typed by hitting one spot: uniform, and independent of the previous one. */
    static void checkTyped(String alphabet, String typed) {
        int n = alphabet.length(), total = typed.length();
        long[] single = new long[n];
        long[] pair = new long[n * n];
        for (int i = 0; i < total; i++) {
            int a = alphabet.indexOf(typed.charAt(i));
            int b = alphabet.indexOf(typed.charAt((i + 1) % total));
            if (a < 0 || b < 0) fail("unexpected character in: " + typed);
            single[a]++;
            pair[a * n + b]++;
        }
        double singles = chi(single, (double) total / n);
        limit("typed characters are biased", singles, n - 1);
        limit("typed characters follow a pattern",
                chi(pair, (double) total / (n * n)) - singles, n * n - n);
    }

    private static double chi(long[] counts, double expected) {
        double sum = 0;
        for (long c : counts) sum += (c - expected) * (c - expected) / expected;
        return sum;
    }

    private static void checkMatrix(String what, long[][] counts, int samples) {
        int n = counts.length;
        double sum = 0;
        for (long[] row : counts) sum += chi(row, (double) samples / n);
        limit(what, sum * (n - 1) / n, (n - 1) * (n - 1));
    }

    private static void limit(String what, double statistic, int df) {
        double v = 2.0 / (9 * df); // Wilson-Hilferty approximation, z = 4.75
        double max = df * Math.pow(1 - v + 4.75 * Math.sqrt(v), 3);
        if (statistic > max) fail(what + " (chi-square " + statistic + " > " + max + ")");
    }

    private static void fail(String message) {
        throw new AssertionError("PREDICTABLE: " + message);
    }
}
