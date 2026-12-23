# SkipPrint fingerprint format (.tfc, version 1)

SkipPrint: an open list of TV theme-song fingerprints, and the code to find and skip openings with them in any player.

A `.tfc` file describes one theme song well enough to find it in an episode's sound. This page is enough to write a reader, a writer and a matcher. The reference code is `ThemeCompact`, `ThemeCoarse`, `FrameSummaries`, `OneAheadThemeMatcher` and `ThemeLive` in `extensions/extension/src/main/java/app/tikkamasalla/stremio/oneahead/`. A ready-made tool is in [`tools/skipprint`](../tools/skipprint/README.md).

## Where the files are

    https://raw.githubusercontent.com/tikkamasalla/stremio-morphe-patches/fingerprints/tfc/<dd>/<id>-<n>.tfc

`<id>` is the show's IMDb id, `<dd>` its last two digits, `<n>` the song version, counted from 0 without a gap. Example: `tfc/47/tt0903747-1.tfc`. The first `n` that answers 404 ends the list. `index.json` on the same branch lists every show with its number of files. A file is at most 25,600 bytes. The files are cut from episodes.

## File layout

All numbers are big-endian. `i32` is a signed 32-bit integer, `f32` an IEEE 754 float.

| Offset | Type | Field | Meaning |
|---:|---|---|---|
| 0 | 4 bytes | magic | `TFC1` (54 46 43 31) |
| 4 | u8 | version | 1 |
| 5 | u8 | flags | bit 0: a second data block for the second speed follows. Bit 1: the data is compressed |
| 6 | u8 | bands | 12 |
| 7 | u16 | hop | 160 samples between frames |
| 9 | u8 | stride | 1 to 8: every how many frames one is stored |
| 10 | u8 | bits | 2 to 8: bits per value |
| 11 | i32 | lead | samples of silence cut off before the song |
| 15 | i32 | trail | samples of silence cut off after the song |
| 19 | i32 | length | the song in samples at 8000 Hz, silence not counted |
| 23 | i32 | length 2 | the same at the second speed: `floor(length * 0.95904)` |
| 27 | block | data | the song's values |
| | block | data 2 | only with flag bit 0: the values at the second speed |

Each block:

| Type | Field | Meaning |
|---|---|---|
| i32 | frames | `T = 1 + floor((length - 512) / 160)`, or 1 for a song under 512 samples |
| f32 | step | size of one quantization step |
| i32 | raw size | `ceil(rows * 12 * bits / 8)` bytes |
| i32 | packed size | bytes that follow |
| bytes | payload | raw deflate data (RFC 1951, no zlib header) with flag bit 1, else the raw bytes |

The file ends after the last block. The usual file has flags 2, stride 1 and 3 bits. Refuse a file when a field is out of range, a size does not follow from the formulas above, a length is over 4,800,000 samples (600 s), or bytes are left over.

## Reading the values

1. Inflate the payload. Read it as one bit stream, highest bit of each byte first, `bits` bits per value: 12 values (lowest band first) for row 0, then row 1 and so on.
2. Row `i` belongs to frame `min(i * stride, T - 1)`. There are `ceil((T - 1) / stride) + 1` rows.
3. A code `q` is the value `(q - 2^(bits - 1)) * step`. With 3 bits the codes 1 to 7 stand for -3 to 3 steps. Code 0 is not used.
4. With a stride over 1, fill the frames between two rows by linear interpolation, band by band.
5. In every frame, subtract the mean of its 12 values.

Frame `t` describes samples `160 t` to `160 t + 511`: 64 ms of sound every 20 ms.

**Second speed.** Many episodes play 4% fast: film material shown at 25 instead of 23.976 frames per second. The song is then shorter by the factor `s = 0.95904` and higher in pitch. Without a stored second block, derive its values from the first:

- It has `T2` frames, computed from length 2.
- Frame `g` reads the song at frame position `((160 g + 256) / s - 256) / 160`, limited to 0 to `T - 1`, interpolated between the two frames around it.
- Band `b` reads band position `b + ln(s) / ln(r)`, limited to 0 to 11, interpolated in the same way. `r = (1500 / 80)^(1/24)` is the band ratio from the next section.
- Subtract each frame's mean again.

