@echo off
setlocal
for /f "delims=" %%P in ('wsl.exe -d Ubuntu-20.04 -- wslpath -a "%~dp0containerlab\mpls-lab.clab.yml"') do set "TOPO=%%P"
for /f "delims=" %%P in ('wsl.exe -d Ubuntu-20.04 -- wslpath -a "%~dp0containerlab\destroy.sh"') do set "SCRIPT=%%P"
if not defined TOPO (
    echo Could not resolve the Containerlab topology path in WSL.
    pause
    exit /b 1
)
if not defined SCRIPT (
    echo Could not resolve the Containerlab destroy script in WSL.
    pause
    exit /b 1
)
wsl.exe -d Ubuntu-20.04 -- bash "%SCRIPT%" "%TOPO%"
pause
