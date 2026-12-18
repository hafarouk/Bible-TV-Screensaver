#!/bin/bash
# Screens of the TV screensaver on a 1080p TV emulator, for checking by eye.
set -x
R=test/rec; mkdir -p $R
P=com.velthon.bibletv
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb logcat -c
shot() { adb exec-out screencap -p > $R/$1.png; }
key() { adb shell input keyevent $1; }
adb shell am start -W -n $P/.MainActivity; sleep 12; shot 00_settings
adb shell am start -W -n $P/.PreviewActivity; sleep 25; shot 01_scene
key 22; sleep 0.9; shot 02_dots_early; sleep 0.9; shot 03_dots_mid; sleep 3; shot 04_next_verse
key 23; sleep 2; shot 05_menu
key 22; key 22; key 22; key 22; sleep 1; shot 06_menu_mood
key 23; sleep 5; shot 07_mood_anxious
adb shell input keyevent --longpress 23; sleep 2; shot 08_guide
key 4; sleep 1
adb shell input keyevent --longpress 19; sleep 2; shot 09_confirm_language
key 4; sleep 1
adb shell input keyevent --longpress 20; sleep 2; shot 10_confirm_save
key 23; sleep 1; shot 11_saved
# night and the candle, the view off: set through the menu's settings
key 4; sleep 1
adb shell run-as $P cat shared_prefs/info.xml > $R/info.xml
adb shell run-as $P cat shared_prefs/settings.xml > $R/settings.xml
adb shell dumpsys gfxinfo $P | sed -n '1,40p' > $R/perf.txt
adb logcat -d | grep -iE "AndroidRuntime|FATAL|bibletv|Exception" | head -120 > $R/crash.txt
exit 0
