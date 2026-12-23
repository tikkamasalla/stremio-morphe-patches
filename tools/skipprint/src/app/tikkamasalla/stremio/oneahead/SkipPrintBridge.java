package app.tikkamasalla.stremio.oneahead;

/** Opens the two things io.skipprint.core needs that the app keeps private to this package. */
public final class SkipPrintBridge {
    public static final int MAX_FILE_BYTES = ThemeCompact.MAX_BYTES;

    private SkipPrintBridge() {}

    /** The song in the bytes of a .tfc file, null when they are not valid. */
    public static ThemeLive.Clip read(String name, byte[] data) {
        return ThemeCompact.decode(data, name);
    }

    /** Length of the song in samples at its own speed. */
    public static int samples(ThemeLive.Clip clip) {
        return clip.thpLength(0);
    }
}
