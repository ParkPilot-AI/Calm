#!/usr/bin/env bash
# Downloads the hand-picked clips in film.json from their Pexels pages, skipping any already here.
set -euo pipefail
folder=$1
mkdir -p "$folder"
for id in $(jq -r '.clips[].id' "$(dirname "$0")/film.json"); do
  [ -s "$folder/$id.mp4" ] && continue
  curl -sSfL --retry 2 -o "$folder/$id.part" "https://www.pexels.com/download/video/$id/"
  mv "$folder/$id.part" "$folder/$id.mp4"
  sleep 4
done
