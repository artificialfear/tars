#!/bin/bash
mkdir -p car-test
A=car/app/build/outputs/apk
adb install -r $A/debug/app-debug.apk && adb install -r $A/androidTest/debug/app-debug-androidTest.apk || exit 1
adb logcat -G 16M
bad=0
for i in $(seq 1 8); do
  adb logcat -c
  adb shell am instrument -w -e class com.artificialfear.tars.car.CarTest com.artificialfear.tars.car.test/androidx.test.runner.AndroidJUnitRunner > r.txt
  if grep -q "^OK (" r.txt; then echo "LOOP $i ok"; else
    bad=$((bad+1)); echo "LOOP $i FAILED"; grep -E "Error in|AssertionError" r.txt
    adb logcat -d | grep -E "TARSDBG|TestRunner: (started|failed|finished)" > l.txt
    n=$(grep -n "TestRunner: failed" l.txt | head -1 | cut -d: -f1); head -${n:-400} l.txt | tail -70
  fi
done
echo "LOOPS BAD=$bad"; [ $bad = 0 ]
