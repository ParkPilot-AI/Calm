#!/usr/bin/env python3
"""Points aquarium.json at 480p versions of the same clips, for emulator tests only.

The emulator has no 4K hardware decoder, and this keeps automated downloads from Commons small.
"""
import json
import re
from pathlib import Path

path = Path(__file__).parent.parent / "app/src/main/assets/aquarium.json"
data = json.loads(path.read_text())
for clip in data["clips"]:
    url = clip["video"]
    if "/transcoded/" in url:
        clip["video"] = url.replace(".2160p.", ".480p.")
    else:
        folder, name = re.fullmatch(r".*/commons/(\w/\w\w)/(.+)", url).groups()
        clip["video"] = f"https://upload.wikimedia.org/wikipedia/commons/transcoded/{folder}/{name}/{name}.480p.vp9.webm"
path.write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n")
