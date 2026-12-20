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
key 22; sleep 1.5; shot 02_ring_on_verse
key 22; sleep 0.9; shot 03_dots_mid; sleep 3
key 19; sleep 1; shot 04_ring_coptic
key 23; sleep 2; shot 05_coptic_story
key 4; sleep 1; key 19; sleep 1; shot 06_ring_weather
key 23; sleep 2; shot 07_weather_panel
key 4; sleep 1; key 21; key 23; sleep 2; shot 08_clock_panel
key 4; sleep 1; key 22; key 22; key 23; sleep 2; shot 09_forecast_panel
key 4; sleep 1; key 22; key 23; sleep 2; shot 10_holidays_panel
key 4; sleep 1; key 22; key 23; sleep 2; shot 11_qr_panel
key 4; sleep 1; key 20; key 20; key 23; sleep 2; shot 11b_verse_panel
key 4; sleep 1; key 20; sleep 1; key 22; key 22; key 22; sleep 1; shot 11c_mood_choose
key 23; sleep 5; shot 11d_mood_angry
adb shell input keyevent --longpress 23; sleep 2; shot 11e_guide
key 4; sleep 2
# each kind of weather behind the window, night and day, the view off, Arabic
look() { adb shell am start -S -W -n $P/.PreviewActivity --es set "$2"; sleep ${3:-9}; shot $1; }
look 12_rain_night_ar "sky_test=rain,night_test=true,lang=ar,mood=,candle=auto,view=on"
look 13_snow_day "sky_test=snow,night_test=false,lang=both"
look 14_view_off "sky_test=snow,night_test=false,view=off,lang=en"
look 15_clear_night "sky_test=night_cloudy,night_test=true,view=on,lang=both,mood="
look 16_storm "sky_test=storm,night_test=false,mood=,candle=on"
look 17_fog "sky_test=fog,night_test=false,candle=auto"
look 18_cloudy_en "sky_test=cloudy,lang=en"
look 19_real "sky_test=,night_test=,lang=both" 12
adb shell am start -S -W -n $P/.PreviewActivity --es set "mood=" --ez icons true; sleep 1
look 24_icons "icons_test=1" 8
look 25_all_colours "icons_test=,mood=" 10
look 27_catholic_panel "church=catholic" 8; key 19; sleep 1; key 19; sleep 1; key 23; sleep 2; shot 27_catholic_panel; key 4; adb shell am start -S -W -n $P/.PreviewActivity --es set "church=orthodox"; sleep 3
key 22; sleep 5; shot 26_all_colours_next
adb shell am start -S -W -n $P/.MainActivity; sleep 6; shot 20_settings_after
key 20; key 20; key 20; key 20; key 20; key 20; key 20; key 20; key 20; key 20; key 20; key 20; sleep 2; shot 21_settings_scrolled
adb shell run-as $P cat shared_prefs/info.xml > $R/info.xml
adb shell run-as $P cat shared_prefs/settings.xml > $R/settings.xml
adb shell dumpsys gfxinfo $P | sed -n '1,40p' > $R/perf.txt
adb logcat -d | grep -iE "AndroidRuntime|FATAL|bibletv|Exception" | head -120 > $R/crash.txt
exit 0
