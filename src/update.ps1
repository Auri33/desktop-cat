$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
Import-Module "$PSHOME/Modules/Microsoft.PowerShell.Utility/Microsoft.PowerShell.Utility.psd1"
Import-Module "$PSHOME/Modules/Microsoft.PowerShell.Management/Microsoft.PowerShell.Management.psd1"
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
$repo = $env:DESKTOP_CAT_UPDATE_REPO
$version = [version]$env:DESKTOP_CAT_UPDATE_VERSION
$exe = $env:DESKTOP_CAT_UPDATE_EXE
$headers = @{ Accept = 'application/vnd.github+json'; 'User-Agent' = 'DesktopCat-Updater' }

function Find-Update {
    $release = Invoke-RestMethod -Uri "https://api.github.com/repos/$repo/releases/latest" -Headers $headers -TimeoutSec 30
    if ($release.tag_name -notmatch '^v(\d+\.\d+\.\d+)$') { throw 'Invalid release version' }
    if ([version]$Matches[1] -le $version) { return }
    $asset = $release.assets | Where-Object { $_.name -ceq 'desktop-cat.exe' } | Select-Object -First 1
    $expectedUrl = "https://github.com/$repo/releases/download/$($release.tag_name)/desktop-cat.exe"
    if ($asset.browser_download_url -cne $expectedUrl -or
        $asset.digest -notmatch '^sha256:([a-f0-9]{64})$' -or
        $asset.size -lt 1 -or $asset.size -gt 25MB) { throw 'Invalid Windows release asset' }
    $asset
}

if ($env:DESKTOP_CAT_UPDATE_TITLE) {
    Add-Type -AssemblyName System.Windows.Forms
    $title = $env:DESKTOP_CAT_UPDATE_TITLE
    try {
        $asset = Find-Update
        if ($asset) {
            $releasePage = $asset.browser_download_url.Replace('/releases/download/', '/releases/tag/') -replace '/desktop-cat\.exe$', ''
            $choice = [Windows.Forms.MessageBox]::Show($env:DESKTOP_CAT_UPDATE_AVAILABLE,$title,'YesNo','Information')
            if ($choice -eq 'Yes') { Start-Process $releasePage }
        } else {
            [void][Windows.Forms.MessageBox]::Show($env:DESKTOP_CAT_UPDATE_LATEST,$title,'OK','Information')
        }
    } catch {
        [void][Windows.Forms.MessageBox]::Show($env:DESKTOP_CAT_UPDATE_FAILED,$title,'OK','Warning')
    }
    return
}

$parent = [Diagnostics.Process]::GetProcessById([int]$env:DESKTOP_CAT_UPDATE_PID)
$installedHash = (Get-FileHash -LiteralPath $exe -Algorithm SHA256).Hash
while (!$parent.HasExited) {
    $staged = $null
    $backup = $null
    try {
        $asset = Find-Update
        if ($asset) {
            $staged = "$exe.$([Guid]::NewGuid().ToString('N')).download"
            $backup = "$staged.backup"
            Invoke-WebRequest -UseBasicParsing -Uri $asset.browser_download_url -OutFile $staged -TimeoutSec 120
            if ((Get-Item -LiteralPath $staged).Length -ne $asset.size -or
                (Get-FileHash -LiteralPath $staged -Algorithm SHA256).Hash -ine $asset.digest.Substring(7)) {
                throw 'GitHub release asset failed verification'
            }
            $parent.WaitForExit()
            $lock = [IO.FileStream]::new("$exe.update.lock", [IO.FileMode]::OpenOrCreate,
                [IO.FileAccess]::Write, [IO.FileShare]::None, 1, [IO.FileOptions]::DeleteOnClose)
            try {
                if ((Get-FileHash -LiteralPath $exe -Algorithm SHA256).Hash -ne $installedHash) { return }
                [IO.File]::Replace($staged, $exe, $backup)
                Remove-Item -LiteralPath $backup -ErrorAction SilentlyContinue
            } finally {
                $lock.Dispose()
            }
            return
        }
    } catch {
        try {
            $logDirectory = Join-Path $env:LOCALAPPDATA DesktopCat
            [void][IO.Directory]::CreateDirectory($logDirectory)
            [IO.File]::WriteAllText((Join-Path $logDirectory update.log),$_.Exception.Message)
        } catch {
            # Diagnostics must not interrupt the updater.
        }
    } finally {
        if ($staged) { Remove-Item -LiteralPath $staged -ErrorAction SilentlyContinue }
    }
    if ($parent.WaitForExit(21600000)) { break }
}
