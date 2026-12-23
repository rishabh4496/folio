[CmdletBinding()]
param(
    [Parameter()]
    [string] $DeviceSerial = $env:FOLIO_DEVICE_SERIAL,

    [Parameter()]
    [string] $TcpIp,

    [Parameter()]
    [string] $Avd
)

$ErrorActionPreference = 'Stop'

if (($PSBoundParameters.ContainsKey('TcpIp') -or $PSBoundParameters.ContainsKey('Avd')) -and
    -not $PSBoundParameters.ContainsKey('DeviceSerial')) {
    $DeviceSerial = ''
}

$selectedModes = @()
if (-not [string]::IsNullOrWhiteSpace($DeviceSerial)) { $selectedModes += 'DeviceSerial' }
if (-not [string]::IsNullOrWhiteSpace($TcpIp)) { $selectedModes += 'TcpIp' }
if (-not [string]::IsNullOrWhiteSpace($Avd)) { $selectedModes += 'Avd' }
if ($selectedModes.Count -gt 1) {
    throw 'Choose only one of -DeviceSerial, -TcpIp, or -Avd.'
}

try {
    $adbCommand = Get-Command adb -ErrorAction Stop
} catch {
    throw 'adb is required. Install Android SDK Platform Tools and add adb to PATH.'
}
$adb = $adbCommand.Source

function Get-ReadyDevices {
    $lines = & $adb devices
    if ($LASTEXITCODE -ne 0) {
        throw 'adb devices failed. Check the Android SDK Platform Tools installation.'
    }
    foreach ($line in $lines) {
        if ($line -match '^\s*(\S+)\s+device\s*$') {
            $Matches[1]
        }
    }
}

function Get-DeviceState([string] $Serial) {
    $lines = & $adb devices
    if ($LASTEXITCODE -ne 0) {
        throw 'adb devices failed while waiting for the selected target.'
    }
    foreach ($line in $lines) {
        if ($line -match '^\s*(\S+)\s+(\S+)\s*$' -and $Matches[1] -eq $Serial) {
            return $Matches[2]
        }
    }
    return ''
}

function Get-AvdName([string] $Serial) {
    $lines = & $adb -s $Serial emu avd name 2>$null
    if ($LASTEXITCODE -ne 0 -or $lines.Count -eq 0) {
        return $null
    }
    $name = ([string]$lines[0]).Trim()
    if ([string]::IsNullOrWhiteSpace($name) -or $name -eq 'OK') {
        return $null
    }
    return $name
}

function Find-RunningAvd([string] $Name) {
    foreach ($serial in @(Get-ReadyDevices)) {
        if ($serial.StartsWith('emulator-', [StringComparison]::Ordinal)) {
            if ((Get-AvdName $serial) -eq $Name) {
                return $serial
            }
        }
    }
    return $null
}

function Wait-ForTarget([string] $Serial) {
    Write-Host "Waiting for $Serial to finish booting…"
    for ($attempt = 0; $attempt -lt 180; $attempt++) {
        $state = Get-DeviceState $Serial
        if ($state -eq 'unauthorized') {
            throw "Target '$Serial' is unauthorized. Approve this computer on the device and retry."
        }
        if ($state -eq 'device') {
            $bootCompleted = (& $adb -s $Serial shell getprop sys.boot_completed | Out-String).Trim()
            if ($LASTEXITCODE -eq 0 -and $bootCompleted -eq '1') {
                return
            }
        }
        Start-Sleep -Seconds 2
    }
    throw "Timed out waiting for '$Serial' to finish booting."
}

