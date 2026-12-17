#!/usr/bin/env bash
set -euo pipefail

apk=${1:?Supply the ARC Dev APK}
output=${2:?Supply a screenshot directory}
sdk=${ANDROID_HOME:?Android SDK is required}
mkdir -p "$output"
export PATH="$sdk/platform-tools:$sdk/emulator:$sdk/cmdline-tools/latest/bin:$PATH"
test -c /dev/kvm
sudo chown "$(id -un)" /dev/kvm
image='system-images;android-32;default;x86_64'
sdkmanager --install "$image"
export ANDROID_AVD_HOME="${RUNNER_TEMP:-/tmp}/arc-avd"
mkdir -p "$ANDROID_AVD_HOME"
avd_path="$ANDROID_AVD_HOME/arc_tablet_smoke.avd"
printf 'no\n' | avdmanager create avd --force --name arc_tablet_smoke --package "$image" --path "$avd_path"
config="$avd_path/config.ini"
test -s "$config"
python3 - "$config" <<'PY'
import sys
from pathlib import Path
p = Path(sys.argv[1])
params = {
    'hw.lcd.width': '1000', 'hw.lcd.height': '1440', 'hw.lcd.density': '240',
    'hw.gpu.enabled': 'yes', 'hw.gpu.mode': 'swiftshader_indirect',
    'hw.ramSize': '2048', 'hw.cpu.ncore': '2',
}
lines = [line for line in p.read_text().splitlines() if line.split('=', 1)[0].strip() not in params]
p.write_text('\n'.join(lines + [f'{key}={value}' for key, value in params.items()]) + '\n')
PY
emulator -avd arc_tablet_smoke -accel on -no-window -noaudio -no-boot-anim -no-snapshot -gpu swiftshader_indirect \
    >"${RUNNER_TEMP:-/tmp}/arc-tablet-emulator.log" 2>&1 &
emulator_pid=$!
trap 'status=$?; if (( status )); then tail -50 "${RUNNER_TEMP:-/tmp}/arc-tablet-emulator.log" || true; fi; kill "$emulator_pid" 2>/dev/null || true' EXIT
timeout 150 adb wait-for-device
booted=''
for attempt in {1..90}; do
    booted=$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)
    [[ "$booted" == 1 ]] && break
    kill -0 "$emulator_pid"
    sleep 2
done
[[ "$booted" == 1 ]]
adb shell input keyevent 82
adb install -g "$apk"
pkg=eu.kanade.tachiyomi.debugJ2K
activity="$pkg/eu.kanade.tachiyomi.ui.inkshelf.shell.InkShelf2Preview"
adb shell am start -W -n "$activity"

ui_dump() {
    adb shell uiautomator dump /sdcard/arc-ui.xml >/dev/null &&
        adb exec-out cat /sdcard/arc-ui.xml > "${RUNNER_TEMP:-/tmp}/arc-tablet-ui.xml"
}
ui_has() {
    grep -Fq "text=\"$1\"" "${RUNNER_TEMP:-/tmp}/arc-tablet-ui.xml"
}
wait_for_ui() {
    local label=$1
    for attempt in {1..15}; do
        if ui_dump && ui_has "$label"; then return; fi
        sleep 2
    done
    echo "::error::Expected ARC text was not visible: $label"
    return 1
}
tap_label() {
    local coordinates
    coordinates=$(python3 - "$1" "${RUNNER_TEMP:-/tmp}/arc-tablet-ui.xml" <<'PY'
import re
import sys
import xml.etree.ElementTree as ET
label, path = sys.argv[1:]
for node in ET.parse(path).iter('node'):
    if label in (node.get('text'), node.get('content-desc')):
        left, top, right, bottom = map(int, re.findall(r'\d+', node.attrib['bounds']))
        print((left + right) // 2, (top + bottom) // 2)
        break
else:
    raise SystemExit(f'Visible control not found: {label}')
PY
    )
    # shellcheck disable=SC2086
    adb shell input tap $coordinates
}
wait_for_ui 'Start using ARC now'
tap_label 'Start using ARC now'
wait_for_ui 'Character Spotlight'
adb exec-out screencap -p > "$output/ARC-Dev-Tablet-Portrait.png"

# Start the same installed app in a wide layout after changing orientation.
# A direct size override avoids sensor-specific rotation timing.
adb shell wm size 1440x1000
adb shell wm density 240
adb shell am start -W -n "$activity"
wait_for_ui 'View All Picks'
wait_for_ui 'Character Spotlight'
adb exec-out screencap -p > "$output/ARC-Dev-Tablet-Landscape.png"

python3 - "$output" <<'PY'
from pathlib import Path
import struct
import sys
root = Path(sys.argv[1])
for orientation in ('Portrait', 'Landscape'):
    png = (root / f'ARC-Dev-Tablet-{orientation}.png').read_bytes()
    assert png.startswith(b'\x89PNG\r\n\x1a\n')
    width, height = struct.unpack('>II', png[16:24])
    assert (width > height) == (orientation == 'Landscape'), (orientation, width, height)
PY
