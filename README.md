# Proyecto Kaori

Lector de manga, manhwa y cómics para Windows, basado en [Kaori de riyaniii](https://github.com/riyaniii/Kaori)
(GPL v3) y en el servidor [Suwayomi](https://github.com/Suwayomi/Suwayomi-Server).

Software libre con licencia [GPL v3](LICENSE). El código de Kaori 2 está en [`kaori2/`](kaori2).

## Actualizaciones

La carpeta [`actualizaciones/`](actualizaciones) es la que consulta Kaori al abrirse y desde
**Menú > Buscar actualizaciones**:

- `latest.json`: número de versión, novedades y la huella SHA-256 del zip.
- `kaori-N.zip`: los archivos de Kaori que cambian (sin el servidor ni Java). Kaori comprueba la
  huella antes de instalar nada y lo instala al reiniciar.

Se publica desde la PC de desarrollo con:

```powershell
.\scripts\publicar-actualizacion.ps1 -Notas "Qué trae esta versión"
```

## Kaori 2

La nueva versión de Kaori (más rápida y con más funciones). Lleva todo lo que necesita: **no hace falta tener
Kaori 1 ni Java**, y no pide permisos de administrador. Trae 19 fuentes ya puestas, y el contenido +18 empieza
oculto (se activa en **Apariencia › Contenido +18** o con **Ctrl+Shift+H**).

![Kaori 2: la pantalla de inicio](capturas/01-inicio.webp)

### Así es Kaori 2

| | |
|---|---|
| ![Descubrir](capturas/02-descubrir.webp) | ![Biblioteca](capturas/03-biblioteca.webp) |
| **Descubrir**: lo que tienes por leer y lo popular de cada fuente | **Biblioteca**: tus series, con los capítulos nuevos de cada una |
| ![Ficha de una serie](capturas/04-serie.webp) | ![Buscar](capturas/05-buscar.webp) |
| **La ficha de cada serie**: sinopsis, géneros, vista previa y capítulos | **Buscar** en todas tus fuentes a la vez |
| ![Comparar fuentes](capturas/06-comparar.webp) | ![Calendario](capturas/07-calendario.webp) |
| **Comparar fuentes**: cuál tiene más capítulos, la mejor calidad y la más al día | **Calendario**: qué día sale cada serie que lees |
| ![Para ti](capturas/08-para-ti.webp) | ![Ranking](capturas/09-ranking.webp) |
| **Para ti**: recomendaciones según lo que lees (con AniList) | **Ranking**: lo mejor valorado, lo más popular y las tendencias de AniList |
| ![Galería](capturas/10-galeria.webp) | |
| **Galería**: tus capturas, ilustraciones y la música de fondo | |

### Instalarlo

1. Descarga **`Instalar-Kaori2.exe`** desde [Releases](https://github.com/DavidSQ114/Proyecto_Kaori/releases/latest).
2. Ábrelo y sigue el asistente. Si Windows muestra «Windows protegió tu PC» (pasa con programas nuevos que aún no
   tienen firma digital; no es un aviso de virus), pulsa **Más información › Ejecutar de todas formas**.
3. Listo: aparece **Kaori 2** en el menú Inicio (y en el escritorio, si lo marcaste). La primera vez tarda un poco más
   en abrir: prepara su servidor y descarga su navegador para las fuentes protegidas.

Se instala en `%LOCALAPPDATA%\Programs\Kaori 2` y guarda tus datos en `%LOCALAPPDATA%\Kaori2` (al desinstalar te
pregunta si borrarlos). Quien ya tenía Kaori 2 instalado junto a Kaori 1 puede seguir así: se actualiza igual.

Kaori 2 se actualiza solo: busca actualizaciones al abrirse y una vez al día, y las instala al cerrarlo
(o desde **Apariencia › Actualizaciones**). Las consulta en la carpeta
[`actualizaciones-kaori2/`](actualizaciones-kaori2): `latest.json` y `kaori2-N.zip` (solo los archivos que cambian;
la app comprueba su huella SHA-256 antes de instalar nada).

### En Android

1. En el móvil, descarga
   **[`kaori2-android-2.apk`](https://raw.githubusercontent.com/DavidSQ114/Proyecto_Kaori/main/actualizaciones-kaori2/kaori2-android-2.apk)**
   (unos 54 MB).
2. Ábrela. Android pedirá permiso para instalar apps desde el navegador o el gestor de archivos: concédelo solo
   para esta instalación.
3. Listo: aparece **Kaori 2** entre tus apps, con las mismas funciones que en el PC y las mismas extensiones de
   inicio (el contenido +18 empieza oculto; se activa en **Apariencia › Contenido +18**).

También se actualiza sola desde **Apariencia › Actualizaciones** (consulta `latest-android.json` en
[`actualizaciones-kaori2/`](actualizaciones-kaori2) y comprueba la huella SHA-256 de la APK). Android pregunta
antes de instalar cada actualización. Algunas apps de banco (por ejemplo, Yape) no abren mientras otra app tenga
permiso para instalar apps: en esa misma sección, **Quitar el permiso de instalar apps** lo retira cuando termines.
