# Current Ride Assistant release checks (v0.9.5 onward).
# Run with a JDK (JAVA_HOME or java/javac on PATH). The old golden
# migration harness is preserved as a historical version-specific fixture.
$ErrorActionPreference = 'Stop'
$project = Split-Path -Parent $PSScriptRoot
$jdk = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin' } else { $null }
if ($jdk -and (Test-Path (Join-Path $jdk 'javac.exe'))) {
    $javac = Join-Path $jdk 'javac.exe'
    $java = Join-Path $jdk 'java.exe'
} else {
    $javac = (Get-Command javac -ErrorAction Stop).Source
    $java = (Get-Command java -ErrorAction Stop).Source
}
$output = New-Item -ItemType Directory -Force (Join-Path $project '.usb-build\release-checks\classes')
$production = Join-Path $project 'app\src\main\java\com\example\rideassistant'
$sources = 'SpeedPolicy', 'DialRange', 'DialMotion', 'GpsStatus', 'RetiredPreferences', 'MileageCalc', 'FuelEstimate', 'MotionTrail', 'RouteSegments' |
    ForEach-Object { Join-Path $production "$_.java" }
$current = Get-ChildItem (Join-Path $project 'app\src\test\java\com\example\rideassistant') -Filter '*Test.java'
$legacyStillApplicable = 'FuelEstimateTest.java', 'MotionTrailTest.java', 'RouteSegmentsTest.java' |
    ForEach-Object { Get-Item (Join-Path $PSScriptRoot $_) }
$cases = @($current) + @($legacyStillApplicable)
& $javac -d $output.FullName @sources $cases.FullName
if ($LASTEXITCODE) { throw "javac failed with exit code $LASTEXITCODE" }
foreach ($case in $cases) {
    & $java -cp $output.FullName "com.example.rideassistant.$($case.BaseName)"
    if ($LASTEXITCODE) { throw "$($case.Name) failed with exit code $LASTEXITCODE" }
}
Write-Output "All $($cases.Count) applicable Java release programs passed."
