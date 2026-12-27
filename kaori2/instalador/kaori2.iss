; Instalador de Kaori 2 (Inno Setup 7). Lo compila crear-instalador.ps1, que le pasa:
;   /DVersion=N  /DPrograma=<carpeta Kaori2 compilada>  /DServidor=<Suwayomi-Server.jar>  /DPlantilla=<datos limpios del servidor>
; Kaori 2 va completo y solo: el programa (con su Java), su servidor y los datos con que empieza (las extensiones ya
; puestas). No necesita Kaori 1 ni Java instalado. Se instala para el usuario (sin pedir permisos de administrador) en
; %LOCALAPPDATA%\Programs\Kaori 2; sus datos van a %LOCALAPPDATA%\Kaori2 y no se borran al actualizar.

#define Nombre "Kaori 2"

[Setup]
AppId={{ACB61188-165E-44CA-9AB4-2C4D3CF5BE25}
AppName={#Nombre}
AppVersion=2.0.{#Version}
AppVerName={#Nombre}
AppPublisher=Proyecto Kaori
AppPublisherURL=https://github.com/DavidSQ114/Proyecto_Kaori
AppSupportURL=https://github.com/DavidSQ114/Proyecto_Kaori
AppUpdatesURL=https://github.com/DavidSQ114/Proyecto_Kaori/releases
AppComments=Lector de manga, manhwa y manhua
VersionInfoVersion=2.0.{#Version}.0
VersionInfoCompany=Proyecto Kaori
VersionInfoDescription=Instalador de Kaori 2
VersionInfoProductName={#Nombre}
VersionInfoCopyright=Proyecto Kaori (GPL v3)
DefaultDirName={localappdata}\Programs\Kaori 2
DisableProgramGroupPage=yes
PrivilegesRequired=lowest
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
OutputDir=salida
OutputBaseFilename=Instalar-Kaori2
SetupIconFile=..\app\escritorio\icono\kaori2.ico
UninstallDisplayIcon={app}\Kaori2.exe
UninstallDisplayName={#Nombre}
Compression=lzma2/ultra64
SolidCompression=yes
LZMANumBlockThreads=4
; Si Kaori 2 está abierto, el instalador lo cierra (y lo avisa) antes de copiar
CloseApplications=yes
RestartApplications=no
; Aspecto: oscuro, con la noche de sakura de fondo y el logo a la izquierda (instalador\arte, lo dibuja Kaori 2)
WizardStyle=modern dark hidebevels
WizardBackImageFile=arte\fondo-596.png,arte\fondo-994.png,arte\fondo-1630.png
WizardImageFile=arte\lateral-202.png,arte\lateral-336.png,arte\lateral-534.png
WizardSmallImageFile=arte\pequena-58.png,arte\pequena-97.png,arte\pequena-159.png
WizardImageBackColor=#140D26
WizardBackColor=#140D26
ShowLanguageDialog=no
; La bienvenida con el logo a la izquierda (Inno la oculta por defecto)
DisableWelcomePage=no
WizardSizePercent=110

[Languages]
Name: "es"; MessagesFile: "compiler:Languages\Spanish.isl"

[Messages]
es.WelcomeLabel1=Te damos la bienvenida a Kaori 2
es.WelcomeLabel2=Kaori 2 es tu lector de manga, manhwa y manhua: tus fuentes favoritas, Tus Lecturas, Calendario, Para ti y el Ranking de AniList, en un programa rápido y bonito.%n%nTrae todo lo que necesita (no hace falta tener Kaori 1 ni Java) y se actualiza solo.
es.FinishedHeadingLabel=¡Kaori 2 está listo!
es.FinishedLabel=Kaori 2 ya está instalado. La primera vez tarda un poco más en abrir: prepara su servidor y descarga su navegador para las fuentes protegidas.%n%nPara anclarlo a la barra de tareas: ábrelo, haz clic derecho en su icono y elige «Anclar a la barra de tareas».

[Tasks]
Name: "escritorio"; Description: "Crear un acceso directo en el escritorio"; GroupDescription: "Accesos directos:"

[InstallDelete]
; Al actualizar con un instalador nuevo, nada de la versión anterior se mezcla con la nueva (los .jar llevan una huella en el nombre)
Type: filesandordirs; Name: "{app}\app"
Type: filesandordirs; Name: "{app}\runtime"
Type: filesandordirs; Name: "{app}\servidor\plantilla"

[Files]
Source: "{#Programa}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs
Source: "{#Servidor}"; DestDir: "{app}\servidor"; Flags: ignoreversion
Source: "{#Plantilla}\*"; DestDir: "{app}\servidor\plantilla"; Flags: ignoreversion recursesubdirs createallsubdirs
Source: "licencias.txt"; DestDir: "{app}"; Flags: ignoreversion

[Icons]
Name: "{autoprograms}\{#Nombre}"; Filename: "{app}\Kaori2.exe"; Comment: "Lector de manga, manhwa y manhua"
Name: "{autodesktop}\{#Nombre}"; Filename: "{app}\Kaori2.exe"; Comment: "Lector de manga, manhwa y manhua"; Tasks: escritorio

[Run]
Filename: "{app}\Kaori2.exe"; Description: "Abrir Kaori 2"; Flags: nowait postinstall skipifsilent

[Code]
// Al desinstalar: tus lecturas, biblioteca y descargas se quedan, salvo que digas que se borren
procedure CurUninstallStepChanged(CurUninstallStep: TUninstallStep);
var
  Datos: String;
begin
  if CurUninstallStep = usPostUninstall then
  begin
    Datos := ExpandConstant('{localappdata}\Kaori2');
    if DirExists(Datos) and not UninstallSilent then
      if MsgBox('¿Borrar también tus datos de Kaori 2 (Tus Lecturas, biblioteca, descargas y ajustes)?' + #13#10 + #13#10 +
                'Si vas a volver a instalarlo, elige No y los encontrarás tal cual.', mbConfirmation, MB_YESNO or MB_DEFBUTTON2) = IDYES then
        DelTree(Datos, True, True, True);
  end;
end;
