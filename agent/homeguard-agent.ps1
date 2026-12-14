#Requires -Version 5.1
<#
.SYNOPSIS
    homeguard Windows agent: runs the osquery query pack and reports the results to the hub.
.DESCRIPTION
    Runs as SYSTEM via Task Scheduler (see install.ps1). Reads its config from
    %ProgramData%\homeguard\agent.json and the DPAPI-protected device token from
    %ProgramData%\homeguard\token.bin. Only HTTPS hub URLs are accepted.
    Read-only: the agent never changes anything on this machine.
#>
[CmdletBinding()]
param(
    [string]$BaseDir = (Join-Path $env:ProgramData 'homeguard')
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version 3.0
$AgentVersion = '0.1.0'

function Write-Log([string]$Message) {
    $logFile = Join-Path $BaseDir 'agent.log'
    if ((Test-Path $logFile) -and (Get-Item $logFile).Length -gt 1MB) {
        Move-Item -Force $logFile "$logFile.1"
    }
    "$(Get-Date -Format o) $Message" | Add-Content -Path $logFile -Encoding UTF8
}

function Get-DeviceToken {
    Add-Type -AssemblyName System.Security
    $protected = [IO.File]::ReadAllBytes((Join-Path $BaseDir 'token.bin'))
    $bytes = [Security.Cryptography.ProtectedData]::Unprotect(
        $protected, $null, [Security.Cryptography.DataProtectionScope]::LocalMachine)
    return [Text.Encoding]::UTF8.GetString($bytes)
}

try {
    $config = Get-Content (Join-Path $BaseDir 'agent.json') -Raw | ConvertFrom-Json
    $hubUri = [Uri]$config.hub_url
    if ($hubUri.Scheme -ne 'https') { throw "hub_url must use https: $($config.hub_url)" }

    $osqueryi = $config.osqueryi_path
    if (-not (Test-Path $osqueryi)) { throw "osqueryi not found at $osqueryi" }

    $pack = Get-Content (Join-Path $BaseDir 'queries.json') -Raw | ConvertFrom-Json
    $results = [ordered]@{}
    $errors = [ordered]@{}

    foreach ($q in $pack.queries.PSObject.Properties) {
        try {
            # stderr is dropped: in PowerShell 5.1 native stderr would become terminating errors
            $ErrorActionPreference = 'Continue'
            $raw = & $osqueryi --json $q.Value 2>$null
            $ErrorActionPreference = 'Stop'
            if ($LASTEXITCODE -ne 0) { throw "osqueryi exit code $LASTEXITCODE" }
            $text = ($raw | Out-String).Trim()
            $results[$q.Name] = if ($text) { @($text | ConvertFrom-Json) } else { @() }
        } catch {
            $errors[$q.Name] = $_.Exception.Message
        }
    }

    $body = [ordered]@{
        device        = $config.device_name
        agent_version = $AgentVersion
        collected_at  = (Get-Date).ToUniversalTime().ToString('o')
        results       = $results
        errors        = $errors
    } | ConvertTo-Json -Depth 8 -Compress

    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
    $headers = @{ Authorization = "Bearer $(Get-DeviceToken)" }
    $endpoint = [Uri]::new($hubUri, '/api/agent/report')

    Invoke-RestMethod -Method Post -Uri $endpoint -Headers $headers `
        -ContentType 'application/json; charset=utf-8' `
        -Body ([Text.Encoding]::UTF8.GetBytes($body)) -TimeoutSec 60 | Out-Null

    Write-Log "report sent: $($results.Count) queries ok, $($errors.Count) failed"
    exit 0
} catch {
    Write-Log "ERROR: $($_.Exception.Message)"
    exit 1
}
