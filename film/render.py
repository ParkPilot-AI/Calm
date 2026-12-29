#!/usr/bin/env python3
"""Edits the clips in film.json into one seamless 4K film.

    film/render.py SOURCES_FOLDER OUTPUT.mp4 [--draft]

Every source frame is kept and played at 25 fps, so nothing is dropped, doubled or blended:
30 fps clips run slightly slow and 60 fps clips in slow motion. Neighbouring clips dissolve into each
other, and the last dissolves into the first, so the film can repeat for ever without a seam.

The film is encoded in pieces (the middle of each clip, and each dissolve) that start on a keyframe and
are then joined without re-encoding. That needs far less memory than one 13-input 4K filter graph.
"""
import json
import subprocess
import sys
import tempfile
from pathlib import Path

here = Path(__file__).parent
film = json.loads((here / "film.json").read_text())
sources, output = Path(sys.argv[1]), Path(sys.argv[2])
draft = "--draft" in sys.argv
FPS, D = film["fps"], film["dissolveFrames"]

if draft:
    size, pixels = "960:540", "yuv420p"
    codec = ["-c:v", "libx264", "-preset", "fast", "-crf", "23", "-g", "50", "-flags", "+cgop"]
else:
    # 10-bit keeps dark water and slow dissolves free of banding, which OLED panels show up.
    size, pixels = "3840:2160", "yuv420p10le"
    codec = ["-c:v", "libx265", "-preset", "medium", "-crf", "17", "-tag:v", "hvc1", "-x265-params",
             "keyint=50:min-keyint=25:open-gop=0:vbv-maxrate=40000:vbv-bufsize=60000:"
             "colorprim=bt709:transfer=bt709:colormatrix=bt709:range=limited:log-level=error"]
color = ["-color_primaries", "bt709", "-color_trc", "bt709", "-colorspace", "bt709", "-color_range", "tv"]


def run(*command):
    subprocess.run([str(c) for c in command], check=True)


def probe(path, entries, *extra):
    return subprocess.run(["ffprobe", "-v", "error", "-select_streams", "v:0", *extra, "-show_entries", entries,
                           "-of", "csv=p=0", str(path)], check=True, capture_output=True, text=True).stdout


def source(clip):
    return sources / f"{clip['id']}.mp4"


def look(start, end):
    return (f"trim=start_frame={start}:end_frame={end},setpts=PTS-STARTPTS,"
            f"scale={size}:flags=lanczos,setsar=1,format={pixels}")


def encode(piece, inputs, graph, frames):
    args = [a for clip in inputs for a in ("-r", FPS, "-i", source(clip))]
    run("ffmpeg", "-v", "error", "-y", *args, "-filter_complex", graph, "-map", "[v]", "-an", "-r", FPS,
        *codec, *color, "-video_track_timescale", 12800, piece)
    got = int(probe(piece, "stream=nb_read_packets", "-count_packets").strip().strip(","))
    assert got == frames, f"{piece.name}: expected {frames} frames, got {got}"


clips = film["clips"]
for clip in clips:
    width, height, frames = probe(source(clip), "stream=width,height,nb_read_packets", "-count_packets").strip().split(",")[:3]
    clip["frames"] = int(frames)
    assert draft or (int(width), int(height)) == (3840, 2160), f"{clip['title']} is only {width}x{height}"
    assert clip["frames"] > 3 * D, f"{clip['title']} is too short"

with tempfile.TemporaryDirectory(dir=output.parent.resolve()) as folder:
    pieces, chapters, position = [], [], 0
    for i, clip in enumerate(clips):
        following = clips[(i + 1) % len(clips)]
        n = clip["frames"]
        # A chapter starts where its clip is fully in view. The first clip's opening frames are the exception
        # to running order: they come at the very end of the film, in the dissolve that closes the loop.
        chapters.append({"title": clip["title"], "startMs": position * 1000 // FPS})

        middle = Path(folder, f"{i:02}a.mp4")
        encode(middle, [clip], f"[0:v]{look(D, n - D)}[v]", n - 2 * D)
        dissolve = Path(folder, f"{i:02}b.mp4")
        # blend, not xfade: it works frame by frame, so the first and last steps are exact.
        encode(dissolve, [clip, following],
               f"[0:v]{look(n - D, n)}[a];[1:v]{look(0, D)}[b];"
               f"[a][b]blend=all_expr='A+(B-A)*(N+1)/{D + 1}':shortest=1[v]", D)
        pieces += [middle, dissolve]
        position += n - D
        print(f"{clip['title']}: done at {position / FPS:.0f} s", flush=True)

    playlist = Path(folder, "pieces.txt")
    playlist.write_text("".join(f"file '{p.name}'\n" for p in pieces))
    run("ffmpeg", "-v", "error", "-y", "-f", "concat", "-i", playlist, "-c", "copy",
        *(["-tag:v", "hvc1"] if not draft else []), "-movflags", "+faststart", output)

stamps = sorted(float(t.strip(",")) for t in probe(output, "packet=pts_time").split())
assert len(stamps) == position, f"expected {position} frames, got {len(stamps)}"
gaps = [b - a for a, b in zip(stamps, stamps[1:])]
assert max(gaps) < 1.5 / FPS and min(gaps) > 0.5 / FPS, "the joins are not frame-accurate"
Path(output.with_suffix(".json")).write_text(json.dumps(
    {"durationMs": round(position * 1000 / FPS), "fps": FPS, "chapters": chapters}, indent=2) + "\n")
print(f"{output.name}: {position} frames, {position / FPS:.1f} s, {output.stat().st_size / 1e6:.0f} MB")
