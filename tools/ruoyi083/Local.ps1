#requires -Version 5.1
[CmdletBinding()]
param(
    [ValidateSet('Prepare','Initialize','Start','Restart','Status','Check','Stop','RenewTest')]
    [string] $Action = 'Status',
    [ValidateSet('Local','Test')]
    [string] $Profile = 'Local',
    [string] $MySqlHome = 'D:\software\mysql-8.0.39-winx64',
    [switch] $AskPassword
)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
if ($env:OS -ne 'Windows_NT') { throw 'Requires Windows and per-user DPAPI.' }
if ($Action -eq 'RenewTest' -and $Profile -ne 'Test') { throw 'RenewTest requires -Profile Test.' }

$repo = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..\..'))
$runtime = Join-Path $repo '_xy_test_temp\ruoyi-main-083\runtime'
$work = Join-Path $runtime $Profile.ToLowerInvariant()
$sql = Join-Path $repo 'ruoyi\sql'
$appJar = Join-Path $repo 'ruoyi\ruoyi-admin\target\ruoyi-admin.jar'
$stateFile = Join-Path $work 'settings.json'
$adminFile = Join-Path $work 'admin.clixml'
$utf8 = [Text.UTF8Encoding]::new($false)
$mysqld = Join-Path $MySqlHome 'bin\mysqld.exe'
$mysql = Join-Path $MySqlHome 'bin\mysql.exe'
$redis = Join-Path $runtime 'redis-server-5.0.14.1-windows-amd64.exe'
$redisConfig = Join-Path $work 'redis.conf'

function New-PrivateDirectory([string] $Path) {
    if (!(Test-Path -LiteralPath $Path)) { $null = New-Item -ItemType Directory -Path $Path }
    $entry = Get-Item -LiteralPath $Path
    if (!$entry.PSIsContainer -or ($entry.Attributes -band [IO.FileAttributes]::ReparsePoint)) {
        throw 'Refusing a linked runtime path.'
    }
    $sid = [Security.Principal.WindowsIdentity]::GetCurrent().User
    $acl = Get-Acl -LiteralPath $Path
    $rules = $acl.GetAccessRules($true,$true,[Security.Principal.SecurityIdentifier])
    if ($acl.AreAccessRulesProtected -and $rules.Count -eq 1 -and $rules[0].IdentityReference -eq $sid -and
        $rules[0].FileSystemRights -eq 'FullControl' -and [int]$rules[0].InheritanceFlags -eq 3) { return }
    $acl.SetAccessRuleProtection($true, $false)
    foreach ($rule in $acl.Access) { $acl.RemoveAccessRuleSpecific($rule) }
    $acl.AddAccessRule([Security.AccessControl.FileSystemAccessRule]::new(
        $sid,'FullControl','ContainerInherit, ObjectInherit','None','Allow'))
    Set-Acl -LiteralPath $Path -AclObject $acl
}

function New-Secret([int] $Length = 32) {
    $bytes = [byte[]]::new($Length)
    $source = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $source.GetBytes($bytes) } finally { $source.Dispose() }
    return [Convert]::ToBase64String($bytes).TrimEnd('=').Replace('+','-').Replace('/','_')
}

function Protect-Local([string] $Value) {
    ConvertFrom-SecureString (ConvertTo-SecureString $Value -AsPlainText -Force)
}

function Read-Local([string] $Value) {
    [Net.NetworkCredential]::new('',(ConvertTo-SecureString $Value)).Password
}

function Get-FreePort {
    $server = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback, 0)
    try { $server.Start(); return $server.LocalEndpoint.Port } finally { $server.Stop() }
}

