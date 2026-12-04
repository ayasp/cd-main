@echo off
cd /d "C:\Users\syoutuyu\Documents\GitHub\cd-main"
chcp 65001 > nul

echo ========================================
echo  NeoForge MOD Build Start
echo ========================================

call gradlew.bat :neoforge:build

echo.
if %ERRORLEVEL% equ 0 (
    echo [SUCCESS] Build finished! Check neoforge\build\libs
) else (
    echo [FAILED] Build failed with error code %ERRORLEVEL%
)

echo.
pause
