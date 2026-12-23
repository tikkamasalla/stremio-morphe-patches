package io.skipprint.core;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import app.tikkamasalla.stremio.oneahead.OneAheadThemeMatcher;
import app.tikkamasalla.stremio.oneahead.SkipPrintBridge;
import app.tikkamasalla.stremio.oneahead.ThemeLive;

/**
 * Finds a show's opening in an episode's sound with theme-song fingerprints. This is the one public entry of the
 * library; all matching is done by the Stremio app's own classes. Nothing here opens a file, uses the network
 * or starts a program: the caller brings the sound ({@link Sound}) and the fingerprint bytes ({@link Store}).
 *
 * <pre>
 *   List&lt;Fingerprint&gt; prints = OpeningFinder.fingerprints("tt0903747", store);
 *   List&lt;Segment&gt; found = OpeningFinder.find(sound, prints);
 * </pre>
 */
public final class OpeningFinder {
    /** Samples per second of the sound the caller passes in: one channel, any constant loudness. */
    public static final int SAMPLE_RATE = ThemeLive.SR;
    /** An opening is looked for in this many seconds from the start of the episode. */
    public static final double SEARCH_SECONDS = OneAheadThemeMatcher.HEAD_S;
    /** Every skip starts this much after the song's start and ends this much before its end. */
    public static final double TRIM_SECONDS = OneAheadThemeMatcher.TRIM_S;
    /** The most song versions read for one show. */
    public static final int MAX_VERSIONS = 6;
    /** A fingerprint file is never larger than this. */
    public static final int MAX_FILE_BYTES = SkipPrintBridge.MAX_FILE_BYTES;

    /** A skip that would start this soon starts at second 0 instead: the song starts with the file. */
    private static final double FILE_START_S = OneAheadThemeMatcher.TRIM_S + 1.5;

    /** Sound goes to the matcher in slices of this length, like in the app. */
    private static final double SLICE_S = 16;

    private OpeningFinder() {}

    /** The episode's sound from second 0 on, 8000 Hz mono, without gaps. */
    public interface Sound {
        /** Fills {@code dst} from the front and returns how many samples were written, at least 1, or -1 at the end. */
        int read(float[] dst) throws IOException;
    }

    /** Where fingerprint files come from: the published branch, a folder, a cache. */
    public interface Store {
        /** The bytes of one file by its path, such as {@code tfc/47/tt0903747-0.tfc}; null when there is no such file. */
        byte[] get(String path) throws IOException;
    }

    /** One loaded song version. */
    public static final class Fingerprint {
        final ThemeLive.Clip clip;
        private final String name;

        private Fingerprint(String name, ThemeLive.Clip clip) {
            this.name = name;
            this.clip = clip;
        }

        /** Reads the bytes of a .tfc file; null when they are not a valid fingerprint. */
        public static Fingerprint read(String name, byte[] data) {
            ThemeLive.Clip c = data == null || data.length > MAX_FILE_BYTES ? null : SkipPrintBridge.read(name, data);
            return c == null ? null : new Fingerprint(name, c);
        }

        public String name() { return name; }

        /** The song's length in seconds. */
        public double seconds() { return SkipPrintBridge.samples(clip) / (double) SAMPLE_RATE; }
    }

    /** A stretch of the episode. All times are seconds on the clock of the sound passed in. */
    public static final class Segment {
        /** What it is: always "opening" today. */
        public final String type;
        /** Where the song plays. */
        public final double songStart, songEnd;
        /** The range the app skips: inside the song, with the safety trim taken off. */
        public final double skipStart, skipEnd;
        /** Middle value of the window scores, 0 to 1. A clean copy of the song scores above 0.8. */
        public final double strength;
        /** How many of the song's 10 s windows match, of how many. */
        public final int goodWindows, windows;
        /** Playing speed of the song in the episode against the fingerprint: 1, 0.95904 or 1.04271. */
        public final double speed;
        /** Name of the fingerprint that matched. */
        public final String fingerprint;

