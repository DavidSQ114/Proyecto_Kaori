# Prepara una actualizacion de Kaori 2 (lo que la app descarga sola con su boton «Buscar actualizaciones»).
#   powershell -ExecutionPolicy Bypass -File publicar-actualizacion.ps1 -Notas "Que trae esta version"
#   ... -Subir -Repositorio D:\ruta\Proyecto_Kaori   ademas la sube a GitHub (solo cuando el usuario lo pida)
#   ... -SinCopiaLocal                               no toca la copia de este PC (para pruebas)
# Pasos:
#   1. Sube VERSION_KAORI2 (app\escritorio\src\commonMain\kotlin\kaori\app\Actualizaciones.kt) y compila.
#   2. Compara cada archivo con las bases de instalador\bases (una por instalador repartido: el de IExpress de la
#      version 1 y los de Inno Setup): el zip lleva los que difieren de alguna base (casi siempre los .jar de Kaori 2:
#      pocos MB), mas manifiesto.json con la lista entera (lo que ya no esta se borra al instalar). Asi sirve venga el
#      amigo del instalador y de la version que venga. Nunca borrar una base mientras alguien tenga ese instalador.
#   3. Deja kaori2-N.zip y latest.json (version, notas, SHA-256, tamano) en publicadas\actualizaciones-kaori2.
#   4. Actualiza tambien la copia de este PC (Kaori2\, la del acceso directo) si Kaori 2 esta cerrado.
#   5. Solo con -Subir: copia esa carpeta al repositorio (actualizaciones-kaori2\), pone al dia el codigo en kaori2\
#      (publicar-codigo.ps1) y hace commit + push.
param([string]$Notas = '', [switch]$Subir, [string]$Repositorio = '', [switch]$SinCopiaLocal)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
$raiz = $PSScriptRoot
$env:TEMP = Join-Path $raiz 'herramientas\tmp'; $env:TMP = $env:TEMP
$utf8 = New-Object Text.UTF8Encoding $false

$bases = @(Get-ChildItem -LiteralPath (Join-Path $raiz 'instalador\bases') -Filter 'base-*.json' -ErrorAction SilentlyContinue | ForEach-Object {
    $b = Get-Content -LiteralPath $_.FullName -Raw | ConvertFrom-Json
    $h = @{}
    $b.files.PSObject.Properties | ForEach-Object { $h[$_.Name] = $_.Value }
    [pscustomobject]@{ Nombre = $_.Name; Archivos = $h }
})
if ($bases.Count -eq 0) { throw 'Falta instalador\bases\base-*.json: crea antes el instalador (crear-instalador.ps1)' }

