# Kaori 2: código fuente

El código de Kaori 2, el lector de manga, manhwa y manhua para Windows de este repositorio. Licencia
[GPL v3](../LICENSE). Basado en [Kaori de riyaniii](https://github.com/riyaniii/Kaori) (GPL v3); usa el servidor
[Suwayomi-Server](https://github.com/Suwayomi/Suwayomi-Server) (MPL 2.0) y las extensiones de
[Keiyoushi](https://github.com/keiyoushi/extensions) (Apache 2.0). Detalle de licencias en
[`instalador/licencias.txt`](instalador/licencias.txt).

## Qué hay aquí

- `app/`: el programa, en Kotlin con Compose Multiplatform.
  - `nucleo/`: la lógica (servidor, AniList, lecturas, calendario, búsqueda, filtros +18).
  - `escritorio/`: la interfaz y lo propio de Windows (servidor dentro del proceso, lector, actualizaciones).
  - `escritorio/src/desktopMain/kotlin/suwayomi/…/ChildFirstURLClassLoader.kt`: versión modificada de una clase de
    Suwayomi-Server (MPL 2.0) para poder llevar el servidor dentro de Kaori 2.
- `compilar.cmd`: compila con Gradle 8.14.3 y JDK 17 (rutas en el propio archivo).
- `crear-instalador.ps1` + `instalador/kaori2.iss`: el instalador, con [Inno Setup](https://jrsoftware.org/isinfo.php) 7.
- `publicar-actualizacion.ps1`: prepara las actualizaciones de [`actualizaciones-kaori2/`](../actualizaciones-kaori2).

## Compilar

Hace falta JDK 17 y Gradle 8.14.3. `compilar.cmd` los busca en `herramientas\gradle-8.14.3` y
`C:\Program Files\Java\jdk-17`: ajusta esas rutas o usa los tuyos.

```powershell
.\compilar.cmd :escritorio:run                  # abrir Kaori 2
.\compilar.cmd :escritorio:createDistributable  # app\escritorio\build\compose\binaries\main\app\Kaori2\Kaori2.exe
.\compilar.cmd :nucleo:desktopTest :escritorio:desktopTest   # pruebas
```

Para el instalador completo hacen falta además `Kaori2\servidor\Suwayomi-Server.jar` (de Suwayomi-Server) e
`instalador\plantilla\suwayomi` (los datos iniciales del servidor con las extensiones puestas), que no van en el
repositorio.

Las pruebas de paridad con Kaori 1 (`Paridad*Test`) y sus vectores no están publicados: se generaron con datos
personales.
