#!/bin/bash
# Runs on the CI emulator: the MediaBrowser tests, then a look at the setup screen of the real (release) APK.
mkdir -p car-test
A=car/app/build/outputs/apk
adb install -r $A/debug/app-debug.apk && adb install -r $A/androidTest/debug/app-debug-androidTest.apk || exit 1
adb logcat -c
adb shell am instrument -w -e class com.artificialfear.tars.car.CarTest com.artificialfear.tars.car.test/androidx.test.runner.AndroidJUnitRunner | tee car-test/result.txt
adb shell pm grant com.artificialfear.tars.car android.permission.RECORD_AUDIO
adb shell appops set com.artificialfear.tars.car SYSTEM_ALERT_WINDOW allow
adb shell am instrument -w -e class com.artificialfear.tars.car.TalkTest com.artificialfear.tars.car.test/androidx.test.runner.AndroidJUnitRunner | tee car-test/talk.txt
adb logcat -d > car-test/logcat.txt
grep "TALK way" car-test/logcat.txt
grep -q "^OK (" car-test/result.txt && grep -q "^OK (" car-test/talk.txt; ok=$?
[ $ok = 0 ] || grep -E "AndroidRuntime|ExoPlayer|MediaSession|TestRunner|tars" car-test/logcat.txt | tail -80
# TARS Home: the tiles, with Google's car test kit, then its setup screen.
HA=car/home/build/outputs/apk
adb install -r $HA/debug/home-debug.apk && adb install -r $HA/androidTest/debug/home-debug-androidTest.apk || exit 1
adb logcat -c
adb shell am instrument -w com.artificialfear.tars.home.test/androidx.test.runner.AndroidJUnitRunner | tee car-test/home.txt
grep -q "^OK (" car-test/home.txt || { ok=1; adb logcat -d | grep -E "AndroidRuntime|TestRunner|tars" | tail -60; }
adb shell am start -W -n com.artificialfear.tars.home/.SetupActivity
sleep 3
adb shell pidof com.artificialfear.tars.home || { echo "TARS Home closed on launch"; exit 1; }
adb uninstall com.artificialfear.tars.car.test; adb uninstall com.artificialfear.tars.car
adb install -r $A/release/app-release.apk || exit 1
adb shell am start -W -n com.artificialfear.tars.car/.SetupActivity
sleep 4
adb exec-out screencap -p > car-test/setup.png
adb shell pidof com.artificialfear.tars.car || { echo "The app closed on launch"; adb logcat -d -b crash | tail -40; exit 1; }
exit $ok
