$ErrorActionPreference = 'Stop'
$backend = Join-Path $PSScriptRoot '..\backend'
$prompted = $false
$previousConsoleEncoding = [Console]::OutputEncoding
$previousOutputEncoding = $OutputEncoding
$previousGradleOpts = $env:GRADLE_OPTS
Push-Location $backend
try {
    # Gradle's wrapper and the spawned Java process both write to this terminal.
    $utf8 = [System.Text.UTF8Encoding]::new($false)
    [Console]::OutputEncoding = $utf8
    $OutputEncoding = $utf8
    $env:GRADLE_OPTS = "$previousGradleOpts -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8"
    if (-not (Test-Path Env:TEAM_DB_PASSWORD) -and $env:TEAM_SMOKE_ONLY -ne 'true' -and
        [Environment]::UserInteractive -and -not [Console]::IsInputRedirected) {
        $user = if ($env:TEAM_DB_USER) { $env:TEAM_DB_USER } else { 'root' }
        $secret = Read-Host "Local MySQL password for $user (Enter if empty)" -AsSecureString
        $ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secret)
        try {
            $env:TEAM_DB_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr)
            $prompted = $true
        } finally {
            [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr)
            $secret.Dispose()
        }
    }
    & .\gradlew.bat --console=plain teamStart
    $result = $LASTEXITCODE
} finally {
    if ($prompted) { Remove-Item Env:TEAM_DB_PASSWORD -ErrorAction SilentlyContinue }
    $env:GRADLE_OPTS = $previousGradleOpts
    $OutputEncoding = $previousOutputEncoding
    [Console]::OutputEncoding = $previousConsoleEncoding
    Pop-Location
}
exit $result
