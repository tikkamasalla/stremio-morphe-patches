# Theme fingerprints

Data files for Stremio Morphe patches and universal skip-detection clients. This branch holds compact fingerprints of TV opening and ending themes.

The files contain coarse band-energy features only. They hold no audio and cannot be played back.

## Layout

- Openings / Intros: `tfc/<last two digits of the IMDb number>/<IMDb id>-<n>.tfc`
- Endings / Outros: `tfc-ed/<last two digits of the IMDb number>/<IMDb id>-<n>.tfc`

Example: the second opening fingerprint of `tt0903747` is `tfc/47/tt0903747-1.tfc`. A show has one file per theme version, numbered from `0`. Each file is at most 25,600 bytes.

## index.json and index-ed.json

    {"v": 1, "shows": {"tt0903747": 3, ...}, "anime": ["tt...", ...]}

- `v`: format version, `1`.
- `shows`: IMDb id to the number of files for that show (`<IMDb id>-0.tfc` up to `<IMDb id>-(n-1).tfc`).
- `anime`: IMDb ids of the shows in the list treated as animated (anime and cartoons).
- `index.json` indexes openings under `tfc/`; `index-ed.json` indexes endings under `tfc-ed/`.
