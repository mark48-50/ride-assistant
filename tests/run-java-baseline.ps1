$ErrorActionPreference = 'Stop'
$project = Split-Path -Parent $PSScriptRoot
$jdk = Get-ChildItem (Join-Path $project '.portable-jdk') -Directory |
    Where-Object { Test-Path (Join-Path $_.FullName 'bin\javac.exe') } | Select-Object -First 1
if (-not $jdk) { throw 'Portable JDK not found.' }
$output = New-Item -ItemType Directory -Force (Join-Path $project '.usb-build\migration-phase0\classes')
$production = Join-Path $project 'app\src\main\java\com\example\rideassistant'
$sources = 'SpeedPolicy', 'DialRange', 'DialMotion', 'SpeedForecast', 'FuelEstimate', 'MotionTrail', 'RouteSegments' |
    ForEach-Object { Join-Path $production "$_.java" }
$cases = Get-ChildItem $PSScriptRoot -Filter '*Test.java'
$golden = Join-Path $PSScriptRoot 'golden\GoldenMasterHarness.java'
& (Join-Path $jdk.FullName 'bin\javac.exe') -d $output.FullName @sources $cases.FullName $golden
if ($LASTEXITCODE) { throw "javac failed with exit code $LASTEXITCODE" }
$java = Join-Path $jdk.FullName 'bin\java.exe'
foreach ($case in $cases) {
    & $java -cp $output.FullName "com.example.rideassistant.$($case.BaseName)"
    if ($LASTEXITCODE) { throw "$($case.Name) failed with exit code $LASTEXITCODE" }
}
$actual = New-Item -ItemType Directory -Force (Join-Path $output.Parent.FullName 'golden-actual')
& $java -cp $output.FullName com.example.rideassistant.GoldenMasterHarness $actual.FullName
if ($LASTEXITCODE) { throw "GoldenMasterHarness failed with exit code $LASTEXITCODE" }
foreach ($name in 'fixes.csv', 'ride-trace.txt', 'gauge-trace.txt', 'summary.txt') {
    $expected = Join-Path $PSScriptRoot "golden\$name"
    $result = Join-Path $actual.FullName $name
    if (((Get-Content $expected) -join "`n") -cne ((Get-Content $result) -join "`n")) {
        throw "Golden ride differs from $expected. Actual result is at $result."
    }
}
Write-Output "All four golden-master fixtures matched. Results: $($actual.FullName)"
