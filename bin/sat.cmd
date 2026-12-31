@echo off
rem Seekey Agent Toolkit (SAT) Windows launcher (ASCII only, CRLF).
rem No global configuration is modified. Bundled runtime wins over JAVA_HOME / PATH.
setlocal EnableExtensions
chcp 65001 >nul 2>nul
set "SCRIPT_DIR=%~dp0"
for %%I in ("%SCRIPT_DIR%..") do set "ROOT_DIR=%%~fI"
set "VERSION=1.0.0"

set "JAR="
if defined SAT_JAR if exist "%SAT_JAR%" set "JAR=%SAT_JAR%"
if not defined JAR if exist "%ROOT_DIR%\lib\seekey-agent-toolkit-%VERSION%.jar" set "JAR=%ROOT_DIR%\lib\seekey-agent-toolkit-%VERSION%.jar"
if not defined JAR if exist "%ROOT_DIR%\seekey-agent-toolkit-%VERSION%.jar" set "JAR=%ROOT_DIR%\seekey-agent-toolkit-%VERSION%.jar"
if not defined JAR if exist "%ROOT_DIR%\dist\seekey-agent-toolkit-%VERSION%.jar" set "JAR=%ROOT_DIR%\dist\seekey-agent-toolkit-%VERSION%.jar"
if not defined JAR if exist "%ROOT_DIR%\sat-cli\target\seekey-agent-toolkit-%VERSION%.jar" set "JAR=%ROOT_DIR%\sat-cli\target\seekey-agent-toolkit-%VERSION%.jar"
if defined SAT_JAR if not exist "%SAT_JAR%" (
  echo [sat] SAT_JAR not found: %SAT_JAR% 1>&2
  exit /b 4
)
if not defined JAR (
  echo [sat] seekey-agent-toolkit-%VERSION%.jar not found. Run packaging\build-dist.ps1 or set SAT_JAR. 1>&2
  exit /b 4
)

set "JAVA="
if exist "%ROOT_DIR%\runtime\bin\java.exe" set "JAVA=%ROOT_DIR%\runtime\bin\java.exe"
if not defined JAVA if exist "%ROOT_DIR%\runtime\win-x64\bin\java.exe" set "JAVA=%ROOT_DIR%\runtime\win-x64\bin\java.exe"
if not defined JAVA if exist "%ROOT_DIR%\dist\win-runtime\bin\java.exe" set "JAVA=%ROOT_DIR%\dist\win-runtime\bin\java.exe"
if not defined JAVA if defined SAT_JAVA_HOME if exist "%SAT_JAVA_HOME%\bin\java.exe" set "JAVA=%SAT_JAVA_HOME%\bin\java.exe"
if not defined JAVA if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JAVA=%JAVA_HOME%\bin\java.exe"
if not defined JAVA set "JAVA=java"

"%JAVA%" %SAT_JAVA_OPTS% -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -jar "%JAR%" %*
exit /b %ERRORLEVEL%
