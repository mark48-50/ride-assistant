param(
    [Parameter(Mandatory = $true)][string]$ApkPath,
    [string]$OutputDirectory = '.usb-build\speedometer-evidence'
)

$ErrorActionPreference = 'Stop'
$apk = (Resolve-Path -LiteralPath $ApkPath).Path
$output = [System.IO.Path]::GetFullPath((Join-Path (Get-Location) $OutputDirectory))
$buildTools = Join-Path (Get-Location) '.android-sdk\build-tools\34.0.0'
$aapt = Join-Path $buildTools 'aapt.exe'
$dexdump = Join-Path $buildTools 'dexdump.exe'
if (-not (Test-Path $aapt) -or -not (Test-Path $dexdump)) {
    throw 'Android build-tools 34.0.0 are required in the project .android-sdk folder.'
}
New-Item -ItemType Directory -Force -Path $output | Out-Null

Get-FileHash -LiteralPath $apk -Algorithm SHA256 |
    Format-List Path, Hash | Out-File (Join-Path $output 'apk-hash.txt')
& $aapt dump badging $apk | Out-File (Join-Path $output 'manifest-badging.txt')
if ($LASTEXITCODE -ne 0) { throw 'Could not read APK manifest.' }

$members = @(& tar -tf $apk | Where-Object { $_ -match '^classes\d*\.dex$' })
if ($LASTEXITCODE -ne 0 -or $members.Count -eq 0) { throw 'No DEX files found in APK.' }
$patterns = 'requestLocationUpdates|FusedLocationProviderClient|getSpeed:\(\)F|getAccuracy:\(\)F|ValueAnimator;\.setDuration|DecelerateInterpolator|postInvalidate'
$hits = Join-Path $output 'location-and-animation-hits.txt'
Set-Content -LiteralPath $hits -Value ''
foreach ($member in $members) {
    & tar -xf $apk -C $output $member
    if ($LASTEXITCODE -ne 0) { throw "Could not extract $member" }
    $dexPath = Join-Path $output $member
    $dumpPath = "$dexPath.txt"
    & $dexdump -d $dexPath | Out-File -Encoding utf8 $dumpPath
    if ($LASTEXITCODE -ne 0) { throw "Could not disassemble $member" }
    Add-Content -LiteralPath $hits -Value "`n### $member"
    & rg -n $patterns $dumpPath | Select-Object -First 120 |
        Add-Content -LiteralPath $hits
}
Write-Output "APK evidence written to $output"
Write-Output 'Inspect location-and-animation-hits.txt, then search the DEX text near relevant offsets.'
