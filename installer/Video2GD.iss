#define MyAppName "Video2GD"
#define MyAppVersion "1.1.0"
#define MyAppPublisher "Meowl"
#define MyAppExeName "VideoToGD.exe"

[Setup]
AppId={{8F9D4A1E-42F7-4C8B-B6B2-6C5E2F1A9001}
AppName={#MyAppName}
AppVersion={#MyAppVersion}
AppPublisher={#MyAppPublisher}
DefaultDirName={localappdata}\Programs\Video2GD
DefaultGroupName={#MyAppName}
PrivilegesRequired=lowest
ChangesAssociations=yes
OutputDir=..\dist
OutputBaseFilename=Video2GD-Setup
SetupIconFile=..\converter_app\assets\app_icon.ico
Compression=lzma2
SolidCompression=yes
WizardStyle=modern

[Languages]
Name: "spanish"; MessagesFile: "compiler:Languages\Spanish.isl"
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"
Name: "assocgdvid"; Description: "Asociar archivos .gdvid con Video2GD (doble clic para previsualizar)"; GroupDescription: "Opciones de sistema"

[Files]
Source: "..\dist\VideoToGD\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{group}\{#MyAppName}"; Filename: "{app}\{#MyAppExeName}"
Name: "{autodesktop}\{#MyAppName}"; Filename: "{app}\{#MyAppExeName}"; Tasks: desktopicon

[Registry]
Root: HKCU; Subkey: "Software\Classes\.gdvid"; ValueType: string; ValueName: ""; ValueData: "Video2GD.File"; Flags: uninsdeletevalue; Tasks: assocgdvid
Root: HKCU; Subkey: "Software\Classes\Video2GD.File"; ValueType: string; ValueName: ""; ValueData: "Video2GD (.gdvid)"; Flags: uninsdeletekey; Tasks: assocgdvid
Root: HKCU; Subkey: "Software\Classes\Video2GD.File\DefaultIcon"; ValueType: string; ValueName: ""; ValueData: """{app}\{#MyAppExeName}"",0"; Tasks: assocgdvid
Root: HKCU; Subkey: "Software\Classes\Video2GD.File\shell\open\command"; ValueType: string; ValueName: ""; ValueData: """{app}\{#MyAppExeName}"" ""%1"""; Tasks: assocgdvid

[Run]
Filename: "{app}\{#MyAppExeName}"; Description: "{cm:LaunchProgram,{#StringChange(MyAppName, '&', '&&')}}"; Flags: nowait postinstall skipifsilent
