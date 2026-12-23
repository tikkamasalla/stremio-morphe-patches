package io.skipprint.cli;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import io.skipprint.core.OpeningFinder;
import io.skipprint.core.OpeningFinder.Fingerprint;
import io.skipprint.core.OpeningFinder.Segment;

/** The command line: reads the arguments, brings the sound and the fingerprints together and prints the answer. */
public final class Main {
    private static final int FOUND = 0, NOT_FOUND = 1, ERROR = 2;

    /** Our own output. One class of the app prints a diagnostic line to System.out; {@link #main} hides it. */
    private static final PrintStream OUT = System.out;

    private static final String USAGE = String.join("\n",
            "Usage:",
            "  skipprint match <video file> --show <IMDb id> [options]    look for the show's opening",
            "  skipprint match <video file> --tfc <file.tfc> [options]    the same with a local fingerprint",
            "  skipprint info <file.tfc>                                  print what a fingerprint holds",
            "",
            "Options for match:",
            "  --json            print one JSON object",
            "  --audio <n>       audio track to listen to, 0 is the first (default 0)",
            "  --ffmpeg <path>   the ffmpeg program (default: ffmpeg on the PATH)",
            "",
            "A video file of - reads the file name from standard input (UTF-8, one line).",
            "Exit code: 0 opening found, 1 not found, 2 error.");

    private Main() {}

    public static void main(String[] args) {
        System.setOut(new PrintStream(OutputStream.nullOutputStream()));
        int code;
        try {
            code = run(args);
        } catch (IOException bad) {
            System.err.println("skipprint: " + bad.getMessage());
            code = ERROR;
        } catch (RuntimeException | OutOfMemoryError bad) {
            System.err.println("skipprint: " + bad);
            code = ERROR;
        }
        OUT.flush();
        System.exit(code);
    }

