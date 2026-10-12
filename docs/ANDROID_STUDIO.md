# Open and install from Android Studio

The Android source project is:
C:\Users\Lenovo\Documents\Portofolio\KyEQ

D:\kyEQ-build contains Gradle dependencies, caches and APK output. Opening that folder as a project does not import the Android app.

Double-click "Open kyEQ in Android Studio.cmd" in the source project, or use File > Open and select the source folder containing settings.gradle.kts.

Configured for this project:
- Gradle linked project: source root, with module app.
- Gradle user home: D:\kyEQ-build\gradle-user-home
- Gradle JVM: GRADLE_LOCAL_JAVA_HOME, resolved from java.home=D:/Android studio/jbr.
- SDK: D:\Backup Android Studio\Android-SDK\Sdk
- Project .gradle folder: junction to D:\kyEQ-build\project-cache
- Run configuration: app (Android App), launch default activity.
- APK output: D:\kyEQ-build\output\app\outputs\apk\debug\app-debug.apk

After opening:
1. Accept the project trust prompt if Android Studio shows it, then wait for Gradle sync.
2. Select the app run configuration.
3. Connect an Android 10+ phone with USB debugging enabled, and authorize the computer on the phone.
4. Select the phone in the device picker, then click the green Run triangle (Shift+F10). Android Studio builds and installs the debug APK.

To generate an APK for manual installation, use the hamburger menu > Build > Generate App Bundles or APKs > Generate APKs. In versions using the old wording, choose Build Bundle(s) / APK(s) > Build APK(s). Select the debug build variant.

The Gradle tool window is under View > Tool Windows > Gradle after successful import. If app is missing or Build actions stay unavailable, check the Gradle Sync / Build output for errors; a generic folder project does not provide Android build actions.

References:
- https://developer.android.com/studio/projects/create-project
- https://developer.android.com/build/build-for-release
- https://developer.android.com/build/jdks
