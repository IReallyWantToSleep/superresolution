#!/usr/bin/env bash
# Unattended frame-generation pacing test.
#
# 从 SR 根工程构建并启动 Wisteria Fabric 开发客户端。
# 使用 SR_AUTO_TRACE 直接进入世界，自动记录、导出并退出，
# 最后通过 analyze_frame_pacing.py 汇总新生成的 trace。
# 世界、配置及额外 Mod 应放在 SR 的 runs/fabric 目录中。
#
# Usage: script/fg_autotest.sh [--no-build] [--warmup SECONDS] [--duration SECONDS] [--world NAME]
#                              [--size WIDTHxHEIGHT]
# Environment: SR_VERSION_CONFIG (default 26.1.x),
#              TIMEOUT (seconds for the whole game run, default 600), LOG_DIR.
set -euo pipefail

SR_DIR=$(cd "$(dirname "$0")/.." && pwd)
VERSION_CONFIG=${SR_VERSION_CONFIG:-26.1.x}
TIMEOUT=${TIMEOUT:-600}
LOG_DIR=${LOG_DIR:-/tmp/sr-fg-autotest}
WORLD="New World"
WARMUP=20
DURATION=10
BUILD=1
GAME_ARGS=

while [ $# -gt 0 ]; do
    case "$1" in
        --no-build) BUILD=0 ;;
        --warmup) WARMUP=$2; shift ;;
        --duration) DURATION=$2; shift ;;
        --world) WORLD=$2; shift ;;
        --size) GAME_ARGS="--width ${2%x*} --height ${2#*x}"; shift ;;
        *) echo "unknown argument: $1" >&2; exit 2 ;;
    esac
    shift
done

REPORTS="$SR_DIR/runs/fabric/config/super_resolution/reports"
# Loom 的客户端 JVM 参数文件用于识别本工程的开发客户端。
CLIENT_PATTERN="$SR_DIR/modules/wisteria/fabric/build/loom-cache/argFiles/runClient"
mkdir -p "$LOG_DIR"

if pgrep -f "$CLIENT_PATTERN" > /dev/null; then
    echo "[fg-autotest] a Wisteria dev client is already running; close it first" >&2
    exit 1
fi

if [ "$BUILD" = 1 ]; then
    echo "[fg-autotest] building $VERSION_CONFIG"
    if ! "$SR_DIR/gradlew" -p "$SR_DIR" :wisteria-fabric:build -Pminecraft_version_config="$VERSION_CONFIG" > "$LOG_DIR/build.log" 2>&1; then
        tail -40 "$LOG_DIR/build.log"
        echo "[fg-autotest] build failed, full log: $LOG_DIR/build.log" >&2
        exit 1
    fi
fi

marker="$LOG_DIR/.run-start"
touch "$marker"
echo "[fg-autotest] launching '$WORLD' (warmup ${WARMUP}s, record ${DURATION}s)"
status=0
SR_AUTO_TRACE="warmup=$WARMUP,duration=$DURATION,exit=true" \
    timeout --kill-after=30 "$TIMEOUT" \
    "$SR_DIR/gradlew" -p "$SR_DIR" :wisteria-fabric:runClient -Pminecraft_version_config="$VERSION_CONFIG" \
    --args="--quickPlaySingleplayer \"$WORLD\" $GAME_ARGS" > "$LOG_DIR/run.log" 2>&1 || status=$?

# The game JVM is a child of the Gradle daemon, so a timed-out client can leave it running.
if [ "$status" = 124 ] || [ "$status" = 137 ]; then
    pkill -f "$CLIENT_PATTERN" || true
    echo "[fg-autotest] run timed out after ${TIMEOUT}s" >&2
fi

grep -E "Auto frame-pacing trace|Created Vulkan presentation swapchain|presenter stopped|Exception in|FATAL" \
    "$LOG_DIR/run.log" | tail -20 || true

trace=$(find "$REPORTS" -name 'frame_pacing_*.csv' -newer "$marker" | sort | tail -1)
if [ -z "$trace" ]; then
    echo "[fg-autotest] no trace was produced (exit status $status), run log: $LOG_DIR/run.log" >&2
    exit 1
fi
echo
python3 -I "$SR_DIR/script/analyze_frame_pacing.py" "$trace"
