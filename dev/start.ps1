$ErrorActionPreference = 'Stop'
$backend = Join-Path $PSScriptRoot '..\backend'
$prompted = $false
Push-Location $backend
try {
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
    Pop-Location
}
exit $result
