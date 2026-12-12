#Requires -Version 5.1
<#
.SYNOPSIS
  Runs the six standalone Java checks and the golden-master harness against the ORIGINAL Java code.

.DESCRIPTION
  The Java sources no longer live in the working tree. This script exports them from the
  `java-baseline` git tag (git archive), compiles them with the JDK, runs the checks, and compares
  the harness output with the fixtures in tests/golden of the CURRENT tree. Those fixtures are the
  specification; the Kotlin code is held to the same files by GoldenMasterTest.

  JDK: -JavaHome, else $env:JAVA_HOME, else a .portable-jdk folder in the repo or one or two levels up.
  Nothing is written inside the repository except .usb-build/java-baseline-run (git-ignored).
#>
param(
    [string]$JavaHome = $env:JAVA_HOME,
    [string]$Tag = 'java-baseline'
)
$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent $PSScriptRoot

if (-not $JavaHome) {
    foreach ($base in $repo, (Split-Path -Parent $repo), (Split-Path -Parent (Split-Path -Parent $repo))) {
        $found = Get-ChildItem (Join-Path $base '.portable-jdk') -Directory -ErrorAction SilentlyContinue |
            Where-Object { Test-Path (Join-Path $_.FullName 'bin\javac.exe') } | Select-Object -First 1
        if ($found) { $JavaHome = $found.FullName; break }
    }
}
if (-not $JavaHome -or -not (Test-Path (Join-Path $JavaHome 'bin\javac.exe'))) {
    throw 'No JDK found. Pass -JavaHome or set JAVA_HOME.'
}
$javac = Join-Path $JavaHome 'bin\javac.exe'
$java = Join-Path $JavaHome 'bin\java.exe'

$run = Join-Path $repo '.usb-build\java-baseline-run'
if (Test-Path $run) { Remove-Item $run -Recurse -Force }
New-Item -ItemType Directory -Force $run | Out-Null

# Export only what the checks need, exactly as tagged.
$zip = Join-Path $run 'baseline.zip'
git -C $repo archive --format=zip -o $zip $Tag app/src/main/java tests
if ($LASTEXITCODE) { throw "git archive of tag '$Tag' failed" }
$src = Join-Path $run 'src'
Expand-Archive $zip $src

$production = Join-Path $src 'app\src\main\java\com\example\rideassistant'
$tests = Join-Path $src 'tests'
$classes = New-Item -ItemType Directory -Force (Join-Path $run 'classes')
$sources = 'SpeedPolicy', 'DialRange', 'DialMotion', 'SpeedForecast', 'FuelEstimate', 'MotionTrail', 'RouteSegments' |
    ForEach-Object { Join-Path $production "$_.java" }
$cases = Get-ChildItem $tests -Filter '*Test.java'
$harness = Join-Path $tests 'golden\GoldenMasterHarness.java'
& $javac -d $classes.FullName @sources $cases.FullName $harness
if ($LASTEXITCODE) { throw "javac failed with exit code $LASTEXITCODE" }

foreach ($case in $cases) {
    & $java -cp $classes.FullName "com.example.rideassistant.$($case.BaseName)"
    if ($LASTEXITCODE) { throw "$($case.Name) failed with exit code $LASTEXITCODE" }
}

$actual = New-Item -ItemType Directory -Force (Join-Path $run 'golden-actual')
& $java -cp $classes.FullName com.example.rideassistant.GoldenMasterHarness $actual.FullName
if ($LASTEXITCODE) { throw "GoldenMasterHarness failed with exit code $LASTEXITCODE" }
foreach ($name in 'fixes.csv', 'ride-trace.txt', 'gauge-trace.txt', 'summary.txt') {
    $expected = Join-Path $PSScriptRoot "golden\$name"
    $result = Join-Path $actual.FullName $name
    if (((Get-Content $expected) -join "`n") -cne ((Get-Content $result) -join "`n")) {
        throw "Golden ride differs from $expected. Actual result is at $result."
    }
}
Write-Output "Tag '$Tag': six Java checks passed. All four golden-master fixtures matched. Results: $($actual.FullName)"
