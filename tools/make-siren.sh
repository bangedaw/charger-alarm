#!/usr/bin/env bash
# Membuat sirene bawaan. Frekuensinya naik turun 1600-3200 Hz, rentang yang keras di speaker HP.
# Durasinya kelipatan utuh gelombang, jadi sambungannya mulus saat diulang.
set -euo pipefail
cd "$(dirname "$0")/.."
ffmpeg -y -loglevel error -f lavfi \
  -i "aevalsrc='0.95*tanh(3*sin(2*PI*2400*t-400*cos(2*PI*2*t)))':s=44100:d=2" \
  -ac 1 -c:a libvorbis -q:a 5 app/src/main/res/raw/siren.ogg
