$envFile = "$PSScriptRoot\.env"
if (Test-Path $envFile) {
    Get-Content $envFile | ForEach-Object {
        $line = $_.Trim()
        if ($line -and -not $line.StartsWith("#") -and $line.Contains("=")) {
            $parts = $line.Split("=", 2)
            [System.Environment]::SetEnvironmentVariable($parts[0].Trim(), $parts[1].Trim(), "Process")
        }
    }
}
Set-Location "$PSScriptRoot\services\access-service"
# Shared security library first (2.2-R2, D-419): spring-boot:run needs it in the local Maven repository.
Push-Location ..
& .\mvnw.cmd -q -pl erp-security,erp-security-test install -DskipTests
$code = $LASTEXITCODE
Pop-Location
if ($code -ne 0) { exit $code }
& .\mvnw.cmd spring-boot:run
