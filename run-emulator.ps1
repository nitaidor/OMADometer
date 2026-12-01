if (-not (Test-Path "omadometer-release.jks")) {
    Write-Host "Error: 'omadometer-release.jks' not found in the project root." -ForegroundColor Red
    Write-Host "Generate a keystore first (see README.md), or use '.\gradlew.bat installDebug' for debug builds." -ForegroundColor Yellow
    exit 1
}

$pw = Read-Host "Keystore password (hidden)" -AsSecureString
$plainPw = [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($pw))
$env:SIGNING_KEYSTORE_PATH = (Resolve-Path "omadometer-release.jks").Path
$env:SIGNING_KEYSTORE_PASSWORD = $plainPw
$env:SIGNING_KEY_ALIAS = "omadometer"
$env:SIGNING_KEY_PASSWORD = $plainPw

$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
$connected = (& $adb devices) -match "\tdevice$"
if (-not $connected) {
    Write-Host "Starting emulator 'medium_phone'..." -ForegroundColor Cyan
    if (Get-Command "android" -ErrorAction SilentlyContinue) {
        android emulator start medium_phone
    } else {
        Start-Process -FilePath "$env:LOCALAPPDATA\Android\Sdk\emulator\emulator.exe" -ArgumentList "-avd", "medium_phone"
    }
    Write-Host "Waiting for Android to finish booting..." -ForegroundColor Cyan
    & $adb wait-for-device
    while (((& $adb shell getprop sys.boot_completed) -join "").Trim() -ne "1") {
        Start-Sleep -Seconds 2
    }
}

.\gradlew.bat installRelease
if ($LASTEXITCODE -ne 0) {
    Write-Host "Build/install failed!" -ForegroundColor Red
    exit $LASTEXITCODE
}

& $adb shell am force-stop com.omadometer.app
& $adb shell am start -n com.omadometer.app/.MainActivity