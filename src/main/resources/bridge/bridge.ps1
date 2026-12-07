# Claude Code statusLine bridge (Windows), installed by "Context & Limits for Claude Code".
# Compatible with Windows PowerShell 5.1. Always exits 0.
$ErrorActionPreference = 'SilentlyContinue'

function Test-Rejected([string]$p) {
    return ($p -match '(?i)[\\/](System32|WindowsApps)[\\/]')
}

function Find-GitBash {
    $cands = New-Object System.Collections.ArrayList
    if ($env:CLAUDE_CODE_GIT_BASH_PATH) { [void]$cands.Add($env:CLAUDE_CODE_GIT_BASH_PATH) }
    foreach ($d in ($env:PATH -split [System.IO.Path]::PathSeparator)) {
        if (-not $d) { continue }
        if (Test-Path -LiteralPath (Join-Path $d 'git.exe') -PathType Leaf) {
            if (-not (Test-Rejected ($d + '\'))) {
                $cur = $d
                for ($i = 0; $i -lt 3 -and $cur; $i++) {
                    [void]$cands.Add((Join-Path $cur 'bin\bash.exe'))
                    $cur = Split-Path -Parent $cur
                }
            }
            break
        }
    }
    foreach ($pf in @($env:ProgramW6432, $env:ProgramFiles, ${env:ProgramFiles(x86)})) {
        if ($pf) { [void]$cands.Add((Join-Path $pf 'Git\bin\bash.exe')) }
    }
    foreach ($c in $cands) {
        if ((Test-Path -LiteralPath $c -PathType Leaf) -and -not (Test-Rejected $c)) { return $c }
    }
    return $null
}

function Quote-Arg([string]$a) {
    if ($a.Length -gt 0 -and $a -notmatch '[\s"]') { return $a }
    $sb = New-Object System.Text.StringBuilder
    [void]$sb.Append('"')
    $bs = 0
    foreach ($c in $a.ToCharArray()) {
        if ($c -eq [char]92) { $bs++ }
        elseif ($c -eq [char]34) {
            [void]$sb.Append([char]92, $bs * 2 + 1)
            [void]$sb.Append([char]34)
            $bs = 0
        } else {
            if ($bs -gt 0) { [void]$sb.Append([char]92, $bs); $bs = 0 }
            [void]$sb.Append($c)
        }
    }
    if ($bs -gt 0) { [void]$sb.Append([char]92, $bs * 2) }
    [void]$sb.Append('"')
    return $sb.ToString()
}

function Find-PowerShellExe {
    foreach ($n in @('powershell.exe', 'pwsh.exe', 'pwsh')) {
        $p = Join-Path $PSHOME $n
        if (Test-Path -LiteralPath $p -PathType Leaf) { return $p }
    }
    return 'powershell.exe'
}

$bytes = New-Object byte[] 0
try {
    $ms = New-Object System.IO.MemoryStream
    $in = [Console]::OpenStandardInput()
    $in.CopyTo($ms)
    $bytes = $ms.ToArray()
} catch { }

$dataDir = $null
try { $dataDir = Split-Path -Parent $PSScriptRoot } catch { }

# Save the session snapshot (only for a safe session_id).
try {
    $text = (New-Object System.Text.UTF8Encoding $false).GetString($bytes)
    $m = [regex]::Match($text, '"session_id"\s*:\s*"([A-Za-z0-9_-]+)"')
    if ($m.Success -and $dataDir) {
        $sid = $m.Groups[1].Value
        $sessions = Join-Path $dataDir 'sessions'
        [void][System.IO.Directory]::CreateDirectory($sessions)
        $tmp = Join-Path $sessions ($sid + '.json.tmp')
        $dest = Join-Path $sessions ($sid + '.json')
        [System.IO.File]::WriteAllBytes($tmp, $bytes)
        if (Test-Path -LiteralPath $dest -PathType Leaf) {
            try { [System.IO.File]::Replace($tmp, $dest, $null) }
            catch { Move-Item -LiteralPath $tmp -Destination $dest -Force }
        } else {
            [System.IO.File]::Move($tmp, $dest)
        }
    }
} catch { }

# Run the original command with the same stdin, forwarding its stdout.
try {
    $cmd = ''
    if ($dataDir) {
        $f = Join-Path $dataDir 'original-command.txt'
        if (Test-Path -LiteralPath $f -PathType Leaf) {
            $cmd = ([System.IO.File]::ReadAllText($f, (New-Object System.Text.UTF8Encoding $false))).TrimEnd([char]13, [char]10)
        }
    }
    if ($cmd.Trim().Length -gt 0) {
        $bash = Find-GitBash
        $psi = New-Object System.Diagnostics.ProcessStartInfo
        if ($bash) {
            $psi.FileName = $bash
            $psi.Arguments = '-c ' + (Quote-Arg $cmd)
        } else {
            $prefix = 'try{[Console]::InputEncoding=New-Object System.Text.UTF8Encoding $false;[Console]::OutputEncoding=New-Object System.Text.UTF8Encoding $false}catch{};'
            $psi.FileName = Find-PowerShellExe
            $psi.Arguments = '-NoProfile -Command ' + (Quote-Arg ($prefix + $cmd))
        }
        $psi.UseShellExecute = $false
        $psi.RedirectStandardInput = $true
        $psi.RedirectStandardOutput = $true
        $psi.CreateNoWindow = $true
        $proc = [System.Diagnostics.Process]::Start($psi)
        $outMs = New-Object System.IO.MemoryStream
        $copy = $proc.StandardOutput.BaseStream.CopyToAsync($outMs)
        try {
            $proc.StandardInput.BaseStream.Write($bytes, 0, $bytes.Length)
            $proc.StandardInput.BaseStream.Flush()
        } catch { }
        try { $proc.StandardInput.Close() } catch { }
        [void]$proc.WaitForExit()
        try { $copy.Wait() } catch { }
        $out = $outMs.ToArray()
        if ($out.Length -gt 0) {
            $stdout = [Console]::OpenStandardOutput()
            $stdout.Write($out, 0, $out.Length)
            $stdout.Flush()
        }
    }
} catch { }
exit 0
