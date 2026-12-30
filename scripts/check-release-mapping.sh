#!/usr/bin/env bash
# Check the mapping shipped to Play, including compatibility with already queued sync work.
set -euo pipefail
unzip -p "$1" BUNDLE-METADATA/com.android.tools.build.obfuscation/proguard.map |
  awk '
    /^com[.]workoutrec[.]/ && $2 == "->" && $1 ":" != $3 { renamed++ }
    $1 == "com.workoutrec.sync.SyncWorker" && $1 ":" == $3 { worker = 1 }
    END {
      if (!renamed) print "No obfuscated Workout Rec classes found in the bundle"
      if (!worker) print "SyncWorker must keep its persisted class name"
      exit (!renamed || !worker)
    }'
