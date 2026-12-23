# SkipPrint for mpv

`skipprint.lua` marks a show's opening with two chapters, `Opening` and `Episode`, and skips it once per file when playback reaches it. Seek back into the opening to watch it.

You need the [skipprint tool](../skipprint/README.md) (built), Java 17 or newer and ffmpeg. The title lookup also uses `curl`, which Windows 10, macOS and most Linux systems have.

    mpv --script=tools/mpv/skipprint.lua "Travelers S01E02.mkv"

To load it every time, copy the script to mpv's `scripts` folder and set the path of the jar in `script-opts/skipprint.conf`:

    jar=/path/to/tools/skipprint/build/skipprint.jar

## Which show is it?

The script needs the show's IMDb id. It takes the first of these:

1. The option `show`.
2. An id in the file name or folder name, such as `Travelers {tt5651844}`.
3. The title in the file or folder name, looked up at [TVmaze](https://www.tvmaze.com/api). This works only for names with an episode number (`S01E02`, `1x02`, `Ep02`, ` - 02`).

A lookup can pick another show with the same name. The song then does not match and nothing is marked. Put the id in the folder name to fix it.

## Options

Set them in `script-opts/skipprint.conf`, or on the command line with the prefix `skipprint-`, such as `--script-opts=skipprint-mode=mark`.

| Option | Default | Meaning |
|---|---|---|
| `mode` | `skip` | `skip` marks and skips, `mark` only marks |
| `show` | empty | IMDb id of the show |
| `lookup` | `yes` | `no` turns the title lookup off |
| `jar` | empty | path of `skipprint.jar`; empty means `../skipprint/build/skipprint.jar` next to the script |
| `java`, `ffmpeg`, `curl` | same name | program paths |

## Network use

Only two addresses are contacted: `raw.githubusercontent.com` for the fingerprints (the request holds the show's id) and `api.tvmaze.com` for the title lookup (the request holds the title). Files played from the internet are left alone.
