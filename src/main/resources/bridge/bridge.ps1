# Claude Code statusLine bridge (Windows), installed by "Context & Limits for Claude Code".
# Compatible with Windows PowerShell 5.1. Always exits 0.
$ErrorActionPreference = 'SilentlyContinue'

# Nested call (the original command runs this bridge again): do nothing, never recurse.
if ($env:CLAUDE_STAT_BRIDGE -eq '1') { exit 0 }

function Test-Rejected([string]$p) {
    return ($p -match '(?i)[\\/](System32|SysWOW64|Sysnative|WindowsApps)[\\/]')
}

function Test-Candidate([string]$c) {
    try {
        return ($c -and [System.IO.File]::Exists($c) -and -not (Test-Rejected $c))
    } catch { return $false }
}

function Find-GitBash {
    try {
        $cands = New-Object System.Collections.ArrayList
        if ($env:CLAUDE_CODE_GIT_BASH_PATH) { [void]$cands.Add($env:CLAUDE_CODE_GIT_BASH_PATH) }
        foreach ($d in ($env:PATH -split [System.IO.Path]::PathSeparator)) {
            try {
                if (-not $d) { continue }
                $d = $d.Trim('"')
                if (-not [System.IO.File]::Exists([System.IO.Path]::Combine($d, 'git.exe'))) { continue }
                if (Test-Rejected ($d + '\')) { break }
                # <Git>\cmd\git.exe or <Git>\bin\git.exe -> <Git>\bin\bash.exe
                # <Git>\mingw64\bin\git.exe -> <Git>\bin\bash.exe
                $parent = [System.IO.Path]::GetDirectoryName($d.TrimEnd('\', '/'))
                if ($parent) {
                    [void]$cands.Add([System.IO.Path]::Combine($parent, 'bin', 'bash.exe'))
                    if ([System.IO.Path]::GetFileName($parent) -match '(?i)^(mingw|clang)') {
                        $gp = [System.IO.Path]::GetDirectoryName($parent)
                        if ($gp) { [void]$cands.Add([System.IO.Path]::Combine($gp, 'bin', 'bash.exe')) }
                    }
                }
                break
            } catch { }
        }
        foreach ($pf in @($env:ProgramW6432, $env:ProgramFiles, ${env:ProgramFiles(x86)})) {
            try {
                if ($pf) { [void]$cands.Add([System.IO.Path]::Combine($pf, 'Git', 'bin', 'bash.exe')) }
            } catch { }
        }
        foreach ($c in $cands) {
            if (Test-Candidate $c) { return $c }
        }
    } catch { }
    return $null
}

function Quote-Arg([string]$a, [bool]$always = $false) {
    if (-not $always -and $a.Length -gt 0 -and $a -notmatch '[\s"]') { return $a }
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
            try { [System.IO.File]::Replace($tmp, $dest, [NullString]::Value, $true) }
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
        # Inherited by the original command, so a nested bridge exits immediately.
        $env:CLAUDE_STAT_BRIDGE = '1'
        $bash = Find-GitBash
        $psi = New-Object System.Diagnostics.ProcessStartInfo
        if ($bash) {
            $psi.FileName = $bash
            $psi.Arguments = '-c ' + (Quote-Arg $cmd $true)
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
