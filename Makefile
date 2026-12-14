GRADLE = nix develop --command ./gradlew

.PHONY: test test-device build install release-apk

# The iOS compiles keep Android and Java out of :shared and :pebble; they build on Linux, with no iOS app yet.
test:
	$(GRADLE) :shared:testDebugUnitTest :pebble:testDebugUnitTest :app:testDebugUnitTest :shared:compileKotlinIosArm64 :pebble:compileKotlinIosArm64

# Screen tests, on the attached emulator or phone (ANDROID_SERIAL picks one). Left installed, as uninstalling
# the debug app afterwards would delete its activities.
test-device:
	$(GRADLE) :app:connectedDebugAndroidTest -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true

# Debug build: app/build/outputs/apk/debug/*.apk
build:
	$(GRADLE) :app:assembleDebug

# Set ANDROID_SERIAL when the phone is attached over both USB and network.
install:
	$(GRADLE) :app:installDebug

# Signed release APK; needs RELEASE_KEYSTORE and RELEASE_KEYSTORE_PASSWORD.
release-apk:
	$(GRADLE) :app:assembleRelease

