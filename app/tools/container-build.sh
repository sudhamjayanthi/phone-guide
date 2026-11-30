#!/bin/sh
set -eu

# Build in a writable copy so a Linux host UID never needs to own SDK/image files.
work=$(mktemp -d /tmp/phone-guide.XXXXXX)
trap 'rm -rf "$work"' EXIT
cp -R /opt/project/. "$work/"
cd "$work"
sh ./gradlew --no-daemon "$@"
mkdir -p /output/apk /output/reports /output/test-results
cp -R build/outputs/apk/. /output/apk/
if [ -d build/reports/tests ]; then cp -R build/reports/tests/. /output/reports/; fi
if [ -d build/test-results ]; then cp -R build/test-results/. /output/test-results/; fi
