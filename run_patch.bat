@echo off
cd /d "%~dp0"
python apply_patch.py stage3-incident.patch
pause