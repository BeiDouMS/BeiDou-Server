#requires -Version 5.1
[CmdletBinding()]
param([switch] $Open)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$repo = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..\..'))
$web = Join-Path $repo 'ruoyi\ruoyi-ui'
$vite = Join-Path $web 'node_modules\vite\bin\vite.js'
$local = Join-Path $PSScriptRoot 'Local.ps1'
$logs = Join-Path $repo '_xy_test_temp\ruoyi-main-083\runtime\local'
$url = 'http://127.0.0.1:8788'
if (!(Test-Path -LiteralPath $vite -PathType Leaf)) { throw 'Install ruoyi-ui dependencies first.' }
$node = (Get-Command node.exe -CommandType Application | Select-Object -First 1).Source
& $local -Profile Local -Action Start
& $local -Profile Local -Action Check

$proc = $null
if (8788 -notin [Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners().Port) {
    $saved = $env:RUOYI_PROXY_TARGET, $env:GMS_PROXY_TARGET
    try {
        $env:RUOYI_PROXY_TARGET = 'http://127.0.0.1:8687'
        $env:GMS_PROXY_TARGET = 'http://127.0.0.1:8686'
        $proc = Start-Process -FilePath $node -WorkingDirectory $web -WindowStyle Hidden -PassThru `
            -ArgumentList @('node_modules/vite/bin/vite.js','--host','127.0.0.1','--port','8788','--strictPort') `
            -RedirectStandardOutput "$logs\web.out" -RedirectStandardError "$logs\web.err"
    } finally {
        $env:RUOYI_PROXY_TARGET, $env:GMS_PROXY_TARGET = $saved
    }
}

Add-Type -AssemblyName System.Net.Http
$handler = [Net.Http.HttpClientHandler]::new()
$handler.UseProxy = $false
$handler.AllowAutoRedirect = $false
$http = [Net.Http.HttpClient]::new($handler)
$http.Timeout = [TimeSpan]::FromSeconds(8)
try {
    for ($i = 0; $i -lt 60; $i++) {
        if ($proc -and $proc.HasExited) { throw 'Vite stopped. Check runtime/local/web.err.' }
        try {
            $html = $http.GetStringAsync("$url/login").GetAwaiter().GetResult()
            break
        } catch {
            if (!$proc -or $i -eq 59) { throw }
            Start-Sleep -Milliseconds 500
        }
    }
    if ($html -notmatch 'src/assets/maple083.css' -or $html -notmatch 'src/assets/xiao.svg') {
        throw 'Port 8788 is not serving the 083 admin site. No process was stopped.'
    }
    $captcha = $http.GetStringAsync("$url/dev-api/captchaImage").GetAwaiter().GetResult() | ConvertFrom-Json
    if ($captcha.code -ne 200 -or !$captcha.captchaEnabled -or !$captcha.img -or !$captcha.uuid) {
        throw 'The local Web proxy did not return the expected admin captcha.'
    }
    Write-Output "Ready: $url/login"
    if ($Open) { Start-Process -FilePath "$url/login" }
} finally { $http.Dispose() }
