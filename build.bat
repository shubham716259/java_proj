@echo off
echo Building Smart Notes Frontend...
pushd "%~dp0smart-notes\frontend"
call npm run build
if %ERRORLEVEL% NEQ 0 (
    popd
    echo Frontend build failed.
    pause
    exit /b 1
)
popd

echo Compiling Smart Notes Backend...
pushd "%~dp0smart-notes\backend"
if not exist "bin" mkdir bin
javac --release 17 -encoding UTF-8 -cp "lib/mysql-connector-j.jar;lib/gson.jar;src" -d bin src/model/*.java src/util/*.java src/dao/*.java src/service/*.java src/handler/*.java src/Main.java
if %ERRORLEVEL% EQU 0 (
    echo Compilation successful!
) else (
    echo Backend compilation failed.
)
popd
pause
