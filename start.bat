@echo off
chcp 65001 >nul
echo ============================================================
echo   产线数字化管控系统 - 一键启动
echo   （默认使用 H2 演示库；需要 MySQL 请运行 start.ps1 -Profile mysql）
echo ============================================================
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0start.ps1" %*
echo.
echo 服务已停止。按任意键关闭窗口。
pause >nul
