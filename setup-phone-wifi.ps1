# Cau hinh may that (Wi-Fi) dung backend chay tren PC nay.
# Chay: chuot phai PowerShell > Run as Administrator, roi:  .\setup-phone-wifi.ps1
# Tuy chon: .\setup-phone-wifi.ps1 -Port 8002

param([int]$Port = 8002)

$ErrorActionPreference = 'Stop'

$principal = New-Object Security.Principal.WindowsPrincipal([Security.Principal.WindowsIdentity]::GetCurrent())
if (-not $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
    Write-Host 'Can chay PowerShell bang quyen Administrator.' -ForegroundColor Red
    exit 1
}

# 1) IP LAN: adapter dang co default gateway (Wi-Fi hoac Ethernet that)
$cfg = Get-NetIPConfiguration | Where-Object { $_.IPv4DefaultGateway -and $_.NetAdapter.Status -eq 'Up' } | Select-Object -First 1
if (-not $cfg) { Write-Host 'Khong tim thay ket noi mang dang hoat dong.' -ForegroundColor Red; exit 1 }
$ip = $cfg.IPv4Address.IPAddress
Write-Host "IP cua PC: $ip  (adapter: $($cfg.InterfaceAlias))"

# 2) Ghi posBaseUrl vao frontend\gradle.properties
$props = Join-Path $PSScriptRoot 'frontend\gradle.properties'
$line = "posBaseUrl=http://${ip}:$Port/api/v1/"
$lines = @(Get-Content $props | Where-Object { $_ -notmatch '^\s*#?\s*posBaseUrl=' })
$lines += $line
Set-Content -Path $props -Value $lines -Encoding UTF8
Write-Host "Da ghi vao gradle.properties: $line"

# 3) Firewall: mo cong cho mang Private/Domain
$ruleName = "PosTax $Port"
Get-NetFirewallRule -DisplayName $ruleName -ErrorAction SilentlyContinue | Remove-NetFirewallRule
New-NetFirewallRule -DisplayName $ruleName -Direction Inbound -Protocol TCP -LocalPort $Port -Action Allow -Profile Private,Domain | Out-Null
Write-Host "Da mo cong $Port (Private, Domain)."

# 4) Wi-Fi o che do Public thi rule tren khong ap dung
$cat = (Get-NetConnectionProfile -InterfaceIndex $cfg.NetAdapter.ifIndex).NetworkCategory
if ($cat -eq 'Public') {
    $a = Read-Host "Mang hien la 'Public' nen firewall van chan. Doi sang 'Private'? (y/n)"
    if ($a -eq 'y') {
        Set-NetConnectionProfile -InterfaceIndex $cfg.NetAdapter.ifIndex -NetworkCategory Private
        Write-Host 'Da doi mang sang Private.'
    }
}

# 5) Kiem tra backend dang lang nghe
$listen = Get-NetTCPConnection -State Listen -LocalPort $Port -ErrorAction SilentlyContinue
if ($listen) { Write-Host "Backend dang lang nghe cong $Port." -ForegroundColor Green }
else { Write-Host "Chua thay gi lang nghe cong $Port. Chay: docker compose up -d" -ForegroundColor Yellow }

Write-Host ''
Write-Host "Tren dien thoai (cung Wi-Fi) mo thu: http://${ip}:$Port/docs"
Write-Host 'Neu thay trang Swagger: sync Gradle, build lai app, cai len may.'
Write-Host 'Luu y: IP doi thi chay lai script nay. Nen gan IP co dinh cho PC trong router.'
