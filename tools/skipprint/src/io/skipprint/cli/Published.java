package io.skipprint.cli;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import io.skipprint.core.OpeningFinder;

/** Reads fingerprint files from this project's public fingerprints branch. */
final class Published implements OpeningFinder.Store {
    static final String BASE = "https://raw.githubusercontent.com/tikkamasalla/stremio-morphe-patches/fingerprints/";

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    @Override public byte[] get(String path) throws IOException {
        HttpRequest q = HttpRequest.newBuilder(URI.create(BASE + path)).timeout(Duration.ofSeconds(20)).header("User-Agent", "skipprint").build();
        IOException failed = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                HttpResponse<byte[]> r = http.send(q, HttpResponse.BodyHandlers.ofByteArray());
                if (r.statusCode() == 404) return null;
                if (r.statusCode() == 200) return r.body();
                failed = new IOException("HTTP " + r.statusCode());
            } catch (IOException bad) {
                failed = bad;
            } catch (InterruptedException stopped) {
                throw new IOException("stopped");
            }
        }
        throw new IOException("could not download " + BASE + path + " (" + failed + ")");
    }
}
