package io.skipprint.cli;

import java.io.BufferedInputStream;
import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Locale;

import io.skipprint.core.OpeningFinder;

/** The beginning of a local file as 8000 Hz mono sound, decoded by the ffmpeg program. */
final class FfmpegSound implements OpeningFinder.Sound, Closeable {
    private final Process ffmpeg;
    private final InputStream in;
    private final int track;
    private boolean any;

    /**
     * Sample 0 is second 0 of the file's clock: a track that starts late or has a hole gets silence there, so sample
     * number / 8000 is always the playing time.
     */
    FfmpegSound(String program, File file, int track, double seconds) throws IOException {
        this.track = track;
        ProcessBuilder pb = new ProcessBuilder(List.of(program, "-v", "error", "-nostdin",
                "-t", String.format(Locale.ROOT, "%.1f", seconds), "-i", file.getAbsolutePath(), "-map", "0:a:" + track,
                "-af", "aresample=" + OpeningFinder.SAMPLE_RATE + ":async=1:first_pts=0", "-ac", "1", "-f", "f32le", "pipe:1"));
        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
        try {
            ffmpeg = pb.start();
        } catch (IOException missing) {
            throw new IOException("cannot run " + program + ": install ffmpeg or give its path with --ffmpeg");
        }
        in = new BufferedInputStream(ffmpeg.getInputStream(), 1 << 16);
    }

    @Override public int read(float[] dst) throws IOException {
        byte[] b = in.readNBytes(4 * dst.length);
        int n = b.length / 4;
        if (n > 0) {
            ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(dst, 0, n);
            any = true;
            return n;
        }
        int code;
        try {
            code = ffmpeg.waitFor();
        } catch (InterruptedException stopped) {
            throw new IOException("stopped");
        }
        if (code != 0 || !any) throw new IOException("ffmpeg could not read audio track " + track + " of this file");
        return -1;
    }

    /** Ends ffmpeg at once: the answer often comes before the end of the sound. */
    @Override public void close() {
        ffmpeg.destroyForcibly();
    }
}
