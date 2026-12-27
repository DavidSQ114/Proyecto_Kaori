@echo off
rem Kaori 2: compila y ejecuta con las herramientas de .\herramientas (nada va a C:).
rem   compilar.cmd run                  abre el prototipo
rem   compilar.cmd createDistributable  arma app\build\compose\binaries\main\app\Kaori2\Kaori2.exe
setlocal
set "RAIZ=%~dp0"
set "JAVA_HOME=C:\Program Files\Java\jdk-17"
set "GRADLE_USER_HOME=%RAIZ%herramientas\gradle-home"
set "TEMP=%RAIZ%herramientas\tmp"
set "TMP=%RAIZ%herramientas\tmp"
set "ANDROID_HOME=%RAIZ%herramientas\android-sdk"
set "ANDROID_USER_HOME=%RAIZ%herramientas\android-home"
set "GRADLE_OPTS=-Djava.io.tmpdir=%RAIZ%herramientas\tmp -Dfile.encoding=UTF-8"
if not exist "%TEMP%" mkdir "%TEMP%"
call "%RAIZ%herramientas\gradle-8.14.3\bin\gradle.bat" -p "%RAIZ%app" --console=plain %*
