#!/usr/bin/env bash
# Build mods that live in this repository as sources and put their jars into the modpack layers
# (updates licenses.json in the working tree). Run before tools/assemble.py / prepare_release.py.
# Needs JDK 21. Usage: bash tools/build_source_mods.sh
set -euo pipefail
cd "$(dirname "$0")/.."

# --- Explosion Optimizer (server only)
(cd explosion-optimizer && bash ./gradlew build --no-daemon)
ver="$(grep '^mod_version=' explosion-optimizer/gradle.properties | cut -d= -f2 | tr -d '\r')"
jar="$(ls explosion-optimizer/build/libs/explosion-optimizer-neoforge-*-"$ver".jar)"
python tools/sync_built_mod.py \
  --jar "$jar" --side server --file-prefix explosion-optimizer-neoforge- \
  --mod-id explosionopt --name "Explosion Optimizer" \
  --version "$ver" --license "All Rights Reserved"
