@echo off
title IGRIS AI (JAVA BACKEND & SCI-FI HUD)
color 0B

echo ========================================================
echo   ╔══════════════════════════════════════════════════╗
echo   ║          IGRIS AI VOICE ASSISTANT                ║
echo   ║       100%% Native Java Backend Server           ║
echo   ╚══════════════════════════════════════════════════╝
echo ========================================================
echo.

echo Stopping any old server processes...
taskkill /F /IM java.exe 2>nul

echo [1/3] Starting Ollama Local AI Server...
start cmd /k "ollama serve"
timeout /t 3 >nul

echo [2/3] Compiling 100%% Native Java Backend...
javac -d out IgrisServer.java Igris.java

if %errorlevel% neq 0 (
    echo Compilation Failed! Please check Java setup.
    pause
    exit
)

echo [3/3] Starting IGRIS Native Java Server...
start cmd /k "java -cp out IgrisServer"
timeout /t 2 >nul

echo.
echo ⚡ IGRIS 100%% Java Engine Active!
echo 🌐 Opening Sci-Fi HUD: http://localhost:5000
echo.

start http://localhost:5000

pause