#!/usr/bin/env bash
#MISE description="Build the Android browser and check workspace compatibility and lint"
set -euo pipefail
version_args=()
if [[ "$(git rev-parse --is-shallow-repository)" == false ]]; then
    version=$(python3 .config/mise/tasks/version/_default.py)
    version_args+=("-PcrestVersion=$version")
fi
cd CrestAndroid
exec ./gradlew "${version_args[@]}" --no-daemon --max-workers=2 :app:testDebugUnitTest :app:lintDebug :app:assembleLocal
