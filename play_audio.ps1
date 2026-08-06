param(
    [string]$FilePath
)

if (-not (Test-Path $FilePath)) {
    exit
}

Add-Type -AssemblyName presentationCore
$player = New-Object System.Windows.Media.MediaPlayer
$player.Open([System.Uri](Resolve-Path $FilePath).Path)
$player.Play()

# Wait for media to load duration
$timeout = 0
while (-not $player.NaturalDuration.HasTimeSpan -and $timeout -lt 50) {
    Start-Sleep -m 100
    $timeout++
}

if ($player.NaturalDuration.HasTimeSpan) {
    $durationMs = $player.NaturalDuration.TimeSpan.TotalMilliseconds
    $sleepSec = [math]::Ceiling($durationMs / 1000) + 1
    Start-Sleep -s $sleepSec
} else {
    # Fallback sleep
    Start-Sleep -s 4
}
