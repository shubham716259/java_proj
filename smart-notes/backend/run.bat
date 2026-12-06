@echo off
setlocal EnableDelayedExpansion
if exist "%~dp0..\..\.env" (
    for /f "usebackq eol=# tokens=1,* delims==" %%A in ("%~dp0..\..\.env") do (
        if not "%%~A"=="" if not "%%~B"=="" set "%%~A=%%~B"
    )
)
echo Starting Smart Notes REST API Backend...
pushd "%~dp0"
java -cp "bin;lib/mysql-connector-j.jar;lib/gson.jar" Main
popd
endlocal
pause
