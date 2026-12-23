#Requires -Version 5.1
#Requires -RunAsAdministrator
<#
.SYNOPSIS
    Installs the homeguard Windows agent.
.DESCRIPTION
    - Copies agent and query pack to %ProgramData%\homeguard (ACL: SYSTEM and Administrators only)
    - Stops if that folder already exists and belongs to somebody else
    - Generates a random device token, stores it DPAPI-protected (LocalMachine scope)
    - Registers a scheduled task (SYSTEM) every 6 hours and at logon
    - Prints the SHA-256 hash of the token for the hub's hub.env (the token itself never leaves this PC)
.EXAMPLE
    .\install.ps1 -HubUrl https://nas.example-tailnet.ts.net -DeviceName laptop
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory)] [string]$HubUrl,
    [Parameter(Mandatory)] [ValidatePattern('^[a-z0-9][a-z0-9-]*$')] [string]$DeviceName,
    [string]$OsqueryiPath = 'C:\Program Files\osquery\osqueryi.exe'
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version 3.0

if (([Uri]$HubUrl).Scheme -ne 'https') { throw 'HubUrl must use https.' }
if (-not (Test-Path $OsqueryiPath)) { throw "osqueryi not found at $OsqueryiPath. Install osquery first." }

# SYSTEM and Administrators (SIDs, works on localized Windows)
$trustedSids = 'S-1-5-18', 'S-1-5-32-544'
$baseDir = Join-Path $env:ProgramData 'homeguard'

# Every user may create folders in %ProgramData%. The owner of a folder can always change its ACL, so a folder
# prepared by another user would let that user replace the script that runs as SYSTEM.
if (Test-Path -LiteralPath $baseDir) {
    $isLink = (Get-Item -LiteralPath $baseDir -Force).Attributes -band [IO.FileAttributes]::ReparsePoint
    $owner = (Get-Acl -LiteralPath $baseDir).GetOwner([Security.Principal.SecurityIdentifier]).Value
    if ($isLink -or $owner -notin $trustedSids) {
        throw "$baseDir already exists but was not created by this installer (owner $owner). Check its contents, delete it and run the installer again."
    }
}
New-Item -ItemType Directory -Force -Path $baseDir | Out-Null

$acl = New-Object Security.AccessControl.DirectorySecurity
$acl.SetOwner((New-Object Security.Principal.SecurityIdentifier 'S-1-5-32-544'))
$acl.SetAccessRuleProtection($true, $false)
foreach ($sid in $trustedSids) {
    $rule = New-Object Security.AccessControl.FileSystemAccessRule(
        (New-Object Security.Principal.SecurityIdentifier $sid), 'FullControl',
        'ContainerInherit,ObjectInherit', 'None', 'Allow')
    $acl.AddAccessRule($rule)
}
Set-Acl -Path $baseDir -AclObject $acl

# Start with new files: overwriting would keep the owner and ACL of existing ones
foreach ($name in 'homeguard-agent.ps1', 'queries.json', 'agent.json', 'token.bin', 'agent.log', 'agent.log.1') {
    $file = Join-Path $baseDir $name
    if (Test-Path -LiteralPath $file) { Remove-Item -LiteralPath $file -Force }
}

Copy-Item -Force (Join-Path $PSScriptRoot 'homeguard-agent.ps1') $baseDir
Copy-Item -Force (Join-Path $PSScriptRoot 'queries.json') $baseDir

[ordered]@{
    hub_url       = $HubUrl
    device_name   = $DeviceName
    osqueryi_path = $OsqueryiPath
} | ConvertTo-Json | Set-Content -Path (Join-Path $baseDir 'agent.json') -Encoding UTF8

# Device token: 32 random bytes, Base64URL; stored DPAPI-protected for this machine
$bytes = New-Object byte[] 32
[Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
$token = [Convert]::ToBase64String($bytes).TrimEnd('=').Replace('+', '-').Replace('/', '_')
Add-Type -AssemblyName System.Security
$protected = [Security.Cryptography.ProtectedData]::Protect(
    [Text.Encoding]::UTF8.GetBytes($token), $null,
    [Security.Cryptography.DataProtectionScope]::LocalMachine)
[IO.File]::WriteAllBytes((Join-Path $baseDir 'token.bin'), $protected)

$sha = [Security.Cryptography.SHA256]::Create()
$hash = -join ($sha.ComputeHash([Text.Encoding]::UTF8.GetBytes($token)) | ForEach-Object { $_.ToString('x2') })
$token = $null

# Scheduled task as SYSTEM: every 6 hours and at logon
$agent = Join-Path $baseDir 'homeguard-agent.ps1'
$action = New-ScheduledTaskAction -Execute 'powershell.exe' `
    -Argument "-NoProfile -NonInteractive -ExecutionPolicy Bypass -File `"$agent`""
$triggers = @(
    (New-ScheduledTaskTrigger -Once -At (Get-Date).AddMinutes(5) -RepetitionInterval (New-TimeSpan -Hours 6)),
    (New-ScheduledTaskTrigger -AtLogOn)
)
$principal = New-ScheduledTaskPrincipal -UserId 'S-1-5-18' -LogonType ServiceAccount -RunLevel Highest
$settings = New-ScheduledTaskSettingsSet -StartWhenAvailable -ExecutionTimeLimit (New-TimeSpan -Minutes 15)
Register-ScheduledTask -TaskName 'homeguard-agent' -Action $action -Trigger $triggers `
    -Principal $principal -Settings $settings -Force | Out-Null

Write-Host ''
Write-Host 'homeguard agent installed.' -ForegroundColor Green
Write-Host "Add this line to the hub's hub.env (variable name must match agent_token_hash in inventory.yaml):"
Write-Host "  $($DeviceName.ToUpper().Replace('-', '_'))_AGENT_TOKEN_HASH=$hash"
Write-Host ''
Write-Host "Test now: Start-ScheduledTask -TaskName homeguard-agent; then check $baseDir\agent.log"
