#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
# Run ./mvnw -B -ntp clean verify first. One fresh JVM per mode and arena; rows go to asset-proxy-stats.csv.
calls="${1:-1000000}"
for arena in combat training; do
  for mode in eager virtual eager,protection eager,logging virtual,protection,logging; do
    java -Djava.awt.headless=true -Xmx1g -cp game-client/target/game-client.jar \
      lt.ktu.paskutinisatsiskaitymas.client.AssetProxyBenchmark --mode="$mode" --arena="$arena" --calls="$calls"
  done
done
