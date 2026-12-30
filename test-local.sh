#!/usr/bin/env bash
#
# Tests OfficeCloudCheck on this computer: an application built from OfficeCloud and deployed with
# OfficeBuild's tools, run locally and tested end to end.
# Every repository is built first, with its build-local.sh, as OfficeBootstrap's
# build-all.sh does, so this tests against what was built here. That is the version
# OfficeBuild beside this is developing, which moves on with each of its releases.

set -euo pipefail
cd "$(dirname "$0")"

(cd e2e && pnpm install --frozen-lockfile && pnpm exec playwright install chromium)
VERSION="$(sed -n 's|.*<revision>\(.*\)</revision>.*|\1|p' ../OfficeBuild/platform/pom.xml)"
mvn -B verify "-Dofficebuild-version=${VERSION:?No version in ../OfficeBuild/platform/pom.xml}"
