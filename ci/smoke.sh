#!/bin/bash
# Corre num emulador já ligado.
set -u
P=pt.arturpelicho.spectrumexpress
mkdir -p shots
adb shell settings put global hide_error_dialogs 1
adb install -g SpectrumExpress.apk
adb install -g app/build/outputs/apk/androidTest/release/app-release-androidTest.apk
timeout 400 adb shell am instrument -w $P.test/$P.Smoke | tee shots/resultado.txt
adb pull /sdcard/Android/data/$P/files/shots/. shots/
adb logcat -d -s AndroidRuntime:E | tail -60
grep -q "SEM FALHAS" shots/resultado.txt