$deviceSerial = ''
if (-not [string]::IsNullOrWhiteSpace($TcpIp)) {
    if ($TcpIp -notmatch '^(\[[0-9A-Fa-f:.%]+\]|[A-Za-z0-9.-]+):([0-9]{1,5})$') {
        throw 'TCP/IP target must be HOST:PORT (IPv6 hosts must use brackets).'
    }
    $tcpPort = [int]$Matches[2]
    if ($tcpPort -lt 1 -or $tcpPort -gt 65535) {
        throw 'TCP/IP port must be between 1 and 65535.'
    }
    $connectOutput = & $adb connect $TcpIp 2>&1 | Out-String
    if ($LASTEXITCODE -ne 0 -or $connectOutput -match '(?i)failed|cannot connect') {
        throw "adb connect failed: $($connectOutput.Trim())"
    }
    Write-Host $connectOutput.Trim()
    $deviceSerial = $TcpIp
} elseif (-not [string]::IsNullOrWhiteSpace($Avd)) {
    if ($Avd -notmatch '^[A-Za-z0-9._ -]+$' -or $Avd.Trim() -ne $Avd) {
        throw 'AVD names may contain letters, numbers, spaces, dots, underscores, and hyphens; leading/trailing spaces are not allowed.'
    }
    $deviceSerial = Find-RunningAvd $Avd
    if ([string]::IsNullOrWhiteSpace($deviceSerial)) {
        $emulatorPath = ''
        $emulatorCommand = Get-Command emulator -ErrorAction SilentlyContinue
        if ($emulatorCommand) {
            $emulatorPath = $emulatorCommand.Source
        }
        if ([string]::IsNullOrWhiteSpace($emulatorPath)) {
            $sdkRoots = @($env:ANDROID_SDK_ROOT, $env:ANDROID_HOME)
            if ($env:LOCALAPPDATA) {
                $sdkRoots += Join-Path $env:LOCALAPPDATA 'Android\Sdk'
            }
            foreach ($sdkRoot in $sdkRoots | Where-Object { -not [string]::IsNullOrWhiteSpace($_) }) {
                $candidate = Join-Path $sdkRoot 'emulator\emulator.exe'
                if (Test-Path -LiteralPath $candidate -PathType Leaf) {
                    $emulatorPath = $candidate
                    break
                }
            }
        }
        if ([string]::IsNullOrWhiteSpace($emulatorPath)) {
            throw 'The Android emulator command was not found. Add the SDK emulator directory to PATH or ANDROID_SDK_ROOT.'
        }

        Write-Host "Starting installed emulator '$Avd'…"
        $quotedAvd = '"' + $Avd + '"'
        Start-Process -FilePath $emulatorPath -ArgumentList @('-avd', $quotedAvd) -WindowStyle Normal | Out-Null
        for ($attempt = 0; $attempt -lt 120; $attempt++) {
            $deviceSerial = Find-RunningAvd $Avd
            if (-not [string]::IsNullOrWhiteSpace($deviceSerial)) {
                break
            }
            Start-Sleep -Seconds 2
        }
        if ([string]::IsNullOrWhiteSpace($deviceSerial)) {
            throw "Timed out waiting for AVD '$Avd' to appear in adb."
        }
    }
} elseif (-not [string]::IsNullOrWhiteSpace($DeviceSerial)) {
    $deviceSerial = $DeviceSerial
} else {
    $readyDevices = @(Get-ReadyDevices)
    if ($readyDevices.Count -ne 1) {
        throw "Expected exactly one ready Android target; found $($readyDevices.Count). Pass -DeviceSerial, -TcpIp, or -Avd."
    }
    $deviceSerial = $readyDevices[0]
}

if ([string]::IsNullOrWhiteSpace($deviceSerial)) {
    throw 'No adb target was selected.'
}

Wait-ForTarget $deviceSerial
$deviceSdkText = (& $adb -s $deviceSerial shell getprop ro.build.version.sdk | Out-String).Trim()
if ($LASTEXITCODE -ne 0 -or $deviceSdkText -notmatch '^\d+$' -or [int]$deviceSdkText -lt 26) {
    throw "Selected target must run Android API 26 or newer; reported API: '$deviceSdkText'."
}

$repoRoot = Split-Path -Parent $PSScriptRoot
$apkDirectory = Join-Path $repoRoot 'app/build/outputs/apk/standard/debug'
$gradleWrapper = Join-Path $repoRoot 'gradlew.bat'

Push-Location $repoRoot
try {
    Write-Host "Building Folio standardDebug for $deviceSerial (API $deviceSdkText)…"
    & $gradleWrapper ':app:assembleStandardDebug'
    if ($LASTEXITCODE -ne 0) {
        throw "Gradle build failed with exit code $LASTEXITCODE."
    }
} finally {
    Pop-Location
}

$apkCandidates = @(Get-ChildItem -LiteralPath $apkDirectory -Filter '*-universal.apk' -File -ErrorAction SilentlyContinue)
if ($apkCandidates.Count -ne 1) {
    throw "Expected one standardDebug universal APK in '$apkDirectory'; found $($apkCandidates.Count)."
}
$apkPath = $apkCandidates[0].FullName

Write-Host 'Installing the debug APK while preserving app data…'
& $adb -s $deviceSerial install -r $apkPath
if ($LASTEXITCODE -ne 0) {
    throw "adb install failed with exit code $LASTEXITCODE."
}

Write-Host 'Launching Folio…'
& $adb -s $deviceSerial shell am start -n 'com.folio/com.folio.app.MainActivity'
if ($LASTEXITCODE -ne 0) {
    throw "Folio launch failed with exit code $LASTEXITCODE."
}

$scrcpyCommand = Get-Command scrcpy -ErrorAction SilentlyContinue
if ($scrcpyCommand) {
    Write-Host 'Opening the live preview in scrcpy…'
    Start-Process -FilePath $scrcpyCommand.Source -ArgumentList @(
        '--serial', $deviceSerial,
        '--video-codec=h265',
        '--max-fps=60',
        '--window-title="Folio 1.0 Live Preview"'
    ) -WindowStyle Normal | Out-Null
} else {
    Write-Host "scrcpy was not found; Folio is running on $deviceSerial without a desktop mirror."
}