# 1. La version
$fuenteVersion = Join-Path $raiz 'app\escritorio\src\commonMain\kotlin\kaori\app\Actualizaciones.kt'
$texto = [IO.File]::ReadAllText($fuenteVersion, [Text.Encoding]::UTF8)
$actual = [int]([regex]::Match($texto, 'VERSION_KAORI2 = (\d+)').Groups[1].Value)
$nueva = $actual + 1
[IO.File]::WriteAllText($fuenteVersion, ($texto -replace 'VERSION_KAORI2 = \d+', "VERSION_KAORI2 = $nueva"), $utf8)
Write-Host "Kaori 2: version $actual -> $nueva"
& (Join-Path $raiz 'compilar.cmd') ':escritorio:createDistributable'
if ($LASTEXITCODE -ne 0) {
    [IO.File]::WriteAllText($fuenteVersion, $texto, $utf8)  # vuelve a la version de antes
    throw 'no compilo'
}
& (Join-Path $raiz 'compilar.cmd') '--stop' | Out-Null
$app = (Resolve-Path (Join-Path $raiz 'app\escritorio\build\compose\binaries\main\app\Kaori2')).Path.TrimEnd('\')

# 2. Lo que cambio desde el instalador
$archivos = [ordered]@{}
Get-ChildItem -LiteralPath $app -Recurse -File | Sort-Object FullName | ForEach-Object {
    $archivos[$_.FullName.Substring($app.Length + 1).Replace('\', '/')] = (Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash.ToLower()
}
$cambiados = @($archivos.Keys | Where-Object { $rel = $_; @($bases | Where-Object { $_.Archivos[$rel] -ne $archivos[$rel] }).Count -gt 0 })
Write-Host ("{0} archivos de {1} difieren de alguna base ({2})" -f $cambiados.Count, $archivos.Count, (($bases | ForEach-Object Nombre) -join ', '))

# 3. El zip y latest.json
$salida = Join-Path $raiz 'publicadas\actualizaciones-kaori2'
New-Item -ItemType Directory -Force $salida | Out-Null
Get-ChildItem -LiteralPath $salida -Filter 'kaori2-*.zip' | Remove-Item -Force
$nombre = "kaori2-$nueva.zip"
$zip = Join-Path $salida $nombre
$flujo = [IO.File]::Open($zip, 'Create')
$archivo = New-Object IO.Compression.ZipArchive($flujo, [IO.Compression.ZipArchiveMode]::Create)
try {
    $manifiesto = [ordered]@{ release = $nueva; files = $archivos } | ConvertTo-Json -Depth 3
    $entrada = $archivo.CreateEntry('manifiesto.json')
    $w = New-Object IO.StreamWriter($entrada.Open(), $utf8)
    $w.Write($manifiesto); $w.Close()
    foreach ($rel in $cambiados) {
        [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archivo, (Join-Path $app $rel.Replace('/', '\')), "archivos/$rel",
            [IO.Compression.CompressionLevel]::Optimal) | Out-Null
    }
} finally { $archivo.Dispose(); $flujo.Dispose() }
$ultima = [ordered]@{
    release = $nueva
    notes   = $Notas
    file    = $nombre
    sha256  = (Get-FileHash -LiteralPath $zip -Algorithm SHA256).Hash.ToLower()
    size    = (Get-Item -LiteralPath $zip).Length
}
[IO.File]::WriteAllText((Join-Path $salida 'latest.json'), ($ultima | ConvertTo-Json), $utf8)
Write-Host ("Preparada: {0} ({1:N1} MB) y latest.json en {2}" -f $nombre, ($ultima.size / 1MB), $salida)

# 4. La copia de este PC
$copia = Join-Path $raiz 'Kaori2'
if (-not $SinCopiaLocal -and (Test-Path -LiteralPath $copia) -and -not (Get-Process -Name Kaori2 -ErrorAction SilentlyContinue)) {
    robocopy $app $copia /MIR /XD datos servidor /NFL /NDL /NJH /NJS /NP | Out-Null
    Write-Host 'Copia del escritorio actualizada'
}

# 5. Subir (solo si se pide)
if ($Subir) {
    if (-not $Repositorio -or -not (Test-Path -LiteralPath (Join-Path $Repositorio '.git'))) { throw 'Con -Subir hace falta -Repositorio <carpeta del repositorio Proyecto_Kaori clonado>' }
    $destino = Join-Path $Repositorio 'actualizaciones-kaori2'
    New-Item -ItemType Directory -Force $destino | Out-Null
    Get-ChildItem -LiteralPath $destino -Filter 'kaori2-*.zip' | Remove-Item -Force
    Copy-Item -LiteralPath $zip, (Join-Path $salida 'latest.json') -Destination $destino -Force
    # El codigo de esta version, junto a ella (GPL v3: el codigo publicado sigue al programa que se reparte)
    & (Join-Path $raiz 'publicar-codigo.ps1') -Repositorio $Repositorio
    git -C $Repositorio add actualizaciones-kaori2 kaori2
    git -C $Repositorio commit -m "Kaori 2: version $nueva"
    git -C $Repositorio push
    Write-Host 'Subida a GitHub'
}
