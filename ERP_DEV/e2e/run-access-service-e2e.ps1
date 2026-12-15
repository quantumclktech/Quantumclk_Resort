# Starts access-service for an E2E run (2.0-I9a, D-408): same as ..\run-access-service.ps1, but invite emails go to the
# local Mailpit (http://localhost:8025) and the account status sync runs every 15 s instead of 5 min, so the tests see
# INVITED -> ACTIVE quickly. ERP_DEV/.env is read, never changed. Stop the normal access-service (port 8091) first.
$envFile = "$PSScriptRoot\..\.env"
if (Test-Path $envFile) {
    Get-Content $envFile | ForEach-Object {
        $line = $_.Trim()
        if ($line -and -not $line.StartsWith("#") -and $line.Contains("=")) {
            $parts = $line.Split("=", 2)
            [System.Environment]::SetEnvironmentVariable($parts[0].Trim(), $parts[1].Trim(), "Process")
        }
    }
}
$overrides = @{ SMTP_HOST = "localhost"; SMTP_PORT = "1025"; SMTP_AUTH = "false"; SMTP_STARTTLS = "false"; SMTP_USER = ""; SMTP_PASSWORD = "";
                ACCOUNT_SYNC_INTERVAL = "PT15S"; ERP_SYNC_INITIALDELAY = "PT10S";
                # The tests use the local ERP (the .env values may point at a tunnel): links and CORS must match it.
                ERP_WEB_URL = "http://localhost:5173/erp/"; ERP_WEB_ORIGIN = "http://localhost:5173"; LANDING_PUBLIC_URL = "http://localhost:3000" }
foreach ($k in $overrides.Keys) { [System.Environment]::SetEnvironmentVariable($k, $overrides[$k], "Process") }
Set-Location "$PSScriptRoot\..\services\access-service"
# Shared security library first (2.2-R2, D-419): spring-boot:run needs it in the local Maven repository.
Push-Location ..
& .\mvnw.cmd -q -pl erp-security,erp-security-test install -DskipTests
$code = $LASTEXITCODE
Pop-Location
if ($code -ne 0) { exit $code }
& .\mvnw.cmd spring-boot:run
