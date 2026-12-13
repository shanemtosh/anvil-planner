#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
export TZ=UTC
mkdir -p build
bash build.sh test | tee build/checks.log
grep -Fq 'ANVIL PLANNER: ALL CHECKS PASSED' build/checks.log
version=$(python3 -c 'import json; print(json.load(open("main/resources/fabric.mod.json"))["version"])')
cd dist
jar="anvil-planner-${version}+26.4.jar"
sha256sum "$jar" > SHA256SUMS
if [[ $version = 2.1.0 ]]; then
    echo "198474a52e42ebaefc795ad009b878f8674eed580c0c3be26a7a0de50bac4e59  $jar" | sha256sum -c -
fi