    private static int run(String[] a) throws IOException {
        if (a.length == 2 && a[0].equals("info")) return info(new File(a[1]));
        if (a.length < 2 || !a[0].equals("match")) throw new IOException("nothing to do\n\n" + USAGE);
        String file = a[1], show = null, ffmpeg = "ffmpeg";
        int track = 0;
        boolean json = false;
        List<Fingerprint> prints = new ArrayList<>();
        for (int i = 2; i < a.length; i++) {
            if (a[i].equals("--json")) { json = true; continue; }
            if (i + 1 >= a.length) throw new IOException("unknown or incomplete option " + a[i] + "\n\n" + USAGE);
            String value = a[i + 1];
            switch (a[i++]) {
                case "--show": show = value; break;
                case "--tfc": prints.add(load(new File(value))); break;
                case "--ffmpeg": ffmpeg = value; break;
                case "--audio":
                    if (!value.matches("[0-9]{1,3}")) throw new IOException("--audio needs a track number");
                    track = Integer.parseInt(value);
                    break;
                default: throw new IOException("unknown option " + a[i - 1] + "\n\n" + USAGE);
            }
        }
        if ((show == null) == prints.isEmpty()) throw new IOException("give either --show or --tfc");
        if (file.equals("-")) file = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)).readLine();
        if (file == null || !new File(file).isFile()) throw new IOException("no such file: " + file);

        if (show != null) prints = OpeningFinder.fingerprints(show, new Published());
        if (prints.isEmpty()) return notFound("no fingerprint is published for " + show, json);
        List<Segment> found;
        try (FfmpegSound sound = new FfmpegSound(ffmpeg, new File(file), track, OpeningFinder.secondsNeeded(prints))) {
            found = OpeningFinder.find(sound, prints);
        }
        if (found.isEmpty()) return notFound(String.format(Locale.ROOT, "the song does not start in the first %.0f seconds", OpeningFinder.SEARCH_SECONDS), json);
        print(found.get(0), json);
        return FOUND;
    }

    private static Fingerprint load(File f) throws IOException {
        if (!f.isFile()) throw new IOException("no such file: " + f);
        Fingerprint p = f.length() > OpeningFinder.MAX_FILE_BYTES ? null
                : Fingerprint.read(f.getName().replaceFirst("[.]tfc$", ""), Files.readAllBytes(f.toPath()));
        if (p == null) throw new IOException("not a valid fingerprint file: " + f);
        return p;
    }

    private static int notFound(String why, boolean json) {
        OUT.println(json ? "{\"found\":false,\"reason\":" + quote(why) + "}" : "Not found: " + why + ".");
        return NOT_FOUND;
    }

    private static void print(Segment s, boolean json) {
        if (json) {
            OUT.printf(Locale.ROOT, "{\"found\":true,\"type\":%s,\"song\":{\"start\":%.3f,\"end\":%.3f},\"skip\":{\"start\":%.3f,\"end\":%.3f},"
                            + "\"trim\":%.1f,\"strength\":%.3f,\"windows\":{\"good\":%d,\"total\":%d},\"speed\":%.5f,\"fingerprint\":%s}%n",
                    quote(s.type), s.songStart, s.songEnd, s.skipStart, s.skipEnd, OpeningFinder.TRIM_SECONDS, s.strength,
                    s.goodWindows, s.windows, s.speed, quote(s.fingerprint));
            return;
        }
        OUT.printf(Locale.ROOT, "Opening song   %s to %s  (%.2f s to %.2f s)%n", clock(s.songStart), clock(s.songEnd), s.songStart, s.songEnd);
        OUT.printf(Locale.ROOT, "Skip           %s to %s  (%.2f s to %.2f s)%n", clock(s.skipStart), clock(s.skipEnd), s.skipStart, s.skipEnd);
        OUT.printf(Locale.ROOT, "               The %.0f s safety trim is applied%s.%n", OpeningFinder.TRIM_SECONDS,
                s.skipStart == 0 ? " at the end only: this song starts with the file" : " at both ends");
        OUT.printf(Locale.ROOT, "Match strength %.2f of 1.00 (%d of %d song windows match, speed %.5f)%n", s.strength, s.goodWindows, s.windows, s.speed);
        OUT.println("Fingerprint    " + s.fingerprint);
    }

    private static int info(File f) throws IOException {
        load(f); // the app's reader checks every size before anything is printed
        byte[] b = Files.readAllBytes(f.toPath());
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(b));
        in.readInt();
        int version = in.readUnsignedByte(), flags = in.readUnsignedByte(), bands = in.readUnsignedByte(), hop = in.readUnsignedShort();
        int stride = in.readUnsignedByte(), bits = in.readUnsignedByte();
        int lead = in.readInt(), trail = in.readInt(), len0 = in.readInt(), len1 = in.readInt();
        double sr = OpeningFinder.SAMPLE_RATE;
        OUT.printf(Locale.ROOT, "File             %s, %d bytes%n", f.getName(), b.length);
        OUT.printf(Locale.ROOT, "Format           TFC1, version %d%n", version);
        OUT.printf(Locale.ROOT, "Flags            %d (own data for the second speed: %s, compressed: %s)%n", flags, yes(flags & 1), yes(flags & 2));
        OUT.printf(Locale.ROOT, "Values           %d bands, a frame every %d samples (%.0f ms), stride %d, %d bits%n", bands, hop, 1000 * hop / sr, stride, bits);
        OUT.printf(Locale.ROOT, "Song             %.3f s (%d samples at 8000 Hz)%n", len0 / sr, len0);
        OUT.printf(Locale.ROOT, "Silence removed  %.3f s before, %.3f s after%n", lead / sr, trail / sr);
        OUT.printf(Locale.ROOT, "Second speed     %.3f s (%d samples)%n", len1 / sr, len1);
        for (int k = 0; k <= (flags & 1); k++) {
            int frames = in.readInt();
            float step = in.readFloat();
            int raw = in.readInt(), packed = in.readInt();
            in.skipBytes(packed);
            OUT.printf(Locale.ROOT, "Data block %d     %d frames, step %.6f, %d bytes packed into %d%n", k, frames, step, raw, packed);
        }
        return FOUND;
    }

    private static String yes(int bit) { return bit != 0 ? "yes" : "no"; }

    private static String clock(double s) {
        long tenths = Math.round(s * 10);
        return String.format(Locale.ROOT, "%d:%02d.%d", tenths / 600, tenths / 10 % 60, tenths % 10);
    }

    private static String quote(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
            else b.append(c);
        }
        return b.append('"').toString();
    }
}
