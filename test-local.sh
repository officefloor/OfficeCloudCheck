#!/usr/bin/env bash
#
# Tests OfficeCloudCheck on this computer: an application built from OfficeCloud and deployed with
# OfficeBuild's tools, run locally and tested end to end.
# Every repository is built first, with its build-local.sh, as OfficeBootstrap's
# build-all.sh does, so this tests against what was built here.

set -euo pipefail
cd "$(dirname "$0")"

(cd e2e && pnpm install --frozen-lockfile && pnpm exec playwright install chromium)
mvn -B verify
