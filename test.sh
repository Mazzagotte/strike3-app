mkdir -p out; P=dev.mazzagotte.strike3
adb install app/build/outputs/apk/debug/app-debug.apk
adb shell am start -W -n $P/.MainActivity; sleep 12; adb shell am force-stop $P; sleep 2; adb logcat -c
adb shell screenrecord --time-limit 9 /sdcard/a.mp4 & sleep 2
adb shell am start -W -n $P/.MainActivity; sleep 9; wait
adb pull /sdcard/a.mp4 out/a.mp4
adb exec-out screencap -p > out/after.png
# switch away and back: must not replay
adb shell input keyevent HOME; sleep 2; adb shell am start -n $P/.MainActivity; sleep 0.8; adb exec-out screencap -p > out/back.png
adb shell pidof $P > out/pid.txt; adb logcat -d -s AndroidRuntime:E > out/crash.txt; true
