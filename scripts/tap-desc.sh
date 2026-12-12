#!/usr/bin/env bash
# Debug helper: taps the centre of the first element whose content-desc or text equals $1.
# Writes its UI dump to the scratchpad, not /tmp.
set -euo pipefail
dir="${SCRATCH:-/tmp/claude-0/s/074042040295/scratchpad}"
mkdir -p "$dir"
adb shell uiautomator dump /sdcard/ui.xml >/dev/null
adb exec-out cat /sdcard/ui.xml > "$dir/ui-dump.xml"
line=$(python3 - "$1" "$dir/ui-dump.xml" <<'PY'
import re, sys
want, path = sys.argv[1], sys.argv[2]
xml = open(path, encoding="utf-8").read()
for node in re.findall(r"<node [^>]*/>", xml):
    if f'content-desc="{want}"' in node or f'text="{want}"' in node:
        m = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
        x1, y1, x2, y2 = map(int, m.groups())
        print((x1 + x2) // 2, (y1 + y2) // 2)
        break
PY
)
if [ -z "$line" ]; then echo "not found: $1" >&2; exit 1; fi
adb shell input tap $line
