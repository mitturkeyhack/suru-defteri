#!/usr/bin/env bash
# Sanal telefonda: uygulamayı kur, test videosunu koy, testleri çalıştır, ekran görüntülerini al.
set -x
PKG=com.surudefteri.app
adb install -r -g app-debug.apk
adb install -r -g app-debug-androidTest.apk
adb shell mkdir -p /sdcard/Android/data/$PKG/files
adb push kapi_test.mp4 /sdcard/Android/data/$PKG/files/kapi_test.mp4
adb shell settings put global window_animation_scale 0
adb shell am instrument -w -r $PKG.test/androidx.test.runner.AndroidJUnitRunner > test_out.txt 2>&1
cat test_out.txt | tail -60
mkdir -p sonuc
adb pull /sdcard/Android/data/$PKG/files/ekran sonuc/ || true
adb pull /sdcard/Android/data/$PKG/files/test_rapor.txt sonuc/ || true
cp test_out.txt sonuc/
adb logcat -d -s SuruTest AndroidRuntime > sonuc/logcat.txt || true
cat sonuc/test_rapor.txt || true
if grep -q "FAILURES!!!\|INSTRUMENTATION_FAILED\|Process crashed" test_out.txt; then exit 1; fi
grep -q "OK (" test_out.txt
