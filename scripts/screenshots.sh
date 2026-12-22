#!/usr/bin/env bash
# Installs the debug APK on an emulator and captures real screenshots.
set -x
mkdir -p screenshots
adb install -r app/build/outputs/apk/debug/app-debug.apk
PKG=com.rfc12.freegames
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
shot() { sleep "${2:-4}"; adb exec-out screencap -p > "screenshots/$1.png"; }
SIZE=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1); W=${SIZE%x*}; H=${SIZE#*x}
BAR_Y=$((H - H*45/1000))
# The first launch after installing may ignore the language: open it once before the pictures.
adb shell cmd locale set-app-locales $PKG --locales es; adb shell am start -W -n $PKG/.MainActivity; sleep 15
for L in es en ja; do
  adb shell cmd locale set-app-locales $PKG --locales $L
  adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity; sleep 20
  shot "01_launcher_$L" 1
done
adb shell cmd locale set-app-locales $PKG --locales es
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity; sleep 15
adb shell input swipe $((W/2)) $((H*7/10)) $((W/2)) $((H*2/10)) 400; shot "02_free_games_es"
adb shell input swipe $((W/2)) $((H*7/10)) $((W/2)) $((H*2/10)) 400; shot "03_more_es"
adb shell input tap $((W/2)) $BAR_Y; shot "04_history_es"
adb shell input tap $((W*5/6)) $BAR_Y; shot "05_settings_es"
for D in home live claim end; do
  adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity --es demo $D; shot "demo_$D" 6
done
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity --es demo home; sleep 5
adb shell input swipe $((W/2)) $((H*7/10)) $((W/2)) $((H*2/10)) 400; shot "demo_home2" 2
ls -l screenshots
