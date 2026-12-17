#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")"
python3 fetch.py
python3 clientdeps.py
mkdir -p dist
assemble() {
  local kind=$1 target=$2 cls cp='build/client/client.jar:build/*:build/compile/*'
  if [[ $kind = test ]]; then cp="$cp:$mod"; fi
  cls=$(mktemp -d build/classes.XXXXXXXX)
  javac --release 25 -proc:none -cp "$cp" -d "$cls" "$kind"/*.java
  jar --create --file "$target" --date=2026-12-08T10:00:00Z --no-manifest -C "$cls" . -C "$kind/resources" .
  rm -r "$cls"
}
mod=dist/anvil-planner-2.2.0-dev+26.4.jar
assemble main "$mod"
if [[ ${1:-} = test ]]; then
  temp=$(mktemp -d build/test.XXXXXXXX)
  trap 'rm -r "$temp"' EXIT
  mkdir "$temp/mods"
  cp "$mod" "$temp/mods/"
  assemble test "$temp/mods/test.jar"
  (cd "$temp" && java -Xmx1400m -XX:ActiveProcessorCount=3 -cp '../*' net.fabricmc.loader.impl.launch.knot.KnotServer nogui)
fi
