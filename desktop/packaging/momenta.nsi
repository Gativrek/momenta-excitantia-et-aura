; The Windows installer, for one user and without administrator rights. Built after :desktop:startupCache:
;   makensis /DVERSION=0.1.2 desktop\packaging\momenta.nsi
Unicode true
!include MUI2.nsh

!define APP "Momenta"
!define UNINSTALL "Software\Microsoft\Windows\CurrentVersion\Uninstall\MomentaPC"

Name "${APP}"
OutFile "..\dist\Momenta Setup ${VERSION}.exe"
; Never the folder with the settings and covers, which is $LOCALAPPDATA\Momenta.
InstallDir "$LOCALAPPDATA\Programs\Momenta"
RequestExecutionLevel user
SetCompressor /SOLID lzma

!define MUI_ICON "momenta.ico"
!define MUI_UNICON "momenta.ico"
!insertmacro MUI_PAGE_INSTFILES
!define MUI_FINISHPAGE_RUN "$INSTDIR\Momenta.exe"
!insertmacro MUI_PAGE_FINISH
!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES
!insertmacro MUI_LANGUAGE "English"

; Its files can't be replaced while it runs.
!macro CLOSED_FIRST
  IfFileExists "$INSTDIR\Momenta.exe" 0 closed
  again:
    ClearErrors
    FileOpen $0 "$INSTDIR\Momenta.exe" a
    IfErrors 0 free
    MessageBox MB_RETRYCANCEL|MB_ICONEXCLAMATION "Momenta is running. Right-click its icon next to the clock and choose Exit, then try again." /SD IDCANCEL IDRETRY again
    SetErrorLevel 1
    Quit
  free:
    FileClose $0
  closed:
!macroend

; Only what the installer put there, so nothing else in the folder is ever removed.
!macro REMOVE_FILES
  RMDir /r "$INSTDIR\app"
  RMDir /r "$INSTDIR\runtime"
  Delete "$INSTDIR\Momenta.exe"
  Delete "$INSTDIR\Momenta.ico"
!macroend

Section
  !insertmacro CLOSED_FIRST
  !insertmacro REMOVE_FILES
  SetOutPath "$INSTDIR"
  File /r "..\build\compose\binaries\main\app\Momenta\*.*"
  WriteUninstaller "$INSTDIR\Uninstall.exe"
  CreateShortcut "$SMPROGRAMS\Momenta.lnk" "$INSTDIR\Momenta.exe"
  WriteRegStr HKCU "${UNINSTALL}" "DisplayName" "${APP}"
  WriteRegStr HKCU "${UNINSTALL}" "DisplayVersion" "${VERSION}"
  WriteRegStr HKCU "${UNINSTALL}" "DisplayIcon" "$INSTDIR\Momenta.exe"
  WriteRegStr HKCU "${UNINSTALL}" "Publisher" "Gativrek"
  WriteRegStr HKCU "${UNINSTALL}" "UninstallString" '"$INSTDIR\Uninstall.exe"'
  WriteRegDWORD HKCU "${UNINSTALL}" "NoModify" 1
  WriteRegDWORD HKCU "${UNINSTALL}" "NoRepair" 1
SectionEnd

Section "Uninstall"
  !insertmacro CLOSED_FIRST
  !insertmacro REMOVE_FILES
  Delete "$INSTDIR\Uninstall.exe"
  RMDir "$INSTDIR"
  Delete "$SMPROGRAMS\Momenta.lnk"
  DeleteRegKey HKCU "${UNINSTALL}"
SectionEnd
