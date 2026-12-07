@echo off
setlocal
set "ROOT=%~dp0"
set "WRAPPER=%ROOT%gradle\wrapper\gradle-wrapper.jar"
if not exist "%WRAPPER%" (
  echo Descargando Gradle Wrapper oficial 8.9 y verificando SHA-256...
  powershell -NoProfile -Command "$ErrorActionPreference='Stop'; $p='%WRAPPER%'; Invoke-WebRequest -UseBasicParsing 'https://services.gradle.org/distributions/gradle-8.9-wrapper.jar' -OutFile $p; $actual=(Get-FileHash $p -Algorithm SHA256).Hash.ToLower(); $expected='498495120a03b9a6ab5d155f5de3c8f0d986a449153702fb80fc80e134484f17'; if ($actual -ne $expected) { Remove-Item $p -ErrorAction SilentlyContinue; throw 'SHA256 del Gradle Wrapper no coincide' }"
  if errorlevel 1 (
    echo Error: no se pudo verificar Gradle Wrapper. No se ejecutara.
    exit /b 1
  )
)
if defined JAVA_HOME (
  set "JAVA_EXE=%JAVA_HOME%\bin\java.exe"
) else (
  set "JAVA_EXE=java.exe"
)
"%JAVA_EXE%" -cp "%WRAPPER%" org.gradle.wrapper.GradleWrapperMain %*
endlocal
