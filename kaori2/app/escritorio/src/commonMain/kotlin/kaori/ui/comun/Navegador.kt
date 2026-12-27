package kaori.ui.comun

/**
 * Opens a site's page in a browser the user drives, sharing the cookies with the extensions (a site that wants a
 * click or a check of the user's own before it gives pages). False where there's none (the PC).
 */
expect fun abrirNavegadorInterno(url: String): Boolean
