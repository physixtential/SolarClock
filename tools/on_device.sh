# Runs the tests on the connected phone or emulator and fetches the pictures they took into device-pictures/.
chmod +x gradlew
./gradlew installDebug installDebugAndroidTest || exit 1
adb shell am instrument -w com.guidos.solarclock.test/androidx.test.runner.AndroidJUnitRunner | tee device.log
mkdir -p device-pictures
adb pull /sdcard/Android/data/com.guidos.solarclock/files/. device-pictures
adb logcat -d -s AndroidRuntime:E > device-pictures/log.txt
grep -q "^OK (" device.log
