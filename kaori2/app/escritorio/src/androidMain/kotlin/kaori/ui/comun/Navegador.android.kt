package kaori.ui.comun

import kaori.Android

actual fun abrirNavegadorInterno(url: String): Boolean = Android.abrirWeb?.let { it(url); true } ?: false
