# ============================================================
#  Claw Pet 一键停止（Windows / PowerShell）
#
#  双击仓库根目录的 stop.bat 即可。或者右键本文件 → 使用 PowerShell 运行。
#
#  它会依次：
#    1. 停掉后端（8081）和前端（3001）的进程树（连同 start.ps1 打开的 cmd 窗口）
#    2. 关闭 start.bat 留下的 ClawPet Launcher 窗口（如果还在）
#    3. 确认端口已释放
#
#  默认不会动 MySQL 和 Redis —— 那是系统服务，不该由项目脚本乱关。
#  想连 Redis 一起关：scripts\stop.ps1 -WithRedis
# ============================================================

param(
    [switch]$WithRedis
)

$ErrorActionPreference = 'Continue'
# 本脚本位于 scripts/ 下，往上退一级才是仓库根目录
$root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$log = Join-Path $root 'stop.log'
$rootLower = $root.ToLower()

function Log($m) {
    $line = ('[{0}] {1}' -f (Get-Date -Format 'HH:mm:ss'), $m)
    Write-Host $line
    Add-Content -Path $log -Value $line -Encoding UTF8
}

function Test-Port($port) {
    [bool](Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue)
}

function Get-ListenerPids($port) {
    @(Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue |
        Select-Object -ExpandProperty OwningProcess -Unique)
}

function Get-Proc($procId) {
    Get-CimInstance Win32_Process -Filter ("ProcessId=" + $procId) -ErrorAction SilentlyContinue
}

# 进程是否属于本项目：命令行里带仓库路径，或带启动特征
function Test-ProjectProc($p) {
    if (-not $p) { return $false }
    $cmd = [string]$p.CommandLine
    if ($cmd -eq '') { return $false }
    $low = $cmd.ToLower()
    if ($low.Contains($rootLower)) { return $true }
    if ($low.Contains('spring-boot:run')) { return $true }
    if ($low.Contains('npm run dev')) { return $true }
    if ($low.Contains('scripts\start.ps1') -or $low.Contains('scripts/start.ps1')) { return $true }
    return $false
}

# 从某个进程往上找，返回最顶层的「项目进程」。
# 遇到 start.ps1 的 PowerShell 就停 —— 它是 Launcher 窗口，单独处理，
# 不能连带 /T 杀掉它（Redis 是它 Start-Process 起的子进程，会被一起带走）。
function Get-TopProjectProc($procId) {
    $cur = Get-Proc $procId
    if (-not $cur) { return $null }
    $top = $cur
    for ($i = 0; $i -lt 10; $i++) {
        $parent = Get-Proc $cur.ParentProcessId
        if (-not $parent) { break }
        if (-not (Test-ProjectProc $parent)) { break }
        $pcmd = ([string]$parent.CommandLine).ToLower()
        if ($pcmd.Contains('start.ps1')) { break }
        $top = $parent
        $cur = $parent
    }
    return $top
}

function Stop-Tree($procId, $label) {
    $p = Get-Proc $procId
    if (-not $p) { return $false }
    Log ("停止 " + $label + " (PID " + $procId + ", " + $p.Name + ")")
    & taskkill.exe /PID $procId /T /F 2>&1 | Out-Null
    return $true
}

Set-Content -Path $log -Value '===== ClawPet Stopper =====' -Encoding UTF8
Log '脚本开始'

$targets = @{}

# 1) 按端口找监听进程（8081 后端 / 3001 前端）
foreach ($port in @(8081, 3001)) {
    foreach ($lp in (Get-ListenerPids $port)) {
        if ($lp -and $lp -gt 4) {
            $top = Get-TopProjectProc $lp
            if ($top) { $targets[[int]$top.ProcessId] = $top }
            else { $targets[[int]$lp] = (Get-Proc $lp) }
        }
    }
}

# 2) 兜底：端口没监听但项目进程还在（启动到一半、或 Launcher 还停在「回车退出」）
Get-CimInstance Win32_Process | ForEach-Object {
    $c = [string]$_.CommandLine
    if ($c -eq '') { return }
    $low = $c.ToLower()
    if (-not $low.Contains($rootLower)) { return }
    if ($low.Contains('stop.ps1') -or $low.Contains('stop.bat')) { return }
    if ($low.Contains('spring-boot:run') -or $low.Contains('npm run dev') -or $low.Contains('vite') -or
        $low.Contains('start.ps1') -or $low.Contains('target\classes') -or $low.Contains('claw-pet-web')) {
        $top = Get-TopProjectProc $_.ProcessId
        if ($top) { $targets[[int]$top.ProcessId] = $top }
    }
}

if ($targets.Count -eq 0) {
    Log '项目当前没有在运行（8081 / 3001 都没有监听）'
} else {
    foreach ($k in ($targets.Keys | Sort-Object)) {
        Stop-Tree $k '项目进程树'
    }
}

# 3) 关闭 start.bat 留下的 ClawPet Launcher 窗口（只杀 PowerShell 本身，不带 /T）
Get-CimInstance Win32_Process | Where-Object {
    $_.Name -match '^powershell' -and ([string]$_.CommandLine).ToLower().Contains('start.ps1') -and
    ([string]$_.CommandLine).ToLower().Contains($rootLower)
} | ForEach-Object {
    Log ("关闭 Launcher 窗口 (PID " + $_.ProcessId + ")")
    Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue
}

# 4) 等端口释放，没释放就按监听 PID 再补一刀
foreach ($port in @(8081, 3001)) {
    $freed = $false
    for ($i = 0; $i -lt 20; $i++) {
        if (-not (Test-Port $port)) { $freed = $true; break }
        Start-Sleep -Milliseconds 250
    }
    if ($freed) {
        Log ("端口 " + $port + " 已释放")
    } else {
        foreach ($lp in (Get-ListenerPids $port)) {
            if ($lp -and $lp -gt 4) {
                Log ("端口 " + $port + " 仍被占用，强制结束 PID " + $lp)
                & taskkill.exe /PID $lp /T /F 2>&1 | Out-Null
            }
        }
        Start-Sleep -Milliseconds 500
        if (Test-Port $port) { Log ("警告: 端口 " + $port + " 仍未释放，请手动检查") }
        else { Log ("端口 " + $port + " 已释放") }
    }
}

# 5) 可选：连 Redis 一起关
if ($WithRedis) {
    $redisProcs = @(Get-CimInstance Win32_Process -Filter "Name='redis-server.exe'" -ErrorAction SilentlyContinue)
    if ($redisProcs.Count -eq 0) {
        Log 'Redis 未在运行'
    } else {
        foreach ($rp in $redisProcs) {
            Log ("停止 Redis (PID " + $rp.ProcessId + ")")
            Stop-Process -Id $rp.ProcessId -Force -ErrorAction SilentlyContinue
        }
    }
}

Log '已停止。MySQL 保持运行；Redis 默认保持运行（需要的话加 -WithRedis）'
