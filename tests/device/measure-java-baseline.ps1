param(
    [string]$Adb = 'C:\adb\adb.exe',
    [string]$ReplayScript,
    [int]$ColdRuns = 5,
    [int]$TraceSeconds = 30
)
$ErrorActionPreference = 'Stop'
$package = 'com.example.rideassistant'
$project = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$output = New-Item -ItemType Directory -Force (Join-Path $project '.usb-build\migration-phase0\device')
function Invoke-Adb {
    & $Adb @args
    if ($LASTEXITCODE) { throw "adb $($args[0]) failed with exit code $LASTEXITCODE" }
}
Invoke-Adb shell dumpsys package $package | Select-String 'versionName=|versionCode=' |
    Set-Content (Join-Path $output.FullName 'build.txt')
if (Invoke-Adb shell dumpsys window policy | Select-String '\bshowing=true\b|\bmIsShowing=true\b') {
    throw 'Phone is locked. Unlock it before measuring dashboard startup.'
}
if (Invoke-Adb shell dumpsys activity services $package | Select-String 'SpeedService|LocalPlaybackService') {
    throw 'End the current ride and stop local playback before measuring cold startup.'
}
for ($run = 1; $run -le $ColdRuns; $run++) {
    Invoke-Adb shell am start -S -W -n "$package/.MainActivity" |
        Tee-Object -FilePath (Join-Path $output.FullName "startup-$run.txt")
}
Invoke-Adb shell dumpsys meminfo $package | Set-Content (Join-Path $output.FullName 'memory.txt')
Invoke-Adb shell dumpsys display | Set-Content (Join-Path $output.FullName 'display.txt')
if (-not $ReplayScript) {
    Write-Output 'Startup and memory collected. Supply a synthetic device replay script for frame times and Perfetto.'
    return
}
$replay = (Resolve-Path -LiteralPath $ReplayScript).Path
$trace = "/data/misc/perfetto-traces/ride-phase0-$([DateTimeOffset]::UtcNow.ToUnixTimeSeconds()).perfetto-trace"
Invoke-Adb shell dumpsys gfxinfo $package reset | Out-Null
Invoke-Adb shell perfetto --background-wait -o $trace -t "${TraceSeconds}s" sched freq idle gfx view wm
$timer = [System.Diagnostics.Stopwatch]::StartNew()
try {
    & $replay
    if (-not $?) { throw 'The device replay failed.' }
    Invoke-Adb shell dumpsys gfxinfo $package framestats | Set-Content (Join-Path $output.FullName 'frames.txt')
} finally {
    while ($timer.Elapsed.TotalSeconds -lt ($TraceSeconds + 1)) { Start-Sleep -Seconds 1 }
    Invoke-Adb pull $trace (Join-Path $output.FullName 'gauge.perfetto-trace')
    Invoke-Adb shell rm $trace
}
