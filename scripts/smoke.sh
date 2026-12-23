#!/usr/bin/env bash
# CI smoke test: demo mode, main tabs, screenshots, fail on crash
set -u
PKG=io.github.professorengineergit.tentako
OUT=${1:-smoke}
mkdir -p "$OUT"
fail=0
size=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1)
W=${size%x*}; H=${size#*x}

crashed() { adb logcat -d -b crash 2>/dev/null | grep -q "$PKG"; }

# tap by text or content-desc, scrolling if needed
tap() {
  for attempt in $(seq 1 15); do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb pull /sdcard/ui.xml "$OUT/ui.xml" >/dev/null 2>&1
    point=$(python3 - "$OUT/ui.xml" "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
want = sys.argv[2]
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    sys.exit(0)
nodes = list(root.iter("node"))
# emulator launcher ANR dialog sometimes covers the app
if any("isn't responding" in (n.get("text") or "") for n in nodes):
    for n in nodes:
        if n.get("text") == "Wait":
            a = list(map(int, re.findall(r"\d+", n.get("bounds"))))
            print("dismiss", (a[0] + a[2]) // 2, (a[1] + a[3]) // 2)
            sys.exit(0)
for node in nodes:
    if want in (node.get("text"), node.get("content-desc")):
        a = list(map(int, re.findall(r"\d+", node.get("bounds"))))
        print((a[0] + a[2]) // 2, (a[1] + a[3]) // 2)
        break
PY
)
    if [ "${point%% *}" = "dismiss" ]; then
      adb shell input tap ${point#dismiss }
      sleep 2
      continue
    fi
    if [ -n "$point" ]; then
      adb shell input tap $point
      sleep 2
      return 0
    fi
    if [ $((attempt % 3)) -eq 0 ]; then adb shell input swipe $((W / 2)) $((H * 3 / 4)) $((W / 2)) $((H / 4)) 300; fi
    sleep 1
  done
  echo "::error::Could not find \"$1\" on screen"
  adb exec-out screencap -p > "$OUT/missing-$(echo "$1" | tr -c 'a-zA-Z0-9' '_').png"
  fail=1
  return 1
}

shot() { adb exec-out screencap -p > "$OUT/$1.png"; }

adb logcat -c
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS 2>/dev/null
adb shell am start -W -n $PKG/.MainActivity >/dev/null
sleep 5
shot 01-welcome
tap "Next" && tap "Next" && tap "Next" && tap "Get started"
shot 02-sign-in
tap "Try the demo"
shot 03-setup
tap "Open Tentako"
sleep 3
shot 04-inbox
n=5
for tab in "My work" "Explore" "You" "Inbox"; do
  tap "$tab" && shot "0$n-$(echo "$tab" | tr ' A-Z' '-a-z')"
  n=$((n + 1))
done
# first inbox thread and back
adb shell input tap $((W / 2)) $((H / 3)); sleep 3; shot 09-thread
adb shell input keyevent KEYCODE_BACK; sleep 2

# two widgets: each keeps its kind when the inbox redraws, and their buttons work
on_screen() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml "$OUT/ui.xml" >/dev/null 2>&1; grep -q "\"$1\"" "$OUT/ui.xml"; }
tap "You" && tap "Settings" && tap "Widgets"
tap "Contribution graph" && tap "Add to home screen"; sleep 2
adb shell am start -n $PKG/.MainActivity >/dev/null; sleep 2
on_screen "On your home screen" || adb shell input keyevent KEYCODE_BACK; sleep 2
tap "GitHub inbox" && tap "Add to home screen"; sleep 2
adb shell input keyevent KEYCODE_HOME; sleep 5
shot 10-widgets
adb shell am kill $PKG; sleep 2
# the first tap asks, the second one does it
tap "Mark all as read"; adb shell input tap $point; sleep 8
shot 11-widgets-read
for widget in "Contribution graph of demo" "Inbox"; do
  on_screen "$widget" || { echo "::error::Widget \"$widget\" is gone"; fail=1; }
done
if adb logcat -d -s GlanceAppWidget:E | grep -q "Exception"; then
  echo "::error::A widget failed"
  adb logcat -d -s GlanceAppWidget:E | head -20
  fail=1
fi

if crashed || ! adb shell pidof $PKG >/dev/null; then
  echo "::error::Tentako crashed"
  adb logcat -d -b crash | tee "$OUT/crash.txt"
  fail=1
fi
adb logcat -d > "$OUT/logcat.txt"
exit $fail
