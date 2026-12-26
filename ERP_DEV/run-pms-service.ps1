# Windows twin of run-pms-service.sh: loads ERP_DEV/.env, then starts pms-service (:8096) with the Maven wrapper.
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
Set-Location "$PSScriptRoot\services\pms-service"
# Shared libraries first (D-419, ADR-008): spring-boot:run needs them in the local Maven repository.
Push-Location ..
& .\mvnw.cmd -q -pl erp-security,erp-security-test,erp-events install -DskipTests
$code = $LASTEXITCODE
Pop-Location
if ($code -ne 0) { exit $code }
& .\mvnw.cmd spring-boot:run
