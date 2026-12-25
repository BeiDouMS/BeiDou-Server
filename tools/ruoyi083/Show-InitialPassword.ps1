#requires -Version 5.1
[CmdletBinding()]
param()
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
if ($env:OS -ne 'Windows_NT' -or ![Environment]::UserInteractive -or
    [Diagnostics.Process]::GetCurrentProcess().SessionId -eq 0 -or
    $env:SSH_CONNECTION -or (Get-Variable PSSenderInfo -ErrorAction SilentlyContinue)) {
    throw 'Use the local interactive Windows desktop.'
}

Add-Type -AssemblyName System.Windows.Forms
Add-Type -AssemblyName System.Drawing
if ([Windows.Forms.SystemInformation]::TerminalServerSession) { throw 'Remote sessions are not supported.' }
$strings = if ([Globalization.CultureInfo]::CurrentUICulture.Name -like 'zh-*') {
    @{
        Title='若依 083 · 首次登录'; Info='管理员账号为 admin。首次登录后请立即更改密码。'
        Prompt='初始密码仅在按住按钮时显示，30 秒后本窗口自动关闭。'
        Hold='按住查看初始密码'; Close='关闭'
        Error='无法读取本机初始凭据。请使用创建常规环境的 Windows 用户。'
    }
} else {
    @{
        Title='RuoYi 083 · First sign-in'; Info='Sign in as admin and change your password immediately.'
        Prompt='Hold to reveal the initial password. This window closes after 30 seconds.'
        Hold='Hold to reveal'; Close='Close'
        Error='Use the Windows account that created the Local environment.'
    }
}

function Show-LocalCredential {
    $root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..\..'))
    $file = $root
    foreach ($segment in '_xy_test_temp','ruoyi-main-083','runtime','local','admin.clixml') {
        $file = Join-Path $file $segment
        if ((Get-Item -LiteralPath $file).Attributes -band [IO.FileAttributes]::ReparsePoint) {
            throw 'Unexpected link.'
        }
    }
    $sid = [Security.Principal.WindowsIdentity]::GetCurrent().User
    $rules = (Get-Acl -LiteralPath $file).GetAccessRules($true,$true,[Security.Principal.SecurityIdentifier])
    if (!$rules.Count -or ($rules | Where-Object { $_.IdentityReference -ne $sid })) { throw 'Unexpected ACL.' }
    $account = Import-Clixml -LiteralPath $file
    if ($account -isnot [Management.Automation.PSCredential] -or $account.UserName -cne 'admin') {
        throw 'Unexpected credential.'
    }

    $dialog = [Windows.Forms.Form]::new()
    $timer = [Windows.Forms.Timer]::new()
    $mask = '*' * 16
    try {
        $dialog.Text = $strings.Title
        $dialog.StartPosition = 'CenterScreen'
        $dialog.FormBorderStyle = 'FixedDialog'
        $dialog.AutoScaleMode = 'Dpi'
        $dialog.ClientSize = [Drawing.Size]::new(500,180)
        $dialog.MinimizeBox = $false
        $dialog.MaximizeBox = $false
        $dialog.ShowInTaskbar = $false
        $info = [Windows.Forms.Label]::new()
        $info.SetBounds(18,16,464,56)
        $info.Text = $strings.Info + [Environment]::NewLine + $strings.Prompt

        $field = [Windows.Forms.TextBox]::new()
        $field.SetBounds(18,76,464,32)
        $field.TextAlign = 'Center'
        $field.Font = [Drawing.Font]::new('Consolas',14)
        $field.ReadOnly = $true
        $field.ShortcutsEnabled = $false
        $field.Enabled = $false
        $field.TabStop = $false
        $field.UseSystemPasswordChar = $true
        $field.Text = $mask

        $hold = [Windows.Forms.Button]::new()
        $hold.SetBounds(18,125,310,36)
        $hold.Text = $strings.Hold
        $close = [Windows.Forms.Button]::new()
        $close.SetBounds(342,125,140,36)
        $close.Text = $strings.Close
        $close.DialogResult = 'Cancel'
        $dialog.CancelButton = $close
        $dialog.Controls.AddRange([Windows.Forms.Control[]]@($info,$field,$hold,$close))

        $hide = {
            $field.UseSystemPasswordChar = $true
            $field.Text = $mask
            $field.ClearUndo()
        }
        $hold.add_MouseDown({
            if ($_.Button -eq [Windows.Forms.MouseButtons]::Left -and $dialog.ContainsFocus) {
                $field.Text = $account.GetNetworkCredential().Password
                $field.UseSystemPasswordChar = $false
            }
        })
        $hold.add_MouseUp($hide)
        $hold.add_MouseLeave($hide)
        $hold.add_MouseCaptureChanged({ if (!$hold.Capture) { & $hide } })
        $hold.add_Leave($hide)
        $dialog.add_Deactivate($hide)
        $dialog.add_FormClosing($hide)
        $timer.Interval = 30000
        $timer.add_Tick({ & $hide; $dialog.Close() })
        $timer.Start()
        [void]$dialog.ShowDialog()
    } finally {
        $timer.Dispose()
        $dialog.Dispose()
        $account.Password.Dispose()
    }
}

try { Show-LocalCredential }
catch { [void][Windows.Forms.MessageBox]::Show($strings.Error,$strings.Title,'OK','Warning') }