        private Segment(String name, ThemeLive.Out o, ThemeLive.Trust t, double songEnd, double[] skip) {
            type = "opening";
            songStart = Math.max(0, Math.max(t.startS, o.coreStartS));
            // The end check listens in 2 s windows: within 2 s of the song's last sound it says "played to the end".
            this.songEnd = Math.min(t.endS, o.coreEndS - songEnd <= 2 ? o.coreEndS : songEnd);
            skipStart = skip[0] <= FILE_START_S ? 0 : skip[0];
            skipEnd = skip[1];
            strength = o.median;
            int good = 0;
            for (double w : o.wins) if (w >= ThemeLive.GOOD_ABS) good++;
            goodWindows = good;
            windows = o.total;
            speed = o.speed;
            fingerprint = name;
        }
    }

    /** Path of song version {@code n} (from 0) of a show below the root of the published files; null for a bad id. */
    public static String path(String imdbId, int n) {
        if (imdbId == null || !imdbId.matches("tt[0-9]{2,}") || n < 0) return null;
        return "tfc/" + imdbId.substring(imdbId.length() - 2) + "/" + imdbId + "-" + n + ".tfc";
    }

    /** All song versions of a show. They are numbered without a gap, so the first missing file ends the list. */
    public static List<Fingerprint> fingerprints(String imdbId, Store store) throws IOException {
        if (path(imdbId, 0) == null) throw new IOException("not an IMDb id: " + imdbId);
        List<Fingerprint> out = new ArrayList<>();
        for (int n = 0; n < MAX_VERSIONS; n++) {
            byte[] data = store.get(path(imdbId, n));
            if (data == null) break;
            Fingerprint f = Fingerprint.read(imdbId + "-" + n, data);
            if (f == null) throw new IOException("damaged fingerprint " + path(imdbId, n));
            out.add(f);
        }
        return out;
    }

    /** How many seconds of sound {@link #find} reads at most. */
    public static double secondsNeeded(List<Fingerprint> prints) {
        double longest = 0;
        for (Fingerprint f : prints) longest = Math.max(longest, f.seconds());
        return SEARCH_SECONDS + longest / OneAheadThemeMatcher.SPEEDS[1] + SLICE_S;
    }

    /**
     * Listens to the episode's beginning and returns the segments found, none when the song is not in it. Reads only as
     * far as needed: it stops once every song version was found or given up.
     */
    public static List<Segment> find(Sound sound, List<Fingerprint> prints) throws IOException {
        List<ThemeLive> running = new ArrayList<>();
        for (Fingerprint f : prints) running.add(new ThemeLive(f.clip, 0).sparseSearch(true));
        ThemeLive.Out[] last = new ThemeLive.Out[prints.size()];
        long left = (long) (secondsNeeded(prints) * SAMPLE_RATE);
        float[] buf = new float[(int) (SLICE_S * SAMPLE_RATE)];
        for (boolean busy = !prints.isEmpty(); busy && left > 0; ) {
            int n = sound.read(buf);
            left = n < 0 ? 0 : left - n;
            busy = false;
            for (int i = 0; i < last.length; i++) {
                if (ended(last[i])) continue;
                last[i] = running.get(i).push(buf, 0, Math.max(n, 0), left <= 0);
                busy |= !ended(last[i]);
            }
        }
        // Versions of one song overlap (a short and a long cut): the one that covers most of the episode is the opening.
        Segment best = null;
        for (int i = 0; i < last.length; i++) {
            Segment s = segment(prints.get(i).name, last[i]);
            if (s != null && (best == null || s.songEnd - s.songStart > best.songEnd - best.songStart)) best = s;
        }
        return best == null ? Collections.<Segment>emptyList() : Collections.singletonList(best);
    }

    private static boolean ended(ThemeLive.Out o) {
        return o != null && (o.phase == ThemeLive.Phase.VERIFIED || o.phase == ThemeLive.Phase.REJECTED);
    }

    /** The range the app skips for a verified whole song (its trust rule, end rule and trim), or null. */
    private static Segment segment(String name, ThemeLive.Out o) {
        ThemeLive.Trust t = ThemeLive.trust(o);
        if (t.rejected()) return null;
        // The skip never passes the song's last sound, nor the place where the episode stops matching the song.
        double end = o.matchEndS < o.coreEndS ? o.matchEndS : o.coreEndS;
        double[] skip = OneAheadThemeMatcher.trimmed(Math.max(0, t.startS), Math.min(t.endS, end + TRIM_SECONDS));
        if (skip == null || skip[0] >= SEARCH_SECONDS) return null;
        return new Segment(name, o, t, end, skip);
    }
}
