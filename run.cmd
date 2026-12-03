@echo off
rem Runs run.ps1 without changing the system's PowerShell execution policy.
rem   run           -> full experiments
rem   run -Quick    -> quick demo
rem   run -TestsOnly
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0run.ps1" %*
