@echo off
chcp 65001 >nul
setlocal EnableExtensions
cd /d "%~dp0"

set "VIDEO=1"
set "OPEN=1"

:parse
if "%~1"=="" goto run
if /I "%~1"=="-NoVideo" set "VIDEO=0"
if /I "%~1"=="-NoOpen" set "OPEN=0"
if /I "%~1"=="-Help" goto help
shift
goto parse

:help
echo Usage: preview_underwater.cmd [-NoVideo] [-NoOpen]
echo   default   smoke test, contact sheets, 20s video, open browser
echo   -NoVideo  only refresh the contact sheets and hero frame
echo   -NoOpen   do not open the result in the default browser
exit /b 0

:run
where python >nul 2>nul
if errorlevel 1 (
    echo Python not found
    exit /b 1
)

echo Running smoke test...
python -X utf8 test_underwater_preview.py
if errorlevel 1 (
    echo Smoke test failed
    exit /b 1
)

echo Rendering contact sheets...
python -X utf8 underwater_preview.py
if errorlevel 1 (
    echo Contact sheets failed
    exit /b 1
)

if "%VIDEO%"=="1" (
    where ffmpeg >nul 2>nul
    if errorlevel 1 (
        echo ffmpeg not found
        exit /b 1
    )
    echo Rendering 24-second video at 30 fps...
    python -X utf8 render_underwater_video.py
    if errorlevel 1 (
        echo Video render failed
        exit /b 1
    )
)

echo.
echo Preview ready:
echo   hero:    %~dp0screenshots\prototype\underwater_hero.png
echo   moments: %~dp0screenshots\prototype\underwater_moments.png
echo   shimmer: %~dp0screenshots\prototype\underwater_shimmer.png
if exist "%~dp0underwater_demo.mp4" echo   video:   %~dp0underwater_demo.mp4

if "%OPEN%"=="1" (
    if exist "%~dp0underwater_demo.html" (
        start "" "%~dp0underwater_demo.html"
        echo.
        echo Opened underwater_demo.html in the default browser.
    )
)

exit /b 0
