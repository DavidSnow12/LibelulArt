param(
    [string]$TestClass = "com.animation.libelulart.ui.EditorTimelineCanvasFlowsTest#highStressEditorSession_keepsCanvasFramesTimelineAndToolsStable",
    [int]$TimeoutSeconds = 90
)

$ErrorActionPreference = "Stop"

function Get-AndroidSdkPath {
    $localPropertiesPath = Join-Path $PSScriptRoot "..\local.properties"
    if (Test-Path $localPropertiesPath) {
        foreach ($line in Get-Content -Path $localPropertiesPath) {
            if ($line -match "^sdk\.dir=(.+)$") {
                return $Matches[1].Trim() -replace "\\:", ":"
            }
        }
    }

    if ($env:ANDROID_SDK_ROOT) {
        return $env:ANDROID_SDK_ROOT
    }

    if ($env:ANDROID_HOME) {
        return $env:ANDROID_HOME
    }

    throw "Android SDK path not found in local.properties, ANDROID_SDK_ROOT, or ANDROID_HOME."
}

function Get-AdbPath {
    $sdkPath = Get-AndroidSdkPath
    $adbPath = Join-Path $sdkPath "platform-tools\adb.exe"
    if (-not (Test-Path $adbPath)) {
        throw "adb was not found at $adbPath"
    }
    return $adbPath
}

$adbPath = Get-AdbPath
$methodName = ($TestClass -split "#")[-1]
$stdoutPath = [System.IO.Path]::GetTempFileName()
$stderrPath = [System.IO.Path]::GetTempFileName()

try {
    & $adbPath logcat -c | Out-Null

    $deviceList = & $adbPath devices
    if ($LASTEXITCODE -ne 0) {
        throw "adb devices failed."
    }
    if (-not ($deviceList | Select-String "`tdevice$")) {
        throw "No authorized Android device is connected."
    }

    $arguments = @(
        "shell",
        "am",
        "instrument",
        "-w",
        "-r",
        "-e",
        "class",
        $TestClass,
        "-e",
        "libelulart.runStressUi",
        "true",
        "com.animation.libelulart.test/androidx.test.runner.AndroidJUnitRunner"
    )

    $instrumentProcess = Start-Process `
        -FilePath $adbPath `
        -ArgumentList $arguments `
        -PassThru `
        -NoNewWindow `
        -RedirectStandardOutput $stdoutPath `
        -RedirectStandardError $stderrPath

    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    $totalLogLine = $null

    while ((Get-Date) -lt $deadline) {
        Start-Sleep -Milliseconds 750
        $stressLog = & $adbPath logcat -d -s LibelulArtStress:I *:S 2>$null
        $totalLogLine = $stressLog | Select-String "\[$([regex]::Escape($methodName))\] total="
        if ($totalLogLine) {
            break
        }
        if ($instrumentProcess.HasExited) {
            break
        }
    }

    if ($totalLogLine) {
        if (-not $instrumentProcess.HasExited) {
            Stop-Process -Id $instrumentProcess.Id -Force
        }
        & $adbPath shell am force-stop com.animation.libelulart.test | Out-Null
        & $adbPath shell am force-stop com.animation.libelulart | Out-Null
        Write-Output $totalLogLine.Line.Trim()
        exit 0
    }

    if (-not $instrumentProcess.HasExited) {
        Stop-Process -Id $instrumentProcess.Id -Force
    }

    $stdoutContent = if (Test-Path $stdoutPath) { Get-Content -Path $stdoutPath -Raw } else { "" }
    $stderrContent = if (Test-Path $stderrPath) { Get-Content -Path $stderrPath -Raw } else { "" }
    $recentStressLog = (& $adbPath logcat -d -s LibelulArtStress:I *:S 2>$null) -join [Environment]::NewLine

    & $adbPath shell am force-stop com.animation.libelulart.test | Out-Null
    & $adbPath shell am force-stop com.animation.libelulart | Out-Null

    throw @"
Stress direct run did not emit a completion log within ${TimeoutSeconds}s.
stdout:
$stdoutContent

stderr:
$stderrContent

stress log:
$recentStressLog
"@
}
finally {
    Remove-Item -Path $stdoutPath, $stderrPath -ErrorAction SilentlyContinue
}
