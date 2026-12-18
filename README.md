# Theme fingerprints

Data files for Stremio Morphe patches. This branch holds compact fingerprints of TV theme songs. The patches use them to find the opening of an episode.

The files contain coarse band-energy features only. They hold no audio and cannot be played back.

## Layout

    tfc/<last two digits of the IMDb number>/<IMDb id>-<n>.tfc

Example: the second fingerprint of tt0903747 is tfc/47/tt0903747-1.tfc. A show has one file per theme version, numbered from 0. Each file is at most 25,600 bytes.

## index.json

    {"v": 1, "shows": {"tt0903747": 3, ...}, "anime": ["tt...", ...]}

- v: format version, 1.
- shows: IMDb id to the number of files for that show. The files are <IMDb id>-0.tfc up to <IMDb id>-(n-1).tfc.
- anime: IMDb ids of the shows in the list that the patches treat as animated (anime and cartoons).
