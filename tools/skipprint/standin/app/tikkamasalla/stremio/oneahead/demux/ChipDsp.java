package app.tikkamasalla.stremio.oneahead.demux;

/**
 * Stand-in for the app's native speed-up. It always answers "not available", so the matcher runs its own Java loops.
 * Those give the same bits as the native code.
 */
public final class ChipDsp {
    public static final int PINNED_BYTES = 12 * 1024;

    private ChipDsp() {}

    public static boolean on() { return false; }

    public static void fft(float[] z, int h, int[] rev, float[] tw, float[] wr, float[] wi, boolean inverse, boolean small) {
        throw new UnsupportedOperationException();
    }

    public static void powers(float[] sig, int at, int hop, int count, float[] window, int h, int[] rev, float[] tw,
                              float[] wr, float[] wi, int binLo, int binHi, int bins, float[] out) {
        throw new UnsupportedOperationException();
    }

    public static void bandSums(float[] c, int ct, float[] h, int ht, int bands, int kfLo, int lags, double[] sums) {
        throw new UnsupportedOperationException();
    }
}
