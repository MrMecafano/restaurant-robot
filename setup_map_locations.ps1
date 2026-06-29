# Restaurant Robot - Map Location Setup
# Drive robot to each spot, press Enter to save position.
# Run: cd C:\Users\mecaf\RobotSample && .\setup_map_locations.ps1

$ADB = "C:\Users\mecaf\AppData\Local\Android\Sdk\platform-tools\adb.exe"
$MAP_NAME = "newmap-0617160744"
$PLACE_JSON_PATH = "/mnt/sdcard/robot/map/$MAP_NAME/place.json"
$TEMP_FILE = "$env:TEMP\place_robot.json"

$LOCATIONS = @(
    @{ name = "entrance"; label = "ENTRANCE (Home Position)" },
    @{ name = "table_1";  label = "TABLE 1" },
    @{ name = "table_2";  label = "TABLE 2" },
    @{ name = "table_3";  label = "TABLE 3" },
    @{ name = "table_4";  label = "TABLE 4" },
    @{ name = "table_5";  label = "TABLE 5" },
    @{ name = "table_6";  label = "TABLE 6" }
)

function Get-RobotPosition {
    & $ADB logcat -c 2>$null
    Start-Sleep -Milliseconds 1500
    $lines = @(& $ADB logcat -d -s StatusManager 2>$null)

    for ($i = 0; $i -lt $lines.Count; $i++) {
        if ($lines[$i] -match "navi_pose") {
            $combined = $lines[$i]
            if ($i + 1 -lt $lines.Count) { $combined += " " + $lines[$i + 1] }
            $px  = [regex]::Match($combined, '"px"\s*:\s*([-\d.E+]+)').Groups[1].Value
            $py  = [regex]::Match($combined, '"py"\s*:\s*([-\d.E+]+)').Groups[1].Value
            $pth = [regex]::Match($combined, '"theta"\s*:\s*([-\d.E+]+)').Groups[1].Value
            if ($px -and $py -and $pth) {
                return @{ x = [double]$px; y = [double]$py; theta = [double]$pth }
            }
        }
    }

    $lines2 = @(& $ADB logcat -d 2>$null)
    for ($i = 0; $i -lt $lines2.Count; $i++) {
        if ($lines2[$i] -match "navi_pose") {
            $combined = $lines2[$i]
            if ($i + 1 -lt $lines2.Count) { $combined += " " + $lines2[$i + 1] }
            $px  = [regex]::Match($combined, '"px"\s*:\s*([-\d.E+]+)').Groups[1].Value
            $py  = [regex]::Match($combined, '"py"\s*:\s*([-\d.E+]+)').Groups[1].Value
            $pth = [regex]::Match($combined, '"theta"\s*:\s*([-\d.E+]+)').Groups[1].Value
            if ($px -and $py -and $pth) {
                return @{ x = [double]$px; y = [double]$py; theta = [double]$pth }
            }
        }
    }

    return $null
}

function New-PlaceEntry($locName, $x, $y, $theta) {
    $id = [guid]::NewGuid().ToString("N")
    return [ordered]@{
        id             = $id
        icon_url       = ""
        type           = 0
        status         = 0
        theta          = $theta
        x              = $x
        y              = $y
        time           = "0"
        name           = @{ en_US = $locName }
        alaias         = @{}
        ignoreDistance = $false
        safeDistance   = 10
    }
}

Write-Host ""
Write-Host "==================================================" -ForegroundColor Cyan
Write-Host "  Restaurant Robot - Map Location Setup" -ForegroundColor Cyan
Write-Host "==================================================" -ForegroundColor Cyan
Write-Host ""

$devices = & $ADB devices 2>$null
if (-not ($devices | Select-String "ZTT46P1000FX")) {
    Write-Host "ERROR: Robot not found via ADB. Connect USB cable." -ForegroundColor Red
    Read-Host "Press Enter to exit"
    exit 1
}
Write-Host "Robot connected." -ForegroundColor Green
Write-Host ""

Write-Host "Downloading current map locations..." -ForegroundColor Yellow
& $ADB pull $PLACE_JSON_PATH $TEMP_FILE 2>$null
if (-not (Test-Path $TEMP_FILE)) {
    Write-Host "ERROR: Could not pull place.json from robot." -ForegroundColor Red
    exit 1
}

$jsonRaw = Get-Content $TEMP_FILE -Raw -Encoding UTF8
$places  = [System.Collections.ArrayList]($jsonRaw | ConvertFrom-Json)
Write-Host "Loaded $($places.Count) existing map points." -ForegroundColor Green
Write-Host ""

$savedCount = 0

foreach ($loc in $LOCATIONS) {
    $locName = $loc.name
    $label   = $loc.label

    Write-Host "--------------------------------------------------" -ForegroundColor DarkGray
    Write-Host "  Next: $label" -ForegroundColor White
    Write-Host ""
    Write-Host "  Drive robot to the $label position." -ForegroundColor Yellow
    Write-Host "  When robot is at the spot, press Enter." -ForegroundColor Yellow
    Write-Host ""
    Read-Host "  [ ENTER when robot is at $label ]" | Out-Null

    Write-Host "  Reading position..." -ForegroundColor Cyan
    $pos = Get-RobotPosition

    if ($null -eq $pos) {
        Write-Host "  WARN: Could not read position from logcat." -ForegroundColor Red
        $manual = Read-Host "  Enter manually as x,y,theta (or Enter to skip)"
        if ($manual -match "([-\d.]+),([-\d.]+),([-\d.]+)") {
            $pos = @{ x = [double]$Matches[1]; y = [double]$Matches[2]; theta = [double]$Matches[3] }
        } else {
            Write-Host "  Skipping $label." -ForegroundColor Red
            continue
        }
    }

    Write-Host ("  Position: x={0:F4}  y={1:F4}  theta={2:F4}" -f $pos.x, $pos.y, $pos.theta) -ForegroundColor Green

    $toRemove = @($places | Where-Object { $_.name.en_US -eq $locName })
    foreach ($r in $toRemove) { $places.Remove($r) | Out-Null }

    $entry = New-PlaceEntry $locName $pos.x $pos.y $pos.theta
    $places.Add($entry) | Out-Null

    Write-Host "  Saved: $label" -ForegroundColor Green
    $savedCount++
    Write-Host ""
}

if ($savedCount -eq 0) {
    Write-Host "No locations saved. Exiting." -ForegroundColor Red
    exit 1
}

Write-Host "==================================================" -ForegroundColor Cyan
Write-Host "  Saving $savedCount location(s) to robot..." -ForegroundColor Cyan

$json = $places | ConvertTo-Json -Depth 10 -Compress
if (-not $json.StartsWith("[")) { $json = "[$json]" }
[System.IO.File]::WriteAllText($TEMP_FILE, $json, [System.Text.Encoding]::UTF8)

& $ADB push $TEMP_FILE $PLACE_JSON_PATH
if ($LASTEXITCODE -eq 0) {
    Write-Host "  place.json updated on robot!" -ForegroundColor Green
} else {
    Write-Host "  ERROR: ADB push failed." -ForegroundColor Red
    Read-Host "Press Enter to exit"
    exit 1
}

Write-Host ""
Write-Host "==================================================" -ForegroundColor Green
Write-Host "  DONE! $savedCount location(s) saved." -ForegroundColor Green
Write-Host ""
Write-Host "  Restart the robot app (or reboot the robot)" -ForegroundColor White
Write-Host "  then test navigation from the table grid." -ForegroundColor White
Write-Host "==================================================" -ForegroundColor Green
Write-Host ""
Read-Host "Press Enter to exit"
