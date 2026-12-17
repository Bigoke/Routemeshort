P=za.co.houtenhuiz.routemeshort; mkdir -p out
adb install -r app/build/outputs/apk/debug/app-debug.apk; adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk; adb logcat -c
adb shell am instrument -w -e class $P.MapTest $P.test/androidx.test.runner.AndroidJUnitRunner | tee out/test.txt
adb logcat -d | grep -iE "mbgl|System.out: MAP|vulkan" > out/log.txt
adb pull /data/local/tmp/shots/. out/
