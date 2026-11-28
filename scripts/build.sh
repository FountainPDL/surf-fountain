#!/usr/bin/env bash
# build.sh — trigger the CI workflow (lint + unit tests + debug APK) on
# GitHub Actions and stream its logs, without leaving Termux. The actual
# Gradle/Android SDK work all happens on the runner, not on this device.

set -euo pipefail

BRANCH="$(git rev-parse --abbrev-ref HEAD)"
echo "Triggering ci.yml on branch '$BRANCH'..."
gh workflow run ci.yml --ref "$BRANCH"

sleep 5
RUN_ID="$(gh run list --workflow=ci.yml --branch="$BRANCH" --limit 1 --json databaseId --jq '.[0].databaseId')"
echo "Watching run $RUN_ID — Ctrl+C stops watching only, the build itself keeps going on GitHub."
gh run watch "$RUN_ID" --exit-status

# Outside the repo on purpose: downloading into the working tree got APKs and
# reports committed by `git add -A`.
OUT="$HOME/sf-artifacts/run-$RUN_ID"
mkdir -p "$OUT"
gh run download "$RUN_ID" --dir "$OUT"
echo "Debug APK and lint/test reports are in $OUT"
