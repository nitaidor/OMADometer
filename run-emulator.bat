@echo off
setlocal
pushd "%~dp0"

set "KEYSTORE_PATH=%~dp0omadometer-release.jks"
if not exist "%KEYSTORE_PATH%" (
    echo Error: 'omadometer-release.jks' not found in the project root.
    echo Generate a keystore first ^(see README.md^), or run 'gradlew.bat installDebug' for debug builds.
    popd
    pause
    exit /b 1
)

<nul set /p "=Keystore password (hidden): "
set "PLAIN_PW="
for /f "usebackq delims=" %%P in (`powershell -NoProfile -Command "$p = Read-Host -AsSecureString; [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($p))"`) do set "PLAIN_PW=%%P"
echo.

if not defined PLAIN_PW (
    echo No password entered. Exiting.
    popd
    pause
    exit /b 1
)

set "SIGNING_KEYSTORE_PATH=%KEYSTORE_PATH%"
set "SIGNING_KEYSTORE_PASSWORD=%PLAIN_PW%"
set "SIGNING_KEY_ALIAS=omadometer"
set "SIGNING_KEY_PASSWORD=%PLAIN_PW%"

set "PATH=%LOCALAPPDATA%\Android\Sdk\platform-tools;%LOCALAPPDATA%\Android\Sdk\emulator;%PATH%"

set "DEVICE_ONLINE="
for /f "usebackq delims=" %%D in (`adb devices 2^>nul ^| findstr /E device`) do set "DEVICE_ONLINE=%%D"

if defined DEVICE_ONLINE goto after_boot

echo Starting emulator 'medium_phone'...
where android >nul 2>&1
if not errorlevel 1 (
    call android emulator start --cold medium_phone
) else (
    start "" emulator.exe -avd medium_phone -no-snapshot-load
)

echo Waiting for Android to finish booting...
adb wait-for-device

set /a TRIES=0
:wait_boot
set "BOOT="
for /f "usebackq tokens=1" %%B in (`adb shell getprop sys.boot_completed 2^>nul`) do set "BOOT=%%B"
if "%BOOT%"=="1" goto after_boot
set /a TRIES+=1
if %TRIES% GEQ 60 (
    echo Timed out waiting for boot property, continuing...
    goto after_boot
)
ping -n 3 127.0.0.1 >nul
goto wait_boot

:after_boot
call "%~dp0gradlew.bat" installRelease
if errorlevel 1 (
    echo.
    echo Build/install failed!
    popd
    pause
    exit /b 1
)

adb shell am force-stop com.omadometer.app
adb shell am start -n com.omadometer.app/.MainActivity

echo.
echo Done!
popd
pause