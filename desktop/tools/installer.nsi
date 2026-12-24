; MuseLEHA NSIS installer (Linux cross-build fallback).
; Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0
Unicode True
!include "MUI2.nsh"
!ifndef VERSION
  !define VERSION "1.8.1"
!endif
!ifndef SRC_DIR
  !define SRC_DIR "..\dist\win-unpacked"
!endif
!ifndef OUT_FILE
  !define OUT_FILE "..\dist\MuseLEHA-Setup-${VERSION}.exe"
!endif

Name "MuseLEHA ${VERSION}"
OutFile "${OUT_FILE}"
InstallDir "$PROGRAMFILES64\MuseLEHA"
InstallDirRegKey HKLM "Software\MuseLEHA" "InstallDir"
RequestExecutionLevel admin
SetCompressor /SOLID lzma
VIProductVersion "${VERSION}.0"
VIAddVersionKey "ProductName" "MuseLEHA Desktop"
VIAddVersionKey "CompanyName" "Le Ha"
VIAddVersionKey "FileVersion" "${VERSION}"
VIAddVersionKey "ProductVersion" "${VERSION}"
VIAddVersionKey "LegalCopyright" "Copyright 2026 Le Ha. Apache-2.0"
VIAddVersionKey "FileDescription" "MuseLEHA Desktop Setup"

!define MUI_ICON "..\assets\icon.ico"
!define MUI_UNICON "..\assets\icon.ico"
!define MUI_ABORTWARNING
!insertmacro MUI_PAGE_WELCOME
!insertmacro MUI_PAGE_LICENSE "..\LICENSE"
!insertmacro MUI_PAGE_DIRECTORY
!insertmacro MUI_PAGE_INSTFILES
!define MUI_FINISHPAGE_RUN "$INSTDIR\MuseLEHA.exe"
!insertmacro MUI_PAGE_FINISH
!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES
!insertmacro MUI_LANGUAGE "English"
!insertmacro MUI_LANGUAGE "Vietnamese"

Section "MuseLEHA" SecMain
  ; Close any running/tray copy first: locked files + a stale tray
  ; process made upgrades appear to keep the old reloading build.
  nsExec::ExecToLog 'taskkill /IM MuseLEHA.exe /F'
  Sleep 800
  SetOutPath "$INSTDIR"
  File /r "${SRC_DIR}\*.*"
  WriteUninstaller "$INSTDIR\Uninstall MuseLEHA.exe"
  WriteRegStr HKLM "Software\MuseLEHA" "InstallDir" "$INSTDIR"
  WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\MuseLEHA" \
    "DisplayName" "MuseLEHA Desktop"
  WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\MuseLEHA" \
    "DisplayVersion" "${VERSION}"
  WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\MuseLEHA" \
    "Publisher" "Le Ha"
  WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\MuseLEHA" \
    "UninstallString" '"$INSTDIR\Uninstall MuseLEHA.exe"'
  CreateShortcut "$DESKTOP\MuseLEHA.lnk" "$INSTDIR\MuseLEHA.exe"
  CreateDirectory "$SMPROGRAMS\MuseLEHA"
  CreateShortcut "$SMPROGRAMS\MuseLEHA\MuseLEHA.lnk" "$INSTDIR\MuseLEHA.exe"
  CreateShortcut "$SMPROGRAMS\MuseLEHA\Uninstall MuseLEHA.lnk" \
    "$INSTDIR\Uninstall MuseLEHA.exe"
SectionEnd

Section "Uninstall"
  Delete "$DESKTOP\MuseLEHA.lnk"
  RMDir /r "$SMPROGRAMS\MuseLEHA"
  RMDir /r "$INSTDIR"
  DeleteRegKey HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\MuseLEHA"
  DeleteRegKey HKLM "Software\MuseLEHA"
SectionEnd
