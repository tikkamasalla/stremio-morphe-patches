@echo off
rem Builds tools\skipprint\build\skipprint.jar. Needs a JDK, version 17 or newer, and nothing else.
setlocal
cd /d "%~dp0..\.." || exit /b 1
set "OUT=tools\skipprint\build"
set "BIN="
if defined JAVA_HOME set "BIN=%JAVA_HOME%\bin\"
if exist "%OUT%" rmdir /s /q "%OUT%"
mkdir "%OUT%\classes" || exit /b 1
"%BIN%javac" --release 17 -encoding UTF-8 -nowarn -d "%OUT%\classes" @tools\skipprint\sources.txt || exit /b 1
"%BIN%jar" --create --file "%OUT%\skipprint.jar" --main-class io.skipprint.cli.Main -C "%OUT%\classes" . || exit /b 1
echo built %OUT%\skipprint.jar
