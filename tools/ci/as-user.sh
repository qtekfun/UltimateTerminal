#!/usr/bin/env bash
# SPDX-FileCopyrightText: 2026 UltimateTerminal contributors
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Runs a command as the ordinary user of the CI image. The jobs run as root, who can read and write everything:
# the tests of unreadable files would be skipped or fail.
set -euo pipefail

[ "$(id -u)" = 0 ] || exec "$@"
root=$(cd "$(dirname "$0")/../.." && pwd)
chown -R node: "$root"
# The Android build adds the packages it misses to the SDK.
[ -z "${ANDROID_HOME:-}" ] || chown -R node: "$ANDROID_HOME"
exec runuser -u node -- env -u UV_CACHE_DIR HOME=/home/node "$@"
