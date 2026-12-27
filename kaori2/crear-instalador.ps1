# Crea el instalador de Kaori 2 para los amigos: instalador\salida\Instalar-Kaori2.exe (Inno Setup 7).
#   powershell -ExecutionPolicy Bypass -File crear-instalador.ps1              compila y lo arma
#   powershell -ExecutionPolicy Bypass -File crear-instalador.ps1 -SinCompilar  usa lo ya compilado
# Kaori 2 va completo y solo (no hace falta Kaori 1 ni Java): el programa con su Java, el servidor (Suwayomi-Server.jar)
# y los datos con que empieza el servidor (la plantilla limpia de Kaori 1, con las extensiones). El aspecto (fondo,
# logo, icono) lo dibuja Kaori 2 en instalador\arte. Inno Setup esta en herramientas\innosetup (sin instalar en C:).
# Guarda tambien instalador\bases\base-<version>-inno.json: la lista de archivos de esta version, una de las bases
# contra las que publicar-actualizacion.ps1 calcula que lleva cada actualizacion.
# No sube nada a ningun sitio.
param([switch]$SinCompilar)
$ErrorActionPreference = 'Stop'
$raiz = $PSScriptRoot
$env:TEMP = Join-Path $raiz 'herramientas\tmp'; $env:TMP = $env:TEMP
New-Item -ItemType Directory -Force $env:TEMP | Out-Null
$iscc = Join-Path $raiz 'herramientas\innosetup\ISCC.exe'
$servidor = Join-Path $raiz 'Kaori2\servidor\Suwayomi-Server.jar'  # (antes el de Kaori 1, retirado)
# Los datos con que empieza el servidor: instalador\plantilla\suwayomi (2026-12-26: las 19 extensiones de Kaori 2, sin
# biblioteca, historial, cookies ni ajustes personales; antes la plantilla de Kaori 1, kaori-descargas\data-limpia)
$plantilla = Join-Path $raiz 'instalador\plantilla\suwayomi'
foreach ($f in $iscc, $servidor, $plantilla) { if (-not (Test-Path -LiteralPath $f)) { throw "falta $f" } }

$fuenteVersion = Join-Path $raiz 'app\escritorio\src\commonMain\kotlin\kaori\app\Actualizaciones.kt'
$version = [int]([regex]::Match((Get-Content -LiteralPath $fuenteVersion -Raw), 'VERSION_KAORI2 = (\d+)').Groups[1].Value)
Write-Host "Kaori 2, version $version"

if (-not $SinCompilar) {
    & (Join-Path $raiz 'compilar.cmd') ':escritorio:createDistributable'
    if ($LASTEXITCODE -ne 0) { throw 'no compilo' }
    & (Join-Path $raiz 'compilar.cmd') '--stop' | Out-Null
}
$app = (Resolve-Path (Join-Path $raiz 'app\escritorio\build\compose\binaries\main\app\Kaori2')).Path.TrimEnd('\')

# El arte del instalador (si falta)
$arte = Join-Path $raiz 'instalador\arte'
if (-not (Test-Path -LiteralPath (Join-Path $arte 'fondo-596.png'))) {
    $env:JAVA_TOOL_OPTIONS = "-Dkaori.arteInstalador=$arte"
    & (Join-Path $app 'Kaori2.exe') | Out-Null
    Start-Sleep -Seconds 8
    $env:JAVA_TOOL_OPTIONS = $null
}

# La base de esta version para las actualizaciones
$archivos = [ordered]@{}
Get-ChildItem -LiteralPath $app -Recurse -File | Sort-Object FullName | ForEach-Object {
    $archivos[$_.FullName.Substring($app.Length + 1).Replace('\', '/')] = (Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash.ToLower()
}
$bases = Join-Path $raiz 'instalador\bases'
New-Item -ItemType Directory -Force $bases | Out-Null
[IO.File]::WriteAllText((Join-Path $bases "base-$version-inno.json"), ([ordered]@{ release = $version; files = $archivos } | ConvertTo-Json -Depth 3),
    (New-Object Text.UTF8Encoding $false))

Write-Host 'Armando el instalador con Inno Setup (unos minutos: comprime ~470 MB)...'
& $iscc /Q "/DVersion=$version" "/DPrograma=$app" "/DServidor=$servidor" "/DPlantilla=$plantilla" (Join-Path $raiz 'instalador\kaori2.iss')
if ($LASTEXITCODE -ne 0) { throw "Inno Setup fallo ($LASTEXITCODE)" }
$salida = Join-Path $raiz 'instalador\salida\Instalar-Kaori2.exe'
Write-Host ("Listo: {0} ({1:N0} MB)" -f $salida, ((Get-Item -LiteralPath $salida).Length / 1MB))
