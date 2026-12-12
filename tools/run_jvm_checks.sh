#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
k=app/src/main/java/dev/spese/tracker
t=app/src/test/java/dev/spese/tracker
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
kotlinc "$k"/{SecurityCore,Currency,PrivacyLogic,OfflineCategories,WalletLogic}.kt "$t"/{PrivacyChecks,CategoryChecks,WalletChecks,SecurityChecks}.kt tools/JvmChecks.kt -include-runtime -d "$tmp/checks.jar"
java -jar "$tmp/checks.jar" "$@"
