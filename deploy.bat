@echo off
setlocal EnableExtensions EnableDelayedExpansion

rem ============================================================================
rem  FilmKraker - budowanie paczki ZIP do dystrybucji
rem
rem  Wynik: release\FilmKraker-<wersja>-windows-x64.zip
rem         (w srodku folder FilmKraker\ z FilmKraker.exe, wlasna Java i FFmpeg)
rem         + kopia w C:\__Programowanie\__Projekty\__Releases (zmienna RELEASES_DIR)
rem
rem  Wymagania na komputerze budujacym: JDK 22 lub nowszy (z narzedziem jpackage).
rem  Na komputerze docelowym nie trzeba niczego instalowac.
rem ============================================================================

cd /d "%~dp0"

set "APP=FilmKraker"
set "DIST=target\dist\%APP%"
set "RELEASE=release"
rem Wspolny folder z wydaniami wszystkich projektow (mozna nadpisac zmienna RELEASES_DIR)
if not defined RELEASES_DIR set "RELEASES_DIR=C:\__Programowanie\__Projekty\__Releases"

echo.
echo === [1/5] Sprawdzanie JDK ===
set "JAVA_EXE=java"
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JAVA_EXE=%JAVA_HOME%\bin\java.exe"
"%JAVA_EXE%" -version >nul 2>&1
if errorlevel 1 (
    echo BLAD: Nie znaleziono Javy. Zainstaluj JDK 22+ i ustaw JAVA_HOME.
    goto :fail
)
set "JAVA_MAJOR="
for /f "tokens=3" %%v in ('call "%JAVA_EXE%" -version 2^>^&1 ^| findstr /i "version"') do (
    for /f "delims=.-+ tokens=1" %%m in ("%%~v") do set "JAVA_MAJOR=%%m"
)
if not defined JAVA_MAJOR (
    echo BLAD: Nie udalo sie odczytac wersji Javy.
    goto :fail
)
if !JAVA_MAJOR! LSS 22 (
    echo BLAD: Wymagane JDK 22 lub nowsze, znaleziono wersje !JAVA_MAJOR!.
    goto :fail
)
echo Java !JAVA_MAJOR! - OK

echo.
echo === [2/5] Odczyt wersji aplikacji z pom.xml ===
set "VERSION="
for /f "usebackq delims=" %%v in (`powershell -NoProfile -Command "([xml](Get-Content -Raw 'pom.xml')).project.version"`) do set "VERSION=%%v"
if not defined VERSION (
    echo BLAD: Nie udalo sie odczytac wersji z pom.xml.
    goto :fail
)
echo Wersja: %VERSION%
set "ZIP=%RELEASE%\%APP%-%VERSION%-windows-x64.zip"

echo.
echo === [3/5] Zamykanie uruchomionej aplikacji (blokuje pliki w target\) ===
tasklist /FI "IMAGENAME eq %APP%.exe" 2>nul | find /i "%APP%.exe" >nul
if not errorlevel 1 (
    echo Zamykam %APP%.exe...
    taskkill /IM "%APP%.exe" /F >nul 2>&1
    timeout /t 2 /nobreak >nul
) else (
    echo Aplikacja nie jest uruchomiona.
)

echo.
echo === [4/5] Budowanie aplikacji i pliku .exe (Maven + jpackage) ===
call "%~dp0mvnw.cmd" -B clean package -Pexe
if errorlevel 1 (
    echo BLAD: Budowanie nie powiodlo sie.
    goto :fail
)
if not exist "%DIST%\%APP%.exe" (
    echo BLAD: Nie powstal plik %DIST%\%APP%.exe
    goto :fail
)
if exist "src\dist\CZYTAJ.txt" copy /y "src\dist\CZYTAJ.txt" "%DIST%\CZYTAJ.txt" >nul
if exist "RELEASE_NOTES.md" copy /y "RELEASE_NOTES.md" "%DIST%\RELEASE_NOTES.md" >nul

echo.
echo === [5/5] Pakowanie do ZIP ===
if not exist "%RELEASE%" mkdir "%RELEASE%"
if exist "%ZIP%" del /f /q "%ZIP%"

rem tar z Windows 10/11 tworzy ZIP szybko; w razie braku - PowerShell
if exist "%SystemRoot%\System32\tar.exe" (
    "%SystemRoot%\System32\tar.exe" -a -c -f "%ZIP%" -C "target\dist" "%APP%"
) else (
    powershell -NoProfile -Command "Compress-Archive -Path 'target\dist\%APP%' -DestinationPath '%ZIP%' -CompressionLevel Optimal"
)
if errorlevel 1 (
    echo BLAD: Nie udalo sie utworzyc archiwum ZIP.
    goto :fail
)
if not exist "%ZIP%" (
    echo BLAD: Archiwum ZIP nie powstalo.
    goto :fail
)

for %%f in ("%ZIP%") do set "ZIP_SIZE=%%~zf"
set /a ZIP_MB=ZIP_SIZE / 1048576

echo.
echo === Kopiowanie do folderu wydan: %RELEASES_DIR% ===
if not exist "%RELEASES_DIR%" mkdir "%RELEASES_DIR%"
copy /y "%ZIP%" "%RELEASES_DIR%\" >nul
if errorlevel 1 (
    echo BLAD: Nie udalo sie skopiowac paczki do %RELEASES_DIR%.
    goto :fail
)
for %%f in ("%ZIP%") do set "ZIP_NAME=%%~nxf"

echo.
echo ============================================================================
echo  GOTOWE
echo  Paczka:  %CD%\%ZIP%  (%ZIP_MB% MB)
echo  Kopia:   %RELEASES_DIR%\%ZIP_NAME%
echo  W srodku folder %APP%\ - rozpakuj go w dowolnym miejscu
echo  i uruchom %APP%.exe (Windows 10/11, 64-bit, bez instalacji).
echo ============================================================================
endlocal
exit /b 0

:fail
echo.
echo *** Tworzenie paczki przerwane. ***
endlocal
exit /b 1
