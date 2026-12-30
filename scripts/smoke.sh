#!/usr/bin/env bash
# CI smoke test: demo mode, main tabs, screenshots, fail on crash
set -u
PKG=io.github.professorengineergit.tentako
OUT=${1:-smoke}
mkdir -p "$OUT"
fail=0
size=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1)
W=${size%x*}; H=${size#*x}

crashed() { adb logcat -d -b crash 2>/dev/null | grep -q "$PKG" || adb logcat -d -s ActivityManager:E | grep -q "ANR in $PKG"; }

finish() {
  if crashed || ! adb shell pidof $PKG >/dev/null; then
    echo "::error::Tentako crashed or hangs"
    { adb logcat -d -b crash; adb logcat -d -s ActivityManager:E; } | tee "$OUT/crash.txt"
    fail=1
  fi
  adb logcat -d > "$OUT/logcat.txt"
  exit $fail
}

# without this step the later ones cannot work either
must() { tap "$1" || finish; }

# the emulator's own launcher can hang on a slow machine and its dialog covers everything. "Wait" only brings it back
unstick() {
  local stuck
  stuck=$(adb shell dumpsys window | grep -oE "Application Not Responding: [A-Za-z0-9_.]+" | head -1 | awk '{print $4}')
  if [ -n "$stuck" ] && [ "$stuck" != "$PKG" ]; then echo "$stuck hangs, restarting it"; adb shell am force-stop "$stuck"; sleep 2; fi
}

# to the home screen. $1: how often it was tried, every third time with a fresh launcher
go_home() {
  if [ $(($1 % 3)) -eq 0 ]; then adb shell am force-stop "$(adb shell cmd role get-role-holders android.app.role.HOME | tr -d '\r')"; fi
  adb shell input keyevent KEYCODE_HOME; sleep 3
  # the widgets may be on its second page
  if [ $(($1 % 2)) -eq 1 ]; then adb shell input swipe $((W * 9 / 10)) $((H / 2)) $((W / 10)) $((H / 2)) 200; sleep 2; fi
}

# from here on Android ends what hangs instead of asking
adb shell settings put global hide_error_dialogs 1
adb logcat -G 16M
adb shell input keyevent KEYCODE_HOME
for _ in $(seq 1 30); do
  unstick
  adb shell dumpsys window | grep -q "mCurrentFocus=.*[lL]auncher" && break
  sleep 2
done

# tap by text or content-desc, scrolling if needed. On the home screen there is nothing to scroll, HOME closes what is in the way
home=
tap() {
  local end=$((SECONDS + 60))
  for attempt in $(seq 1 15); do
    if crashed || [ $SECONDS -gt $end ]; then break; fi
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
for node in nodes:
    if want in (node.get("text"), node.get("content-desc")):
        a = list(map(int, re.findall(r"\d+", node.get("bounds"))))
        print((a[0] + a[2]) // 2, (a[1] + a[3]) // 2)
        break
PY
)
    if [ -n "$point" ]; then
      adb shell input tap $point
      sleep 2
      return 0
    fi
    unstick
    if [ -n "$home" ]; then go_home $attempt
    elif [ $((attempt % 3)) -eq 0 ]; then adb shell input swipe $((W / 2)) $((H * 3 / 4)) $((W / 2)) $((H / 4)) 300; fi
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
# on a slow machine the HOME from above can arrive after the app has started and send it away again
for _ in 1 2 3 4 5; do
  adb shell am start -W -n $PKG/.MainActivity >/dev/null
  sleep 3
  if crashed || adb shell dumpsys window | grep -q "mCurrentFocus=.*$PKG"; then break; fi
done
sleep 5
shot 01-welcome
must "Next"; must "Next"; must "Next"; must "Get started"
shot 02-view
must "Work on projects"; must "Continue"
shot 02b-sign-in
must "Try the demo"
shot 03-setup
must "Open Tentako"
sleep 3
shot 04-inbox
n=5
for tab in "My work" "Explore" "You" "Inbox"; do
  must "$tab"; shot "0$n-$(echo "$tab" | tr ' A-Z' '-a-z')"
  n=$((n + 1))
done
# first inbox thread and back
adb shell input tap $((W / 2)) $((H / 3)); sleep 3; shot 09-thread
adb shell input keyevent KEYCODE_BACK; sleep 2

# two widgets: each keeps its kind when the inbox redraws, and their buttons work
on_screen() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml "$OUT/ui.xml" >/dev/null 2>&1; grep -q "\"$1\"" "$OUT/ui.xml"; }
must "You"; must "Settings"; must "Widgets"
must "Contribution graph"; must "Add to home screen"; sleep 2
adb shell am start -n $PKG/.MainActivity >/dev/null; sleep 2
on_screen "On your home screen" || adb shell input keyevent KEYCODE_BACK; sleep 2
must "GitHub inbox"; must "Add to home screen"; sleep 2
adb shell input keyevent KEYCODE_HOME; sleep 5
home=1
shot 10-widgets
adb shell am kill $PKG; sleep 2
# the first tap asks, the second one does it
must "Mark all as read"; adb shell input tap $point; sleep 8
shot 11-widgets-read
for widget in "Contribution graph of demo" "Inbox"; do
  for try in $(seq 1 9); do
    on_screen "$widget" && continue 2
    go_home $try
  done
  { echo "::error::Widget \"$widget\" is gone"; fail=1; }
done
if adb logcat -d -s GlanceAppWidget:E | grep -q "Exception"; then
  echo "::error::A widget failed"
  adb logcat -d -s GlanceAppWidget:E | head -20
  fail=1
fi

finish
