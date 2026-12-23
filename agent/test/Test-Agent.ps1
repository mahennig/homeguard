#Requires -Version 5.1
#Requires -RunAsAdministrator
<#
.SYNOPSIS
    End-to-end test for the Windows agent: installer, scheduled task as SYSTEM, report to a local HTTPS server.
    Meant for throwaway machines (CI): it creates a user, trusts a test certificate and installs the agent.
#>
[CmdletBinding()]
param([string]$OsqueryiPath = 'C:\Program Files\osquery\osqueryi.exe')

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version 3.0
$install = Join-Path $PSScriptRoot '..\install.ps1'
$baseDir = Join-Path $env:ProgramData 'homeguard'
$work = Join-Path $env:TEMP 'homeguard-test'
New-Item -ItemType Directory -Force -Path $work | Out-Null

function Assert([bool]$Condition, [string]$Message) {
    if (-not $Condition) { throw "FAILED: $Message" }
    Write-Host "ok: $Message"
}

function Install-Agent {
    & $install -HubUrl 'https://localhost:8443' -DeviceName 'test-pc' -OsqueryiPath $OsqueryiPath 6>&1 | Out-String
}

# 1. A folder prepared by another user must stop the installer
$foreign = 'hgtest'
$password = ConvertTo-SecureString ([Guid]::NewGuid().ToString() + 'aA1!') -AsPlainText -Force
New-LocalUser -Name $foreign -Password $password | Out-Null
New-Item -ItemType Directory -Path $baseDir | Out-Null
& icacls.exe $baseDir /setowner $foreign /q | Out-Null
$message = ''
try { Install-Agent | Out-Null } catch { $message = $_.Exception.Message }
Assert ($message -like '*not created by this installer*') 'a folder owned by another user is rejected'
Assert (-not (Test-Path (Join-Path $baseDir 'homeguard-agent.ps1'))) 'nothing was copied into it'
& icacls.exe $baseDir /setowner '*S-1-5-32-544' /q | Out-Null
Remove-Item -Recurse -Force $baseDir
Remove-LocalUser -Name $foreign

# 2. Clean install, and a second run on top of it
Install-Agent | Out-Null
$output = Install-Agent
$acl = Get-Acl $baseDir
$sids = @($acl.GetAccessRules($true, $true, [Security.Principal.SecurityIdentifier]) |
    ForEach-Object { $_.IdentityReference.Value } | Sort-Object -Unique)
Assert ($acl.GetOwner([Security.Principal.SecurityIdentifier]).Value -eq 'S-1-5-32-544') 'the folder belongs to Administrators'
Assert (($sids -join ',') -eq 'S-1-5-18,S-1-5-32-544') 'only SYSTEM and Administrators have access'
Assert ($output -match 'TEST_PC_AGENT_TOKEN_HASH=([0-9a-f]{64})') 'the installer prints the token hash'
$tokenHash = $Matches[1]

# An administrator with an umlaut in the name, as on German PCs (built from the code point: PowerShell 5.1 reads
# scripts without BOM as ANSI)
$umlautAdmin = 'hg' + [char]0xFC + 'ser'
New-LocalUser -Name $umlautAdmin -Password $password | Out-Null
Add-LocalGroupMember -SID 'S-1-5-32-544' -Member $umlautAdmin

# 3. Local HTTPS server with a certificate this machine trusts
$cert = Join-Path $work 'cert.pem'
$key = Join-Path $work 'key.pem'
$reportFile = Join-Path $work 'report.json'
$openssl = 'C:\Program Files\Git\usr\bin\openssl.exe'
$ErrorActionPreference = 'Continue'   # openssl writes progress to stderr
& $openssl req -x509 -newkey rsa:2048 -nodes -days 2 -keyout $key -out $cert `
    -subj '/CN=localhost' -addext 'subjectAltName=DNS:localhost' 2>$null
$ErrorActionPreference = 'Stop'
Import-Certificate -FilePath $cert -CertStoreLocation Cert:\LocalMachine\Root | Out-Null
$hub = Start-Process python -PassThru -NoNewWindow -ArgumentList @(
    "`"$(Join-Path $PSScriptRoot 'fake_hub.py')`"", "`"$cert`"", "`"$key`"", "`"$reportFile`"")

try {
    # 4. Run the scheduled task the way Windows does, as SYSTEM
    Start-ScheduledTask -TaskName 'homeguard-agent'
    for ($i = 0; $i -lt 90 -and -not (Test-Path $reportFile); $i++) { Start-Sleep -Seconds 2 }
    $log = Join-Path $baseDir 'agent.log'
    if (Test-Path $log) { Get-Content $log | Write-Host }
    Assert (Test-Path $reportFile) 'the hub received a report'
    Start-Sleep -Seconds 1

    # 5. The report has the format the hub expects
    $check = @'
import hashlib, json, sys
sys.stdout.reconfigure(encoding="utf-8")
r = json.load(open(sys.argv[1], encoding="utf-8"))
queries = json.load(open(sys.argv[2], encoding="utf-8"))["queries"]
body = r["body"]
assert r["path"] == "/api/agent/report", r["path"]
token = r["authorization"].removeprefix("Bearer ")
assert hashlib.sha256(token.encode()).hexdigest() == sys.argv[3], "token does not match the printed hash"
assert body["device"] == "test-pc"
print("failed queries:", body["errors"])
bad = {k: type(v).__name__ for k, v in body["results"].items() if not isinstance(v, list)}
assert not bad, f"results must be arrays: {bad}"
nested = [k for k, v in body["results"].items() if any(not isinstance(row, dict) for row in v)]
assert not nested, f"rows must be objects: {nested}"
assert set(body["results"]) | set(body["errors"]) == set(queries), "queries are missing"
assert not body["errors"], "queries failed"
assert len(body["results"]["os_version"]) == 1
admins = [row["username"] for row in body["results"]["local_admins"]]
assert "hg\u00fcser" in admins, f"administrator with umlaut missing or garbled: {admins}"
for k, v in sorted(body["results"].items()):
    print(f"{k}: {len(v)} rows")
'@
    $checkFile = Join-Path $work 'check.py'
    Set-Content -Path $checkFile -Value $check -Encoding ASCII
    & python $checkFile $reportFile (Join-Path $PSScriptRoot '..\queries.json') $tokenHash
    Assert ($LASTEXITCODE -eq 0) 'the report has the format the hub expects'
} finally {
    Stop-Process -Id $hub.Id -Force -ErrorAction SilentlyContinue
    Remove-LocalUser -Name $umlautAdmin
}
