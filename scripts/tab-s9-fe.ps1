# Launches a local Android Emulator matching the Samsung Galaxy Tab S9 FE (2304x1440, 249 dpi)
# and installs the newest compatible Notely APK (or a local .apk passed via -Apk).
# Usage: .\scripts\tab-s9-fe.ps1 [-Apk path\to\app.apk]
param(
    [string]$Apk = ""
)

$ErrorActionPreference = "Stop"

$AvdName = "Galaxy_Tab_S9_FE"
$ApiLevel = "34"
$Repo = "pwpp08/notes-app"

# Locate Android SDK
$Sdk = $env:ANDROID_HOME
if (-not $Sdk) { $Sdk = $env:ANDROID_SDK_ROOT }
if (-not $Sdk) { $Sdk = Join-Path $env:LOCALAPPDATA "Android\Sdk" }

if (-not $Sdk -or -not (Test-Path $Sdk)) {
    throw "Android SDK not found. Set ANDROID_HOME or install Android Studio / Command Line Tools."
}

$SdkManager = Join-Path $Sdk "cmdline-tools\latest\bin\sdkmanager.bat"
$AvdManager = Join-Path $Sdk "cmdline-tools\latest\bin\avdmanager.bat"
$Emulator   = Join-Path $Sdk "emulator\emulator.exe"
$Adb        = Join-Path $Sdk "platform-tools\adb.exe"

foreach ($Tool in @($SdkManager, $AvdManager, $Emulator, $Adb)) {
    if (-not (Test-Path $Tool)) {
        throw "Missing required SDK tool: $Tool. Install cmdline-tools, emulator, and platform-tools via Android Studio SDK Manager."
    }
}

# Match host CPU architecture
if ($env:PROCESSOR_ARCHITECTURE -eq "ARM64") {
    $Abi = "arm64-v8a"
} else {
    $Abi = "x86_64"
}
$SysImg = "system-images;android-$ApiLevel;google_apis;$Abi"
$SysImgPath = Join-Path $Sdk "system-images\android-$ApiLevel\google_apis\$Abi"

if (-not (Test-Path $SysImgPath)) {
    Write-Host "Installing $SysImg..."
    "y`n" * 20 | & $SdkManager --licenses | Out-Null
    & $SdkManager $SysImg
}

$AvdDir = Join-Path $env:USERPROFILE ".android\avd\$AvdName.avd"
$ConfigIni = Join-Path $AvdDir "config.ini"

if (-not (Test-Path $AvdDir)) {
    Write-Host "Creating AVD $AvdName..."
    "no" | & $AvdManager create avd -n $AvdName -k $SysImg --force
}

# Apply exact Galaxy Tab S9 FE hardware/screen settings
$Props = [ordered]@{
    "hw.lcd.width"            = "2304"
    "hw.lcd.height"           = "1440"
    "hw.lcd.density"          = "249"
    "hw.initialOrientation"   = "landscape"
    "hw.ramSize"              = "6144"
    "disk.dataPartition.size" = "8G"
    "hw.keyboard"             = "yes"
    "hw.gpu.enabled"          = "yes"
    "hw.gpu.mode"             = "auto"
}

$Lines = @()
if (Test-Path $ConfigIni) {
    $Lines = [System.Collections.Generic.List[string]](Get-Content $ConfigIni)
} else {
    $Lines = New-Object System.Collections.Generic.List[string]
}

foreach ($Key in $Props.Keys) {
    $Val = $Props[$Key]
    $Updated = $false
    for ($i = 0; $i -lt $Lines.Count; $i++) {
        if ($Lines[$i] -like "$Key=*") {
            $Lines[$i] = "$Key=$Val"
            $Updated = $true
            break
        }
    }
    if (-not $Updated) {
        $Lines.Add("$Key=$Val")
    }
}
Set-Content -Path $ConfigIni -Value $Lines -Encoding ASCII

# Boot emulator if none is running
$Devices = & $Adb devices | Select-String "\tdevice$"
if (-not $Devices) {
    Write-Host "Starting $AvdName..."
    Start-Process -FilePath $Emulator -ArgumentList "-avd", $AvdName, "-no-snapshot-load" | Out-Null
    & $Adb wait-for-device
}

Write-Host "Waiting for Android to finish booting..."
while (((& $Adb shell getprop sys.boot_completed) -join "").Trim() -ne "1") {
    Start-Sleep -Seconds 2
}

$TempApk = $null
try {
    if ($Apk) {
        if (-not (Test-Path $Apk)) {
            throw "APK not found: $Apk"
        }
        $ApkPath = (Resolve-Path $Apk).Path
        $Base = Split-Path $ApkPath -Leaf
        if ($Base -match "test|debug") {
            $Pkg = "io.github.pwpp08.notes.test"
        } else {
            $Pkg = "io.github.pwpp08.notes"
        }
    } else {
        $TempApk = Join-Path ([System.IO.Path]::GetTempPath()) "notely-tab-s9-fe.apk"
        $ApkPath = $TempApk
        if ($Abi -eq "arm64-v8a") {
            $Url = "https://github.com/$Repo/releases/latest/download/notes.apk"
            $Pkg = "io.github.pwpp08.notes"
        } else {
            # Release builds only bundle ARM ABIs; x86_64 emulators use the newest test-* APK (includes x86_64).
            $Releases = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/releases?per_page=10"
            $Asset = $Releases | ForEach-Object { $_.assets } | Where-Object { $_.name -like "notes-test-*.apk" } | Select-Object -First 1
            if (-not $Asset) {
                throw "Could not find a notes-test-*.apk release asset in $Repo."
            }
            $Url = $Asset.browser_download_url
            $Pkg = "io.github.pwpp08.notes.test"
        }
        Write-Host "Downloading $Url..."
        Invoke-WebRequest -Uri $Url -OutFile $ApkPath -UseBasicParsing
    }

    Write-Host "Installing $(Split-Path $ApkPath -Leaf)..."
    & $Adb install -r $ApkPath

    Write-Host "Launching Notely ($Pkg)..."
    & $Adb shell am start -n "$Pkg/io.github.pwpp08.notes.MainActivity"
} finally {
    if ($TempApk -and (Test-Path $TempApk)) {
        Remove-Item -Path $TempApk -Force -ErrorAction SilentlyContinue
    }
}
