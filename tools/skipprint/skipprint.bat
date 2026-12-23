@echo off
setlocal
set "BIN="
if defined JAVA_HOME set "BIN=%JAVA_HOME%\bin\"
"%BIN%java" -jar "%~dp0build\skipprint.jar" %*
