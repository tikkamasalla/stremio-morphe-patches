# SkipPrint

SkipPrint: an open list of TV theme-song fingerprints, and the code to find and skip openings with them in any player.

This folder holds a small library and a command-line tool. Both are compiled from the same source files the Stremio app uses, so they give the app's answers. The list has fingerprints for more than 4,000 shows. The file format is described in [SKIPPRINT_FORMAT.md](../../docs/SKIPPRINT_FORMAT.md), and a script for the mpv player is in [`tools/mpv`](../mpv/README.md).

## Build

You need a JDK, version 17 or newer. To run the tool you also need [ffmpeg](https://ffmpeg.org).

    tools/skipprint/build.sh        Linux, macOS
    tools\skipprint\build.bat       Windows

This makes `tools/skipprint/build/skipprint.jar`. Start it with `skipprint` or `skipprint.bat` in this folder.

## Find an opening

    skipprint match "Travelers S01E02.mkv" --show tt5651844

    Opening song   2:03.3 to 2:20.1  (123.26 s to 140.12 s)
    Skip           2:05.3 to 2:18.1  (125.26 s to 138.12 s)
                   The 2 s safety trim is applied at both ends.
    Match strength 0.91 of 1.00 (4 of 4 song windows match, speed 1.00000)
    Fingerprint    tt5651844-0

- `--show` takes the show's IMDb id and downloads its fingerprints from this repository. `--tfc <file>` uses a local file instead and can be repeated.
- `--json` prints one JSON object with the same values.
- `--audio <n>` picks another audio track, `--ffmpeg <path>` another ffmpeg.
- A video file of `-` reads the file name from standard input in UTF-8. Use it from scripts on Windows, where Java can lose foreign letters on the command line.
- Exit code: 0 opening found, 1 not found, 2 error.

The skip starts 2 seconds into the song and ends 2 seconds before its end, so a small error never cuts into the story. A song that starts with the file is skipped from second 0.

`skipprint info <file.tfc>` prints what a fingerprint file holds.

## What to expect

- Only the first 6 minutes are searched.
- The song has to be one of the published versions. A show that changes its song may have a fingerprint for some seasons only.
- The start and end are those of the fingerprinted song. If the fingerprint holds a second of sound before the song, the start is that much early.
- A search takes a few seconds, longest when the song is not there.

## Use it as a library

`io.skipprint.core.OpeningFinder` is the only class to call. It opens no files, uses no network and starts no programs. You pass in the sound and the fingerprints:

```java
OpeningFinder.Store store = path -> download(path);   // "tfc/44/tt5651844-0.tfc", null when it does not exist
List<OpeningFinder.Fingerprint> prints = OpeningFinder.fingerprints("tt5651844", store);

OpeningFinder.Sound sound = samples -> decoder.fill(samples);   // 8000 Hz mono from second 0, -1 at the end
for (OpeningFinder.Segment s : OpeningFinder.find(sound, prints)) {
    player.addSkip(s.type, s.skipStart, s.skipEnd);
}
```

Sound is read in slices of 16 seconds, and only as far as needed. The library is every file in `sources.txt` except those under `io/skipprint/cli`. The `standin` folder replaces two things that exist only on Android: thread priorities and the app's native speed-up.