# Windows can reserve a different range of ephemeral ports after a reboot.
# Only move stopped, private dependencies. Never change the public API or a running process.
function Repair-DependencyPorts {
    $changed = $false
    foreach ($name in 'mysql','redis') {
        if (Get-InstanceProcess $name) { continue }
        $key = $name + 'Port'
        $port = [int]$state.$key
        $probe = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback, $port)
        $occupied = $port -in [Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners().Port
        try {
            if (!$occupied) {
                $probe.ExclusiveAddressUse = $true
                $probe.Start()
            }
        } catch [Net.Sockets.SocketException] {
            if ($_.Exception.GetBaseException().SocketErrorCode -notin 'AccessDenied','AddressAlreadyInUse') { throw }
            $occupied = $true
        } finally {
            $probe.Stop()
        }
        if ($occupied) {
            if (Get-InstanceProcess 'api') {
                throw "Cannot change $name port while the API is running. Stop this profile first."
            }
            $busy = [Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners().Port
            do { $next = Get-FreePort } while ($next -in $busy -or $next -in @($state.apiPort,$state.mysqlPort,$state.redisPort))
            $state.$key = $next
            $changed = $true
            Write-Output "$Profile $name port $port unavailable; selected loopback port $next."
        }
    }
    if ($changed) {
        $temp = Join-Path $work ('settings-' + [guid]::NewGuid().ToString('N') + '.tmp')
        try {
            [IO.File]::WriteAllText($temp, ($state | ConvertTo-Json), $utf8)
            [IO.File]::Replace($temp, $stateFile, [NullString]::Value)
        } finally {
            if (Test-Path -LiteralPath $temp) { Remove-Item -LiteralPath $temp }
        }
    }
}

function Initialize-Settings([int] $ApiPort = 0) {
    if ($ApiPort -eq 0) { $ApiPort = if ($Profile -eq 'Local') { 8687 } else { Get-FreePort } }
    $ports = @($ApiPort)
    while ($ports.Count -lt 3) {
        $number = Get-FreePort
        if ($number -notin $ports) { $ports += $number }
    }
    $data = @{
        profile=$Profile; apiPort=$ports[0]; mysqlPort=$ports[1]; redisPort=$ports[2]
        database='ruoyi083' + [guid]::NewGuid().ToString('N').Substring(0,12)
        dbSecret=Protect-Local (New-Secret); stopSecret=Protect-Local (New-Secret)
        redisSecret=Protect-Local (New-Secret); jwtSecret=Protect-Local (New-Secret 48)
    }
    [IO.File]::WriteAllText($stateFile, ($data | ConvertTo-Json), $utf8)
}

# Keep ambient service configuration (including global Spring and MySQL defaults)
# out of all child processes. This is scoped to the current script invocation.
function Get-ChildEnvironment {
    $child = @{}
    foreach ($name in [Environment]::GetEnvironmentVariables().Keys) {
        if ($name -match '^(RUOYI_|SPRING_|SERVER_|MYSQL|REDIS_|DRUID_|MAPLE_|TOKEN_|LOGGING_|MANAGEMENT_|JAVA_TOOL_OPTIONS|JDK_JAVA_OPTIONS|_JAVA_OPTIONS)') {
            $child[$name] = $null
        }
    }
    $child.MYSQL_TEST_LOGIN_FILE = Join-Path $work 'no-login-file'
    $child.TEMP = $work
    $child.TMP = $work
    return $child
}

function Invoke-PrivateProcess([string] $Exe, [string] $Arguments, [string] $InputText = '', [hashtable] $Vars = @{}) {
    $info = [Diagnostics.ProcessStartInfo]::new($Exe, $Arguments)
    $info.WorkingDirectory = $work
    $info.CreateNoWindow = $true
    $info.UseShellExecute = $false
    $info.RedirectStandardInput = $true
    $info.RedirectStandardOutput = $true
    $info.RedirectStandardError = $true
    $child = Get-ChildEnvironment
    foreach ($key in $Vars.Keys) { $child[$key] = $Vars[$key] }
    foreach ($key in $child.Keys) {
        $info.EnvironmentVariables.Remove($key)
        if ($null -ne $child[$key]) { $info.EnvironmentVariables[$key] = $child[$key] }
    }
    $proc = [Diagnostics.Process]::Start($info)
    try {
        $out = $proc.StandardOutput.ReadToEndAsync()
        $err = $proc.StandardError.ReadToEndAsync()
        $bytes = $utf8.GetBytes($InputText)
        $proc.StandardInput.BaseStream.Write($bytes, 0, $bytes.Length)
        $proc.StandardInput.Close()
        if (!$proc.WaitForExit(90000)) { $proc.Kill(); throw 'Local helper timeout.' }
        if ($proc.ExitCode -ne 0) {
            # SQL errors may contain passwords or data. Only expose the numeric error and line.
            $code = [regex]::Match($err.Result, 'ERROR [0-9]+(?: \([A-Z0-9]+\))?(?: at line [0-9]+)?').Value
            throw ("Local {0} failed. {1}" -f [IO.Path]::GetFileName($Exe), $code)
        }
        return $out.Result.Trim()
    } finally { $proc.Dispose() }
}

function Get-InstanceProcess([string] $Name) {
    $path = Join-Path $work "$Name.process.json"
    if (!(Test-Path -LiteralPath $path)) { return }
    $record = Get-Content -LiteralPath $path -Raw -Encoding UTF8 | ConvertFrom-Json
    $proc = Get-Process -Id $record.id -ErrorAction SilentlyContinue
    if (!$proc -or $proc.StartTime.ToFileTimeUtc().ToString() -ne $record.start -or $proc.Path -ne $record.exe) { return }
    $argsLine = (Get-CimInstance Win32_Process -Filter "ProcessId = $($proc.Id)").CommandLine
    if (!$argsLine -or !$argsLine.Contains($work)) { throw "Refusing unverified $Name process." }
    return $proc
}

function Test-OwnedListener([Diagnostics.Process] $Proc, [int] $Port) {
    if (!$Proc -or $Proc.HasExited) { return $false }
    $listener = & "$env:SystemRoot\System32\netstat.exe" -ano -p TCP |
        Select-String "^\s*TCP\s+127\.0\.0\.1:$Port\s+0\.0\.0\.0:0\s+\S+\s+(\d+)\s*$" | Select-Object -First 1
    if (!$listener) { return $false }
    $owner = [int]$listener.Matches[0].Groups[1].Value
    if ($owner -eq $Proc.Id) { return $true }
    # Windows MySQL supervises a child mysqld which owns the listener.
    $child = Get-CimInstance Win32_Process -Filter "ProcessId = $owner AND ParentProcessId = $($Proc.Id)"
    return ($null -ne $child -and $child.ExecutablePath -eq $mysqld -and
        $child.CommandLine.Contains($work) -and !$Proc.HasExited)
}

function Assert-Listener([string] $Name, [int] $Port) {
    if (!(Test-OwnedListener (Get-InstanceProcess $Name) $Port)) { throw "No verified local $Name listener." }
}

function Start-Instance([string] $Name, [string] $Exe, [string] $Arguments, [int] $Port, [hashtable] $Vars = @{}) {
    $proc = Get-InstanceProcess $Name
    if ($proc) { Assert-Listener $Name $Port; return }
    if ($Port -in [Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners().Port) {
        throw "$Name port $Port is already in use. No existing service will be stopped."
    }
    $envVars = Get-ChildEnvironment
    foreach ($key in $Vars.Keys) { $envVars[$key] = $Vars[$key] }
    $restore = @{}
    try {
        foreach ($key in $envVars.Keys) {
            $restore[$key] = [Environment]::GetEnvironmentVariable($key)
            [Environment]::SetEnvironmentVariable($key, $envVars[$key])
        }
        $proc = Start-Process -FilePath $Exe -ArgumentList $Arguments -WindowStyle Hidden -WorkingDirectory $work -PassThru -RedirectStandardOutput "$work\$Name.out" -RedirectStandardError "$work\$Name.err"
    } finally {
        foreach ($key in $restore.Keys) { [Environment]::SetEnvironmentVariable($key, $restore[$key]) }
    }
    if (!$proc -or $proc.HasExited) { throw "Failed to launch local $Name." }
    $record = @{ id=$proc.Id; start=$proc.StartTime.ToFileTimeUtc().ToString(); exe=(Get-Item -LiteralPath $Exe).FullName }
    [IO.File]::WriteAllText("$work\$Name.process.json", ($record | ConvertTo-Json), $utf8)
    $started.Add($Name)
    for ($attempt = 0; $attempt -lt 160; $attempt++) {
        if ($proc.HasExited) { break }
        if (Test-OwnedListener $proc $Port) { return }
        Start-Sleep -Milliseconds 500
    }
    throw "Local $Name did not listen on the expected loopback port."
}

function Install-RedisBinary {
    if (!(Test-Path -LiteralPath $redis)) {
        $archive = Join-Path $runtime 'embedded-redis-1.4.4.jar'
        if (!(Test-Path -LiteralPath $archive)) {
            $url = 'https://repo.maven.apache.org/maven2/com/github/codemonstur/embedded-redis/1.4.4/embedded-redis-1.4.4.jar'
            Invoke-WebRequest -UseBasicParsing -Uri $url -OutFile $archive -TimeoutSec 120
        }
        if ((Get-FileHash $archive -Algorithm SHA256).Hash -ne 'B56845F0A81AA0B6A0C32A309E69081EE7BDEADBA9EFFF6374B0FE9AF230DB63') {
            throw 'Embedded Redis dependency checksum mismatch.'
        }
        Add-Type -AssemblyName System.IO.Compression.FileSystem
        $zip = [IO.Compression.ZipFile]::OpenRead($archive)
        try {
            [IO.Compression.ZipFileExtensions]::ExtractToFile($zip.GetEntry([IO.Path]::GetFileName($redis)), $redis)
        } finally { $zip.Dispose() }
    }
    if ((Get-FileHash $redis -Algorithm SHA256).Hash -ne '79CD623A9999D75E944E8D2509547DDEEE67A2C6C7B88D11D1137EB57FEC10A0') {
        throw 'Unexpected Redis executable.'
    }
}

function Invoke-Database([string] $Statement, [switch] $Shutdown) {
    Assert-Listener 'mysql' $state.mysqlPort
    $user = 'ruoyi'
    $secret = $state.dbSecret
    if ($Shutdown) { $user = 'local_stop'; $secret = $state.stopSecret }
    $arguments = "--no-defaults --protocol=TCP --host=127.0.0.1 --port=$($state.mysqlPort) --user=$user --connect-timeout=4 --binary-mode --default-character-set=utf8mb4 --batch --skip-column-names"
    if (!$Shutdown) { $arguments += " --database=$($state.database)" }
    Invoke-PrivateProcess $mysql $arguments $Statement @{ MYSQL_PWD=Read-Local $secret }
}

function Start-Database {
    $dataDir = Join-Path $work 'mysql-data'
    $bootstrap = Join-Path $work 'first-start.sql'
    $ready = Join-Path $work 'database.ready'
    $baseArgs = '--no-defaults --basedir="{0}" --datadir="{1}"' -f $MySqlHome,$dataDir
    $options = "$baseArgs --bind-address=127.0.0.1 --port=$($state.mysqlPort) --mysqlx=OFF --skip-log-bin --skip-name-resolve --local-infile=0 --secure-file-priv=NULL --event-scheduler=OFF --innodb-buffer-pool-size=64M --max-connections=48"
    if (!(Test-Path -LiteralPath $ready)) {
        if (Test-Path -LiteralPath $dataDir) { throw 'Unfinished database bootstrap. Refusing to modify existing data.' }
        $null = Invoke-PrivateProcess $mysqld "$baseArgs --initialize-insecure --console"
        # mysqld consumes the file before accepting clients. The web app never gets global grants.
        $commands = @(
            "ALTER USER 'root'@'localhost' IDENTIFIED BY '$(New-Secret)' ACCOUNT LOCK;"
            "CREATE DATABASE $($state.database) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
            "CREATE USER 'ruoyi'@'127.0.0.1' IDENTIFIED BY '$(Read-Local $state.dbSecret)';"
            "GRANT ALL ON $($state.database).* TO 'ruoyi'@'127.0.0.1';"
            "CREATE USER 'local_stop'@'127.0.0.1' IDENTIFIED BY '$(Read-Local $state.stopSecret)';"
            "GRANT SHUTDOWN ON *.* TO 'local_stop'@'127.0.0.1';"
        )
        [IO.File]::WriteAllLines($bootstrap, $commands, $utf8)
        $options += ' --init-file="' + $bootstrap + '"'
    }
    try {
        Start-Instance 'mysql' $mysqld $options $state.mysqlPort
        $actual = Invoke-Database 'SELECT DATABASE();'
        if ($actual -ne $state.database) { throw 'Unexpected database identity.' }
        if (!(Test-Path -LiteralPath $ready)) { [IO.File]::WriteAllText($ready,$actual) }
    } finally {
        if (Test-Path -LiteralPath $bootstrap) { Remove-Item -LiteralPath $bootstrap }
    }
}

function Start-Redis {
    Install-RedisBinary
    if (!(Get-InstanceProcess 'redis')) {
        [IO.File]::WriteAllLines($redisConfig, @(
            'bind 127.0.0.1', 'protected-mode yes', "port $($state.redisPort)",
            "requirepass $(Read-Local $state.redisSecret)", 'save ""', 'appendonly no',
            'databases 1', 'maxmemory 96mb', 'maxmemory-policy noeviction'
        ), $utf8)
    }
    Start-Instance 'redis' $redis ('"{0}"' -f $redisConfig) $state.redisPort
}

function Stop-Instance([string] $Name) {
    $proc = Get-InstanceProcess $Name
    if (!$proc) { return }
    if ($Name -eq 'mysql') {
        if (!(Test-OwnedListener $proc $state.mysqlPort)) {
            if ($proc.WaitForExit(2000)) { return }
            throw 'Cannot verify MySQL listener. Refusing to stop the supervisor alone.'
        }
        $null = Invoke-Database 'SHUTDOWN;' -Shutdown
        if (!$proc.WaitForExit(30000)) { throw 'Waiting for the local database to stop.' }
        return
    }
    if (!$proc.HasExited) {
        $proc.Kill()
        if (!$proc.WaitForExit(10000)) { throw "Waiting for local $Name to stop." }
    }
}

function Show-LocalStatus {
    foreach ($entry in @('mysql','redis','api')) {
        $port = $state.($entry + 'Port')
        $proc = Get-InstanceProcess $entry
        [pscustomobject]@{ Profile=$Profile; Service=$entry; Port=$port; OwnedLoopback=Test-OwnedListener $proc $port }
    }
}

function New-AdminHash {
    if ($AskPassword) {
        $password = Read-Host 'New local admin password (14-20 printable ASCII characters)' -AsSecureString
    } else {
        $password = ConvertTo-SecureString ('Aa1!' + (New-Secret 12)) -AsPlainText -Force
    }
    $credential = [Management.Automation.PSCredential]::new('admin',$password)
    $plain = $credential.GetNetworkCredential().Password
    if ($plain -cnotmatch '^[!-~]{14,20}$') { throw 'Expected 14-20 printable ASCII characters.' }
    # Use the exact Spring Security version embedded in this build, with no Maven cache dependency.
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $zip = [IO.Compression.ZipFile]::OpenRead($appJar)
    try {
        $libs = foreach ($entry in $zip.Entries) {
            if ($entry.FullName -match '^BOOT-INF/lib/(spring-security-crypto|spring-jcl|commons-logging)-[0-9.]+\.jar$') {
                $target = Join-Path $work $entry.Name
                [IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $target, $true)
                $target
            }
        }
    } finally { $zip.Dispose() }
    $params = '-XX:-UsePerfData -cp "{0}" "{1}\EncodePassword.java"' -f ($libs -join ';'),$PSScriptRoot
    $hash = Invoke-PrivateProcess (Get-Command java.exe).Source $params $plain
    if ($hash -cnotmatch '^\$2[aby]\$[0-9]{2}\$[./a-zA-Z0-9]{53}$') { throw 'BCrypt initialization failed.' }
    $credential | Export-Clixml -LiteralPath $adminFile -NoClobber
    return $hash
}

function Initialize-Schema {
    $ready = Join-Path $work 'schema.ready'
    $captcha = if ($Profile -eq 'Local') { 'true' } else { 'false' }
    $official = @(Get-ChildItem -LiteralPath $sql -Filter 'ry_*.sql' -File)
    if ($official.Count -ne 1) { throw 'Expected one official initialization script.' }
    $files = @($official[0].FullName, "$sql\quartz.sql", "$sql\maple083.sql")
    $signature = ($files | ForEach-Object { (Get-FileHash -LiteralPath $_ -Algorithm SHA256).Hash }) -join ','
    if (Test-Path -LiteralPath $ready) {
        if ($AskPassword) { throw 'Password selection only applies to first initialization.' }
        if ([IO.File]::ReadAllText($ready) -ne $signature) {
            throw 'Initialization SQL changed. Existing data will not be overwritten.'
        }
    } else {
        $tables = Invoke-Database 'SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE();'
        if ($tables -ne '0' -or (Test-Path -LiteralPath $adminFile)) { throw 'Refusing to import over existing or partial data.' }
        $hash = New-AdminHash
        foreach ($file in $files) {
            $null = Invoke-Database ([IO.File]::ReadAllText($file, $utf8))
        }
        # No upstream password or active demo account survives first initialization.
        $null = Invoke-Database @"
START TRANSACTION;
UPDATE sys_user SET status='1', password='!' WHERE user_id<>1;
UPDATE sys_user SET password='$hash', pwd_update_date=NOW() WHERE user_id=1 AND user_name='admin';
UPDATE sys_config SET config_value='$(New-Secret 15)' WHERE config_key='sys.user.initPassword';
UPDATE sys_config SET config_value='$captcha' WHERE config_key='sys.account.captchaEnabled';
COMMIT;
"@
    }
    $check = Invoke-Database @"
SELECT ((SELECT COUNT(*) FROM sys_user WHERE user_id=1 AND user_name='admin' AND status='0') = 1
AND (SELECT COUNT(*) FROM sys_config WHERE config_key='sys.account.captchaEnabled' AND config_value='$captcha') = 1
AND (SELECT COUNT(*) FROM sys_menu WHERE menu_id=8300 AND path='maple') = 1);
"@
    if ($check -ne '1') { throw 'User, captcha or Maple menu setup check failed.' }
    if (!(Test-Path -LiteralPath $ready)) {
        if ((Invoke-Database "SELECT COUNT(*) FROM sys_user WHERE user_id<>1 AND status='0';") -ne '0') {
            throw 'An upstream demo account is still active.'
        }
        [IO.File]::WriteAllText($ready,$signature,$utf8)
    }
    # Apply to this private RuoYi database only. Never re-import the upstream schema.
    $upgrade = Join-Path $sql 'maple-operations.sql'
    $marker = Join-Path $work 'operations-27.ready'
    $hash = (Get-FileHash -LiteralPath $upgrade -Algorithm SHA256).Hash
    if (!(Test-Path -LiteralPath $marker)) {
        $null = Invoke-Database ([IO.File]::ReadAllText($upgrade, $utf8))
        $pages = Invoke-Database "SELECT COUNT(*) FROM sys_menu WHERE parent_id BETWEEN 8331 AND 8339 AND menu_type='C' AND component='maple/index';"
        if ($pages -ne '40') { throw 'Game management pages are incomplete.' }
        [IO.File]::WriteAllText($marker, $hash, $utf8)
    } elseif ($hash -ne [IO.File]::ReadAllText($marker)) {
        throw 'Game menu migration changed. Use a separate incremental migration.'
    }
    $buttons = Join-Path $sql 'maple-native-actions.sql'
    $buttonMarker = Join-Path $work 'native-actions.ready'
    $checksum = (Get-FileHash -LiteralPath $buttons -Algorithm SHA256).Hash
    if (!(Test-Path -LiteralPath $buttonMarker)) {
        $null = Invoke-Database ([IO.File]::ReadAllText($buttons, $utf8))
        $installed = Invoke-Database "SELECT COUNT(*) FROM sys_menu WHERE menu_id BETWEEN 8801 AND 8929 AND parent_id BETWEEN 8301 AND 8313 AND menu_type='F' AND perms LIKE 'maple:%';"
        if ($installed -ne '37') { throw 'Native game action permissions incomplete.' }
        [IO.File]::WriteAllText($buttonMarker, $checksum, $utf8)
    } elseif ($checksum -ne [IO.File]::ReadAllText($buttonMarker)) {
        throw 'Native action migration changed. Use an incremental upgrade.'
    }
}

function Start-Backend {
    if (Get-InstanceProcess 'api') { Assert-Listener 'api' $state.apiPort; return }
    $localJar = Join-Path $work 'ruoyi-admin.jar'
    Copy-Item -LiteralPath $appJar -Destination $localJar -Force
    $vars = @{
        RUOYI_ADDRESS='127.0.0.1'; RUOYI_PORT=[string]$state.apiPort
        RUOYI_DB_URL="jdbc:mysql://127.0.0.1:$($state.mysqlPort)/$($state.database)?useUnicode=true&characterEncoding=utf8&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai"
        RUOYI_DB_USERNAME='ruoyi'; RUOYI_DB_PASSWORD=Read-Local $state.dbSecret
        RUOYI_REDIS_HOST='127.0.0.1'; RUOYI_REDIS_PORT=[string]$state.redisPort; RUOYI_REDIS_DATABASE='0'
        RUOYI_REDIS_PASSWORD=Read-Local $state.redisSecret; RUOYI_TOKEN_SECRET=Read-Local $state.jwtSecret
        RUOYI_UPLOAD_PATH="$work\uploads"; RUOYI_LOG_PATH="$work\logs"
        RUOYI_DRUID_ENABLED='true'; RUOYI_DOCS_ENABLED='true'
        RUOYI_GAME_ORIGIN=$(if ($Profile -eq 'Test') { 'http://127.0.0.1:19836' } else { 'http://127.0.0.1:8686' })
    }
    $arguments = '-XX:-UsePerfData "-Djava.io.tmpdir={0}" -Dfile.encoding=UTF-8 -jar "{1}"' -f $work,$localJar
    Start-Instance 'api' (Get-Command java.exe).Source $arguments $state.apiPort $vars
}

function Invoke-CheckJson([string] $Path, [string] $Method = 'GET', [string] $Body = '', [switch] $Bearer) {
    $request = [Net.Http.HttpRequestMessage]::new([Net.Http.HttpMethod]::new($Method), $Path)
    try {
        if ($Bearer) { $request.Headers.Authorization = [Net.Http.Headers.AuthenticationHeaderValue]::new('Bearer', $login.token) }
        if ($Body) { $request.Content = [Net.Http.StringContent]::new($Body,$utf8,'application/json') }
        $response = $http.SendAsync($request).GetAwaiter().GetResult()
        try {
            if ([int]$response.StatusCode -eq 401) { return @{ code=401 } }
            if (!$response.IsSuccessStatusCode) { throw 'Unexpected HTTP status.' }
            $content = $response.Content.ReadAsStringAsync().GetAwaiter().GetResult()
            if ($Path -eq '/v3/api-docs') { return $content -match '"openapi"\s*:\s*"3\.' }
            return $content | ConvertFrom-Json
        } finally { $response.Dispose() }
    } catch { throw "Private API check failed for $Method $Path" }
    finally { $request.Dispose() }
}

function Test-Backend {
    Assert-Listener 'api' $state.apiPort
    Add-Type -AssemblyName System.Net.Http
    $handler = [Net.Http.HttpClientHandler]::new()
    $handler.AllowAutoRedirect = $false
    $handler.UseProxy = $false
    $http = [Net.Http.HttpClient]::new($handler)
    $http.BaseAddress = [Uri]::new("http://127.0.0.1:$($state.apiPort)")
    $http.Timeout = [TimeSpan]::FromSeconds(30)
    try {
        $captcha = Invoke-CheckJson '/captchaImage'
        if ($captcha.code -ne 200 -or $captcha.captchaEnabled -ne ($Profile -eq 'Local')) { throw 'Unexpected captcha policy.' }
        if ((Invoke-CheckJson '/getInfo').code -ne 401) { throw 'Expected unauthenticated profile rejection.' }
        if ($Profile -eq 'Local') {
            if (!$captcha.img) { throw 'Expected an interactive captcha.' }
            Write-Output 'Local: captcha enabled and anonymous access rejected. Sign in interactively.'
            return
        }
        $admin = Import-Clixml -LiteralPath $adminFile
        $body = @{ username=$admin.UserName; password=$admin.GetNetworkCredential().Password } | ConvertTo-Json -Compress
        $login = Invoke-CheckJson '/login' 'POST' $body
        if ($login.code -ne 200 -or !$login.token) { throw 'Test administrator login failed.' }
        try {
            $info = Invoke-CheckJson '/getInfo' -Bearer
            if ($info.code -ne 200 -or $info.user.userId -ne 1 -or '*:*:*' -notin $info.permissions) {
                throw 'Test administrator identity mismatch.'
            }
            $routes = Invoke-CheckJson '/getRouters' -Bearer
            $menu = @($routes.data | Where-Object { $_.path -eq '/maple' })
            if ($routes.code -ne 200 -or $menu.Count -ne 1 -or !$menu[0].children) { throw 'Maple routes absent.' }
            $pages = @($menu[0].children | ForEach-Object { $_.children } | Where-Object { $_.component -eq 'maple/index' })
            if ($menu[0].children.Count -ne 9 -or $pages.Count -ne 40) { throw 'Check the grouped management menu.' }
            foreach ($tool in 'druid','swagger') {
                if ((Invoke-CheckJson "/maple/tools/ticket/$tool" 'POST' -Bearer).code -ne 200) {
                    throw "Test ticket unavailable for $tool."
                }
            }
            if ((Invoke-CheckJson '/druid/basic.json' 'POST').ResultCode -ne 1) { throw 'Druid endpoint unavailable.' }
            if (!(Invoke-CheckJson '/v3/api-docs')) { throw 'OpenAPI endpoint unavailable.' }
            if ((Invoke-CheckJson '/getInfo').code -ne 401) { throw 'Tool cookies must not grant admin access.' }
        } finally {
            $logout = Invoke-CheckJson '/logout' 'POST' -Bearer
        }
        if ($logout.code -ne 200 -or (Invoke-CheckJson '/getInfo' -Bearer).code -ne 401) { throw 'Session revocation failed.' }
        Write-Output "Test: login, identity, $($pages.Count) Maple routes, tool tickets and logout passed."
    } finally { $http.Dispose() }
}

function New-TestWorkspace {
    $expected = Join-Path $runtime 'test'
    if ($Profile -ne 'Test' -or $state.profile -ne 'Test' -or
        (Get-Item -LiteralPath $work).FullName -ne $expected -or
        $state.apiPort -lt 1024 -or $state.apiPort -gt 65535 -or $state.apiPort -in (8686,8687,19836)) {
        throw 'Refusing to replace this profile.'
    }
    foreach ($name in 'api','mysql','redis') {
        if (Get-InstanceProcess $name) { throw 'Run Stop -Profile Test first.' }
    }
    $processes = Get-CimInstance Win32_Process -Filter "Name='mysqld.exe' OR Name='java.exe' OR Name='redis-server-5.0.14.1-windows-amd64.exe'"
    if ($processes | Where-Object { $_.CommandLine -and $_.CommandLine.Contains($expected + '\') }) {
        throw 'A process still uses the test workspace.'
    }
    # Keep a private, stopped copy. Never import initial SQL over an existing schema.
    $archive = 'test-archive-' + [guid]::NewGuid().ToString('N')
    Rename-Item -LiteralPath $expected -NewName $archive
    New-PrivateDirectory $expected
    Initialize-Settings $state.apiPort
}

function Invoke-LocalAction {
    if (!(Test-Path -LiteralPath $stateFile)) {
        if ($Action -in 'Status','Stop') { Write-Output 'No local instance.'; return }
        if ($Action -in 'Restart','Check','RenewTest') { throw 'No instance to verify.' }
        Initialize-Settings
    }
    $state = Get-Content -LiteralPath $stateFile -Raw -Encoding UTF8 | ConvertFrom-Json
    if ($state.profile -ne $Profile -or $state.database -cnotmatch '^ruoyi083[a-f0-9]{12}$') { throw 'Unexpected profile.' }
    if ($Action -eq 'RenewTest') {
        New-TestWorkspace
        $state = Get-Content -LiteralPath $stateFile -Raw -Encoding UTF8 | ConvertFrom-Json
    }
    $started = [Collections.Generic.List[string]]::new()
    try {
        switch ($Action) {
            'Status' { Show-LocalStatus; return }
            'Stop' { foreach ($name in 'api','redis','mysql') { Stop-Instance $name }; Show-LocalStatus; return }
            'Check' { Test-Backend; return }
        }
        Repair-DependencyPorts
        Start-Database
        Start-Redis
        if ($Action -ne 'Prepare') { Initialize-Schema }
        if ($Action -eq 'Restart') { Stop-Instance 'api' }
        if ($Action -in 'Start','Restart','RenewTest') { Start-Backend }
        Show-LocalStatus
    } catch {
        $started.Reverse()
        foreach ($name in $started) {
            try { Stop-Instance $name } catch { Write-Warning "Check local $name process before retrying." }
        }
        throw
    }
}

foreach ($dir in (Join-Path $repo '_xy_test_temp'),(Join-Path $repo '_xy_test_temp\ruoyi-main-083')) {
    if (!(Test-Path -LiteralPath $dir)) { $null = New-Item -ItemType Directory -Path $dir }
    if ((Get-Item -LiteralPath $dir).Attributes -band [IO.FileAttributes]::ReparsePoint) { throw 'Linked scratch path.' }
}
New-PrivateDirectory $runtime
[IO.File]::WriteAllText((Join-Path $runtime '.gitignore'), "*`n", $utf8)
$lock = [IO.File]::Open((Join-Path $runtime 'operation.lock'), 'OpenOrCreate', 'ReadWrite', 'None')
try {
    New-PrivateDirectory $work
    Invoke-LocalAction
} finally { $lock.Dispose() }
