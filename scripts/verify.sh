#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ -z "${JAVA_HOME:-}" && -x "$HOME/Android/jdk17/bin/java" ]]; then
    export JAVA_HOME="$HOME/Android/jdk17"
fi
if [[ -z "${ANDROID_HOME:-}" && -d "$HOME/Android/Sdk" ]]; then
    export ANDROID_HOME="$HOME/Android/Sdk"
fi
export ANDROID_USER_HOME="${ANDROID_USER_HOME:-$HOME/Android/ritm-build-home}"
python3 scripts/check-project.py
./gradlew --no-daemon :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:domainCoverage
