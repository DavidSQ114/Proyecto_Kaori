# Copia el codigo de Kaori 2 a la carpeta kaori2\ del repositorio Proyecto_Kaori, para que el codigo publicado siga al
# dia con el programa que se reparte (lo pide la GPL v3). No hace commit ni push: eso lo hace quien lo llama
# (publicar-actualizacion.ps1 -Subir) o se hace a mano.
#   powershell -ExecutionPolicy Bypass -File publicar-codigo.ps1 -Repositorio D:\ruta\Proyecto_Kaori
# Lleva app\ (sin compilados), los scripts, el .iss, licencias.txt y el arte del instalador. Deja fuera lo que tiene
# datos personales o no es codigo: los vectores de prueba de Kaori 1 (src\desktopTest\resources) y sus Paridad*Test,
# datos*, respaldos, herramientas, instalador\plantilla y bases, LEEME.md. kaori2\README.md es del repositorio y no
# se toca. Antes de terminar busca en lo copiado el nombre de usuario de Windows y direcciones de correo, y se para si
# encuentra alguno.
param([Parameter(Mandatory)][string]$Repositorio)
$ErrorActionPreference = 'Stop'
$raiz = $PSScriptRoot
if (-not (Test-Path -LiteralPath (Join-Path $Repositorio '.git'))) { throw "$Repositorio no es un repositorio de git" }
$destino = Join-Path $Repositorio 'kaori2'
New-Item -ItemType Directory -Force $destino | Out-Null

function Copiar-Espejo([string]$de, [string]$a, [string[]]$opciones) {
    # robocopy: 0-7 es bien (1 = copio algo), 8 o mas es error
    robocopy $de $a /MIR /NFL /NDL /NJH /NJS /NP @opciones | Out-Null
    if ($LASTEXITCODE -ge 8) { throw "robocopy fallo ($LASTEXITCODE) copiando $de" }
}
Copiar-Espejo (Join-Path $raiz 'app') (Join-Path $destino 'app') @('/XD', 'build', '.gradle', '.kotlin', 'resources', '/XF', 'Paridad*Test.kt')
Copiar-Espejo (Join-Path $raiz 'instalador\arte') (Join-Path $destino 'instalador\arte') @()
Copy-Item -LiteralPath (Join-Path $raiz 'instalador\kaori2.iss'), (Join-Path $raiz 'instalador\licencias.txt') -Destination (Join-Path $destino 'instalador') -Force
foreach ($f in 'compilar.cmd', 'crear-instalador.ps1', 'publicar-actualizacion.ps1', 'publicar-codigo.ps1') {
    Copy-Item -LiteralPath (Join-Path $raiz $f) -Destination $destino -Force
}
$licencia = Join-Path $Repositorio 'LICENSE'
if (-not (Test-Path -LiteralPath $licencia)) { throw "falta $licencia (el texto de la GPL v3)" }

# Que no se cuele la clave de firma de la APK (vive en firma\, fuera de app\; esto es por si acaso)
$claves = Get-ChildItem -LiteralPath $destino -Recurse -File | Where-Object { $_.Extension -in '.jks', '.keystore', '.p12', '.pfx' -or $_.Name -eq 'clave.properties' }
if ($claves) {
    $claves | ForEach-Object { Write-Host "  $($_.FullName)" }
    throw 'El codigo copiado lleva una clave de firma (arriba): NUNCA debe subirse'
}

# Que no se cuele nada personal
$buscar = @([regex]::Escape($env:USERNAME), '[A-Za-z0-9._%+-]+@(gmail|hotmail|outlook|yahoo|icloud)\.[a-z]+')
$hallados = Get-ChildItem -LiteralPath $destino -Recurse -File | Where-Object { $_.Extension -notin '.png', '.ico' } |
    Select-String -Pattern $buscar -List
if ($hallados) {
    $hallados | ForEach-Object { Write-Host "  $($_.Path):$($_.LineNumber)" }
    throw 'El codigo copiado tiene datos personales (arriba): revisalo antes de subir'
}
$todos = Get-ChildItem -LiteralPath $destino -Recurse -File
Write-Host ("Codigo copiado a {0}: {1} archivos ({2:N1} MB)" -f $destino, $todos.Count, (($todos | Measure-Object Length -Sum).Sum / 1MB))
