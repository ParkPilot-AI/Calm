#!/usr/bin/env bash
# Turns any clip into a true seamless loop: its end is crossfaded into its own beginning, so the
# last frame flows into the first. Output is 8-bit 4K HEVC, the Shield Pro's strongest format.
#
#   tools/make_loop.sh input.mov output.mp4 [crossfade seconds, default 2] [bitrate, default 18M]
#
# Then upload the result, and set "seamless": true for that scene in scenes.json.
set -euo pipefail
in=$1 out=$2 fade=${3:-2} rate=${4:-18M}
read -r fps < <(ffprobe -v error -select_streams v:0 -show_entries stream=r_frame_rate -of csv=p=0 "$in")
length=$(ffprobe -v error -show_entries format=duration -of csv=p=0 "$in")
offset=$(python3 -c "import sys; d,f=map(float,sys.argv[1:]); assert d>3*f,'clip is too short for that crossfade'; print(d-2*f)" "$length" "$fade")

ffmpeg -hide_banner -y -i "$in" -filter_complex "
  [0:v]fps=$fps,scale=3840:2160:force_original_aspect_ratio=increase,crop=3840:2160,format=yuv420p,split[a][b];
  [a]trim=start=$fade,setpts=PTS-STARTPTS[body];
  [b]trim=end=$fade,setpts=PTS-STARTPTS[head];
  [body][head]xfade=transition=fade:duration=$fade:offset=$offset[v]" \
  -map "[v]" -an -c:v libx265 -preset "${PRESET:-slow}" -b:v "$rate" -tag:v hvc1 -movflags +faststart "$out"
