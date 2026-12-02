#!/usr/bin/env bash
# Sanal telefonda: uygulamayı kur, test videosunu koy, testleri çalıştır, ekran görüntülerini al.
set -x
PKG=com.surudefteri.app
adb install -r -g app-debug.apk
adb install -r -g app-debug-androidTest.apk
# Test videosunu uygulamanın kendi klasörüne koy (Android 11 dış klasörleri kapatıyor)
adb push kapi_test.mp4 /data/local/tmp/kapi_test.mp4
adb shell "run-as $PKG mkdir -p files"
adb shell "cat /data/local/tmp/kapi_test.mp4 | run-as $PKG sh -c 'cat > files/kapi_test.mp4'"
adb shell "run-as $PKG ls -la files"
adb shell settings put global window_animation_scale 0
adb shell am instrument -w -r $PKG.test/androidx.test.runner.AndroidJUnitRunner > test_out.txt 2>&1
cat test_out.txt | tail -60
mkdir -p sonuc
adb exec-out run-as $PKG tar -c -C files ekran test_rapor.txt > sonuc/dosyalar.tar || true
(cd sonuc && tar -xf dosyalar.tar && rm dosyalar.tar) || true
cp test_out.txt sonuc/
adb logcat -d -s SuruTest AndroidRuntime > sonuc/logcat.txt || true
adb logcat -d "*:E" > sonuc/logcat_hatalar.txt || true
cat sonuc/test_rapor.txt || true
if grep -q "FAILURES!!!\|INSTRUMENTATION_FAILED\|Process crashed" test_out.txt; then exit 1; fi
grep -q "OK (" test_out.txt
