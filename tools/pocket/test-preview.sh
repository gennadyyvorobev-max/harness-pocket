#!/usr/bin/env bash
# Run only from a throwaway build environment, after a trusted human has reviewed the exact patch.
set -euo pipefail
out=${1:?Usage: test-preview.sh REVIEW-ROOT APPROVED-PATCH-SHA256}
approval=${2:?Missing human-approved SHA-256}
[[ "$approval" =~ ^[a-f0-9]{64}$ ]] || { echo "Invalid SHA-256"; exit 2; }
out=$(realpath -- "$out")
[[ -f "$out/review.json" && -f "$out/candidate.patch" ]]
actual=$(sha256sum "$out/candidate.patch")
[[ "${actual%% *}" == "$approval" ]] || { echo "The patch changed after review"; exit 2; }

# Reconstruct the source on the trusted side. Treat the previously extracted directory as untrusted.
repo=$(git rev-parse --show-toplevel)
mapfile -t refs < <(python -c 'import json,sys; d=json.load(open(sys.argv[1])); print(d["base"]); print(d["candidate"])' "$out/review.json")
[[ "${#refs[@]}" = 2 && "${refs[0]}" =~ ^[a-f0-9]{40,64}$ && "${refs[1]}" =~ ^[a-f0-9]{40,64}$ ]]
fresh=$(mktemp -d)
trap 'rm -rf -- "$fresh"' EXIT
python "$repo/tools/pocket/candidate.py" --repo "$repo" --base "${refs[0]}" --candidate "${refs[1]}" --out "$fresh/stage" > "$out/staged-build.json"
fresh_sha=$(sha256sum "$fresh/stage/candidate.patch")
[[ "${fresh_sha%% *}" == "$approval" ]] || { echo "The Git revision does not match the reviewed patch"; exit 2; }
[[ ! -v DSH_KEYSTORE && ! -v DSH_KEYSTORE_PASSWORD && ! -v DSH_KEY_PASSWORD ]] || {
    echo "Do not build untrusted changes in an environment with release signing credentials."; exit 2;
}
cd "$fresh/stage/source"
POCKET_CANDIDATE=1 ./gradlew --no-daemon :core:jvmTest :app:testPlayDebugUnitTest :app:assemblePlayDebug 2>&1 | tee "$out/build.log"
cp app/build/outputs/apk/play/debug/app-play-debug.apk "$out/Harness-Pocket-candidate.apk"
sha256sum "$out/Harness-Pocket-candidate.apk" > "$out/Harness-Pocket-candidate.apk.sha256"
