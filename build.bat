@echo off
rem Buduje APK (cache Gradle na I:, nie na C:) i opcjonalnie instaluje na telefonie: build.bat [install]
setlocal
cd /d "%~dp0"
set "JAVA_HOME=C:\Program Files\Android\Android Studio\jbr"
set "GRADLE_USER_HOME=I:\Dev\.gradle"
set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"
set "GRADLE=%USERPROFILE%\.gradle\wrapper\dists\gradle-9.4.1-bin\arn2x92ynaizyzdaamcbpbhtj\gradle-9.4.1\bin\gradle.bat"
if exist gradlew.bat set "GRADLE=gradlew.bat"
call "%GRADLE%" --console=plain assembleRelease
if errorlevel 1 exit /b 1
copy /y app\build\outputs\apk\release\app-release.apk Muzyka.apk >nul
echo Gotowe: %~dp0Muzyka.apk
if /i "%1"=="install" "%ANDROID_HOME%\platform-tools\adb.exe" install -r Muzyka.apk
