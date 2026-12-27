package kaori.ui.comun

/** Opens a web address in the user's browser ("Ver en AniList"). */
expect fun abrirEnlace(url: String)

/** Puts an image file on the clipboard (Galería › Copiar). False if it couldn't. */
expect fun copiarImagen(ruta: String): Boolean

/** Opens the file's folder with the file selected (Galería › Abrir carpeta). */
expect fun mostrarEnCarpeta(ruta: String)

/** The PC has folders to open (Explorer); the phone shares the file instead. */
expect val hayCarpetas: Boolean
