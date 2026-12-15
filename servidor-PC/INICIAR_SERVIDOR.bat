@echo off
chcp 65001 >nul
title Mouse Remoto - Servidor
cd /d "%~dp0"

set PY=
where py >nul 2>nul && set PY=py
if not defined PY ( where python >nul 2>nul && set PY=python )
if not defined PY (
  echo.
  echo  No se encontro Python en esta PC.
  echo  Instalalo desde https://www.python.org/downloads/
  echo  IMPORTANTE: marca la casilla "Add python.exe to PATH".
  echo.
  pause
  exit /b
)

echo Preparando (solo tarda la primera vez)...
%PY% -m pip install --quiet --disable-pip-version-check pynput
%PY% servidor_mouse.py
pause
