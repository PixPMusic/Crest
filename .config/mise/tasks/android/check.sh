#!/usr/bin/env bash
#MISE description="Build the Android browser and check workspace compatibility and lint"
set -euo pipefail
cd CrestAndroid
exec ./gradlew --no-daemon --max-workers=2 :app:testDebugUnitTest :app:lintDebug :app:assembleLocal
