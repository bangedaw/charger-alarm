#!/usr/bin/env bash
# Memeriksa apa yang terjadi jika proses app dimatikan paksa saat sedang menjaga.
# Pemakaian: tools/verify-kill.sh [SERIAL]   (butuh build debug yang sudah terpasang di emulator)
set -euo pipefail

app=dev.chargeralarm
serial=${1:-$(adb get-serialno)}
sh_() { adb -s "$serial" shell "$@"; }
state() { sh_ run-as $app cat shared_prefs/guard.xml 2>/dev/null | sed -n 's/.*name="state">\([A-Z]*\)<.*/\1/p'; }
pid() { sh_ pidof $app 2>/dev/null | tr -d '\r' || true; }
ringing() { sh_ dumpsys audio | grep -E 'AudioPlaybackConfiguration.*state:started' | grep -q 'USAGE_ALARM'; }
wait_for() { # wait_for DETIK PERINTAH...
  local end=$((SECONDS + $1)); shift
  until "$@"; do [ $SECONDS -lt $end ] || return 1; sleep 0.5; done
}
is_state() { [ "$(state)" = "$1" ]; }

cleanup() {
  sh_ locksettings clear --old 1234 >/dev/null 2>&1 || true
  sh_ input keyevent KEYCODE_WAKEUP; sh_ wm dismiss-keyguard
  sh_ am force-stop $app
  sh_ dumpsys battery reset
}
trap cleanup EXIT

sh_ am force-stop $app
sh_ pm grant $app android.permission.POST_NOTIFICATIONS 2>/dev/null || true
sh_ dumpsys battery set ac 1; sh_ dumpsys battery set level 50
sh_ am start -W -a dev.chargeralarm.START_GUARD -n $app/.ui.MainActivity >/dev/null
wait_for 10 is_state GUARDING || { echo "GAGAL: penjagaan tidak dimulai"; exit 1; }
sh_ locksettings set-pin 1234 >/dev/null
sh_ input keyevent KEYCODE_SLEEP; sleep 2

old=$(pid)
sh_ run-as $app kill -9 "$old"
sh_ dumpsys battery unplug
echo "Proses $old dimatikan, charger dicabut."

if wait_for 30 ringing; then
  echo "LULUS: sistem menghidupkan app lagi (proses $(pid)) dan alarm berbunyi."
  exit 0
fi
sh_ locksettings clear --old 1234 >/dev/null
sh_ input keyevent KEYCODE_WAKEUP; sh_ wm dismiss-keyguard; sleep 1
sh_ am start -W -n $app/.ui.MainActivity >/dev/null; sleep 2
if sh_ uiautomator dump /sdcard/ui.xml >/dev/null && sh_ cat /sdcard/ui.xml | grep -q "Penjagaan sempat terhenti"; then
  echo "LULUS: sistem tidak menghidupkan app dalam 30 detik, dan app memberi tahu pengguna."
  exit 0
fi
echo "GAGAL: alarm tidak berbunyi dan pengguna tidak diberi tahu."
exit 1
