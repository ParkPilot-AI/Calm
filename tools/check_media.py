#!/usr/bin/env python3
"""Checks that every link in aquarium.json is reachable, seekable and in a format the Shield can decode.

Also prints the loudness of each recording, which is what the "gain" values are based on.
"""
import json
import re
import subprocess
import sys
import time
import urllib.request
from pathlib import Path

AGENT = "Calm-link-check/1.0 (https://github.com/ParkPilot-AI/Calm)"
PAUSE_SECONDS = 20  # each check makes several requests; be a polite guest
SHIELD_VIDEO = {"hevc", "h264", "vp9", "vp8"}
catalogue = json.loads((Path(__file__).parent.parent / "app/src/main/assets/aquarium.json").read_text())


def inspect(url):
    request = urllib.request.Request(url, headers={"User-Agent": AGENT, "Range": "bytes=0-0"})
    with urllib.request.urlopen(request, timeout=30) as response:
        size = int((response.headers.get("Content-Range") or "/0").rsplit("/", 1)[1])
        assert response.status == 206 and size > 0, "server does not support range requests"
    probe = subprocess.run(
        ["ffprobe", "-v", "error", "-user_agent", AGENT, "-of", "json", "-show_entries",
         "format=duration:stream=codec_type,codec_name,width,height,pix_fmt,color_transfer,avg_frame_rate", url],
        capture_output=True, text=True, timeout=120, check=True)
    info = json.loads(probe.stdout)
    return size, float(info["format"].get("duration", 0)), info["streams"]


def check_film(film):
    size, duration, streams = inspect(film["video"])
    video = next(s for s in streams if s["codec_type"] == "video")
    print(f"{'Film':<26}{video['codec_name']:<6}{video['width']}x{video['height']} {video['pix_fmt']} "
          f"{video['avg_frame_rate']} fps {duration:6.1f} s {size / 1e6:6.1f} MB {size * 8 / duration / 1e6:5.1f} Mbps")
    assert video["codec_name"] in SHIELD_VIDEO, "no hardware decoder on the Shield"
    assert video["codec_name"] == "hevc" or video["pix_fmt"] == "yuv420p", "10-bit is safe only as HEVC on the Shield"
    assert video["width"] >= 3840, "not UHD"
    assert video["avg_frame_rate"] == f"{film['fps']}/1", "fps is wrong"
    assert abs(duration * 1000 - film["durationMs"]) < 100, "durationMs is wrong"


def check_track(track):
    size, duration, streams = inspect(track["audio"])
    audio = next(s for s in streams if s["codec_type"] == "audio")
    meter = subprocess.run(
        ["ffmpeg", "-hide_banner", "-user_agent", AGENT, "-i", track["audio"], "-af", "ebur128=peak=true", "-f", "null", "-"],
        capture_output=True, text=True, timeout=180, check=True).stderr.rsplit("Summary:", 1)[1]
    loudness = re.search(r"I:\s+(\S+) LUFS", meter)[1]
    peak = re.search(r"Peak:\s+(\S+) dBFS", meter)[1]
    print(f"{track['audio'].rsplit('.', 2)[-2][-24:]:<26}{audio['codec_name']:<8}{duration:6.1f} s {size / 1e6:6.1f} MB "
          f"{loudness} LUFS, peak {peak} dB, gain {track['gain']}")


failed = False
jobs = [(check_film, catalogue["film"], "film")]
jobs += [(check_track, t, t["audio"]) for t in catalogue["water"] + catalogue["whales"]]
for check, item, name in jobs:
    try:
        check(item)
    except Exception as error:
        failed = True
        print(f"::error::{name}: {error}")
    time.sleep(PAUSE_SECONDS)
sys.exit(failed)
