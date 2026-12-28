#!/usr/bin/env python3
"""Checks that every link in scenes.json is reachable, seekable and in a format the Shield can decode."""
import json
import subprocess
import sys
import time
import urllib.request
from pathlib import Path

AGENT = "Calm-link-check/1.0 (https://github.com/ParkPilot-AI/Calm)"
PAUSE_SECONDS = 20  # each check makes several requests; be a polite guest
SHIELD_VIDEO = {"hevc", "h264", "vp9", "vp8"}
catalogue = Path(__file__).parent.parent / "app/src/main/assets/scenes.json"


def inspect(url):
    request = urllib.request.Request(url, headers={"User-Agent": AGENT, "Range": "bytes=0-0"})
    with urllib.request.urlopen(request, timeout=30) as response:
        size = int((response.headers.get("Content-Range") or "/0").rsplit("/", 1)[1])
        assert response.status == 206 and size > 0, "server does not support range requests"
    probe = subprocess.run(
        ["ffprobe", "-v", "error", "-user_agent", AGENT, "-of", "json", "-show_entries",
         "format=duration,bit_rate:stream=codec_type,codec_name,width,height,pix_fmt,avg_frame_rate", url],
        capture_output=True, text=True, timeout=120, check=True)
    return size, json.loads(probe.stdout)


failed = False
for scene in json.loads(catalogue.read_text())["scenes"]:
    for kind in ("video", "audio"):
        try:
            size, info = inspect(scene[kind])
            stream = next(s for s in info["streams"] if s["codec_type"] == kind)
            duration = float(info["format"].get("duration", 0))
            line = f"{scene['id']:<13}{kind}  {stream['codec_name']:<9}{size / 1e6:7.1f} MB  {duration:6.1f} s"
            if kind == "video":
                line += f"  {stream['width']}x{stream['height']} {stream['pix_fmt']} {stream['avg_frame_rate']} fps"
                line += f"  {size * 8 / duration / 1e6:.1f} Mbps"
                assert stream["codec_name"] in SHIELD_VIDEO, f"{line}: no hardware decoder"
                assert abs(duration * 1000 - scene["videoDurationMs"]) < 500, f"{line}: videoDurationMs is wrong"
            print(line)
        except Exception as error:
            failed = True
            print(f"::error::{scene['id']} {kind}: {error}")
        time.sleep(PAUSE_SECONDS)
sys.exit(failed)
