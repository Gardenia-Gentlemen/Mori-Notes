#!/bin/sh
# Mori Notes 工作区同步入口：./tools/ws_sync.sh status|push|pull [--mirror]
exec python3 "$(dirname "$0")/ws_sync.py" "$@"