The same step with `s = 1 / 0.95904` gives a song that is 4% slower than the fingerprint.

## Computing the values from sound

1. Decode the song to 8000 Hz mono, samples from -1 to 1. Cut the silence off both ends: everything before the first and after the last sample whose size is above 10^(-50/20). The counts are `lead` and `trail`.
2. **Band limit.** Subtract the mean. Pad with zeros to the next power of two, transform, set all frequencies below 80 Hz and above 1500 Hz to zero, transform back.
3. **Even out the loudness.** For each sample `i`, `env[i]` is the root mean square of samples `i - 4000` to `i + 3999` (as far as they exist). Divide the sample by `env[i] + 0.2 * (median of env + 1e-9)`.
4. **Frames.** Multiply 512 samples by a Hann window `0.5 - 0.5 cos(2 pi j / 511)` and take the power spectrum `|X[k]|^2` of an unscaled 512-point transform. Missing samples at the end count as 0.
5. **Bands.** 25 edges `e[i] = 80 * r^i` with `r = (1500 / 80)^(1/24)`. Band `b` is a triangle over frequency: 0 at `e[b]`, 1 at `e[b+1]`, 0 at `e[b+2]`. Its energy is the sum of the power spectrum times the triangle.
6. The value is `ln(energy + 0.001)` minus the mean of the frame's 12 logarithms. Loudness is gone after this step.
7. **Quantize.** Take the size of all stored values, sort them, pick the one at index `floor(0.995 * (count - 1))`. `step` is that value divided by `2^(bits - 1) - 0.5`. The code is `round(value / step)`, limited to plus or minus `2^(bits - 1) - 1`, plus `2^(bits - 1)`.
8. Pack and deflate. If the file is over 25,600 bytes, go down to 2 bits, then raise the stride by one with 3 and then 2 bits, until it fits.

## Finding the song in an episode

For the episode's sound (8000 Hz mono) do steps 4 to 6 only. Steps 2 and 3 are not needed there. Then, on both sides, subtract from each band its mean over all frames.

The score of two aligned stretches is `sum(a * b) / sqrt(sum(a * a) * sum(b * b))` over all their frames and bands: 1 for identical sound, about 0 for unrelated sound.

1. **Locate.** Slide the first 24 s of the song over the episode. A place counts when its score is at least 0.20, 6 standard deviations above the median of all places, and 4 above the best place more than 4 s away. To be quicker the app also tries the first 10 s: that needs a score of 0.50 and 2.5 times the mean, and the 24 s must confirm it. Try the song as stored, at the second speed, and 4% slower.
2. **Verify.** Move the place by up to 2 frames to the best score of the whole song. Then score every 10 s window of the song, one every 2 s. The song is **found** when the whole song scores at least 0.12, the median window at least 0.25 and one window above 0.65. It is also found when the whole song and the median window both reach 0.35 over at least 10 windows. If neither holds, another speed is taken when the whole song scores 0.10 better there.
3. **Trust.** Keep only the unbroken run of windows that score at least 0.30 and at least 0.90 of the run's usual score, judged at its edges. Fewer than 3 windows: not found.
4. **End.** The opening ends with the song's last sample. It ends earlier where 2 s stretches stop matching (below 0.30 or below 0.75 of the median stretch).
5. **Trim.** Skip from 2 s after the start to 2 s before the end. The trim keeps a small error from cutting into the story. A song that starts within 1.5 s of the start of the file is skipped from second 0.

## Limits

- The search covers the first 360 s of an episode. A song that starts later is not found.
- A song of 15 to 20 s is located over 15 s instead of 20 s of overlap. A song under 15 s is not matched.
- A show with a new song each season needs a file for each. Only published versions are found.
- A version of the song that is sung, cut or mixed very differently does not match.
- Files cover the song, not the whole opening. A spoken title before or after it is not included.

## What it is not

- **Not a hash.** Two files of the same song differ, and equal bytes mean nothing. Compare the values with the score above.
- **Not sound.** It cannot be played back. A file has no phase and no waveform, nothing above 1500 Hz, no loudness, and only 12 wide, overlapping bands with 7 levels each. The best reconstruction is a steady noise with the song's rhythm: no melody, voices or instruments.
- **Not proof of which show is playing.** Shows can share a song.
