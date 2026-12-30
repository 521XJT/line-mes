# ============================================================================
#  产线数字化管控系统 —— 一键构建并启动（Windows PowerShell）
#
#  用法：
#    .\start.ps1                     # 用 H2 演示库启动（零配置，自动按需重新打包）
#    .\start.ps1 -Profile mysql      # 用 MySQL 启动（通过 MES_MYSQL_* 环境变量配置连接）
#    .\start.ps1 -Rebuild            # 强制重新打包后再启动
#    .\start.ps1 -Port 9000          # 指定端口
#    .\start.ps1 -NoSeed             # 不灌入演示数据
#
#  说明：源码比 jar 新时会自动重新打包；优先离线构建，失败再尝试联网。
# ============================================================================
param(
    [ValidateSet('dev', 'mysql')][string]$Profile = 'dev',
    [int]$Port = 8099,
    [switch]$Rebuild,
    [switch]$NoSeed
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $root

function Find-Maven {
    $cmd = Get-Command mvn -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $wrapper = Join-Path $env:USERPROFILE '.m2\wrapper\dists'
    if (Test-Path $wrapper) {
        $found = Get-ChildItem $wrapper -Recurse -Filter 'mvn.cmd' -ErrorAction SilentlyContinue |
            Select-Object -First 1
        if ($found) { return $found.FullName }
    }
    return $null
}

$jar = Join-Path $root 'target\line-mes.jar'
$needBuild = $Rebuild.IsPresent -or -not (Test-Path $jar)

if (-not $needBuild) {
    $newest = Get-ChildItem (Join-Path $root 'src') -Recurse -File -ErrorAction SilentlyContinue |
        Sort-Object LastWriteTime -Descending | Select-Object -First 1
    if ($newest -and $newest.LastWriteTime -gt (Get-Item $jar).LastWriteTime) {
        Write-Host '检测到源码有更新，将重新打包 ...' -ForegroundColor Yellow
        $needBuild = $true
    }
}

if ($needBuild) {
    $mvn = Find-Maven
    if (-not $mvn) {
        Write-Host '未找到 Maven。请安装 Maven，或直接使用已有的 target\line-mes.jar 启动。' -ForegroundColor Red
        exit 1
    }
    Write-Host "使用 Maven: $mvn" -ForegroundColor Cyan
    Write-Host '开始打包（先尝试离线）...' -ForegroundColor Cyan
    & $mvn -o -B -DskipTests package
    if ($LASTEXITCODE -ne 0) {
        Write-Host '离线打包失败，尝试联网打包 ...' -ForegroundColor Yellow
        & $mvn -B -DskipTests package
        if ($LASTEXITCODE -ne 0) {
            Write-Host '打包失败，请检查上面的错误信息。' -ForegroundColor Red
            exit 1
        }
    }
    Write-Host '打包完成。' -ForegroundColor Green
}

$appArgs = @('-jar', $jar, "--server.port=$Port")
if ($Profile -eq 'mysql') {
    $appArgs += '--spring.profiles.active=mysql'
    Write-Host '使用 MySQL 数据源（line_mes 库）' -ForegroundColor Cyan
} else {
    Write-Host '使用 H2 演示库（本地文件，零配置）' -ForegroundColor Cyan
}
if ($NoSeed.IsPresent) {
    $appArgs += '--mes.demo.seed=false'
}

Write-Host ''
Write-Host "  访问地址： http://localhost:$Port" -ForegroundColor Green
Write-Host '  演示账号： admin / 123456（另有 lead01、op01、qc01、eq01）' -ForegroundColor Green
Write-Host '  AI 助手： 页面右下角 🤖 图标；管理员可在右上角 ⚙ 里配置模型密钥' -ForegroundColor Green
Write-Host ''

& java @appArgs
