#!/bin/bash
# Runs the walk-through, then starts the release build to prove that the shrunk APK works too.
P=za.co.houtenhuiz.routemeshort
mkdir -p out
adb shell svc wifi enable
adb shell settings put global hide_error_dialogs 1
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb logcat -c
adb shell am instrument -w $P.test/androidx.test.runner.AndroidJUnitRunner | tee out/test.txt
adb logcat -d > out/log-all.txt
grep -E "System.out: |[Mm]bgl|MapLibre|Routing|AndroidRuntime|Plan  |FATAL|$P" out/log-all.txt | tail -400 > out/log.txt; rm out/log-all.txt
adb pull /data/local/tmp/shots/. out/
adb uninstall $P.test; adb uninstall $P
adb install app/build/outputs/apk/release/app-release.apk
adb shell pm grant $P android.permission.ACCESS_FINE_LOCATION
adb logcat -c
adb shell am start -W -n $P/.MainActivity; sleep 5
adb exec-out screencap -p > out/release-1.png
adb shell am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "'https://www.google.com/maps/search/?api=1&query=-29.1170,26.2230'" -n $P/.MainActivity; sleep 8
adb exec-out screencap -p > out/release-2.png
adb shell input keyevent 4; sleep 1; adb shell input keyevent 4; sleep 7
adb exec-out screencap -p > out/release-3.png
adb logcat -d | grep -E "FATAL|AndroidRuntime" > out/release-crash.txt
grep -q "OK (" out/test.txt && [ ! -s out/release-crash.txt ]
