#!/bin/sh
set -eu
cd "$(dirname "$0")/.."

output="${1:-docs/benchmarks/animation-flyweight/raw/runs.csv}"
if [ -e "$output" ]; then
  printf '%s\n' "Output already exists. Supply a new CSV path for this campaign." >&2
  exit 2
fi
mkdir -p "$(dirname "$output")"
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
replay="$scratch/ordinary.jsonl"
server_cp=game-server/target/test-classes:game-server/target/game-server.jar
client_cp=game-client/target/test-classes:game-client/target/game-client.jar
benchmark=lt.ktu.paskutinisatsiskaitymas.client.AnimationFlyweightBenchmark
java_bin="${JAVA_HOME:+$JAVA_HOME/bin/}java"

"$java_bin" -cp "$server_cp" lt.ktu.paskutinisatsiskaitymas.server.AnimationBenchmarkReplay "$replay"
revision=$(git rev-parse HEAD)
# Fingerprint source and resources independently of uncommitted report output.
source_sha=$(
  find game-client/src game-server/src game-protocol/src game-domain/src game-application/src config \
    -type f ! -name '.DS_Store' -print | LC_ALL=C sort | while IFS= read -r path; do
      shasum -a 256 "$path"
    done | shasum -a 256 | cut -d ' ' -f 1
)
replay_sha=$(shasum -a 256 "$replay" | cut -d ' ' -f 1)
run_client() {
  "$java_bin" -Djava.awt.headless=true -Dgame.assets.proxy=eager -Xms256m -Xmx256m -XX:+UseSerialGC \
    -cp "$client_cp" "$benchmark" "$@"
}

run_client verify "$replay"
for scenario in ordinary stress; do
  for run in 1 2 3 4 5 6; do
    if [ "$((run % 2))" -eq 1 ]; then
      modes="without with"
    else
      modes="with without"
    fi
    for mode in $modes; do
      printf '%s\n' "Measuring $scenario $mode, run $run of 6"
      run_client "$scenario" "$replay" "$mode" "$run" "$scratch/runs.csv" "$revision" "$source_sha" "$replay_sha"
    done
  done
done
mv "$scratch/runs.csv" "$output"
printf '%s\n' "Saved $output"
