/*
 * This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
 * distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Modified version of ChildFirstURLClassLoader from Suwayomi-Server (https://github.com/Suwayomi/Suwayomi-Server),
 * changed for Kaori 2 as described below.
 */
package suwayomi.tachidesk.manga.impl.util

import java.net.URL
import java.net.URLClassLoader
import java.util.Collections
import java.util.Enumeration

/**
 * Kaori 2's stand-in for Suwayomi's extension class loader, used only when its server runs inside Kaori 2
 * (kaori.CargadorSuwayomi puts it in place of the original). Suwayomi's asks Java's *system* class loader first for
 * the classes an extension uses (the Tachiyomi source API, OkHttp, Kotlin…): in its own process that is its jar,
 * inside Kaori 2 it is Kaori 2's, which doesn't have them. This one asks the loader that defined it — Suwayomi's —
 * and otherwise does the same: those shared classes first, then the extension's own, then the parent.
 * Same constructors as the original (the second is Kotlin's for the default parent). No lambdas: every class this
 * file compiles to would have to be copied too.
 */
class ChildFirstURLClassLoader(urls: Array<URL>, parent: ClassLoader? = null) : URLClassLoader(urls, parent) {
    private val compartido: ClassLoader? = ChildFirstURLClassLoader::class.java.classLoader

    override fun loadClass(name: String, resolve: Boolean): Class<*> {
        synchronized(getClassLoadingLock(name)) {
            var c: Class<*>? = findLoadedClass(name)
            if (c == null && compartido != null) {
                try {
                    c = compartido.loadClass(name)
                } catch (_: ClassNotFoundException) {
                }
            }
            if (c == null) {
                c = try {
                    findClass(name)
                } catch (_: ClassNotFoundException) {
                    super.loadClass(name, resolve)
                }
            }
            if (resolve) resolveClass(c)
            return c!!
        }
    }

    override fun getResource(name: String): URL? = compartido?.getResource(name) ?: findResource(name) ?: super.getResource(name)

    override fun getResources(name: String): Enumeration<URL> {
        val todas = ArrayList<URL>()
        compartido?.getResources(name)?.let { todas.addAll(Collections.list(it)) }
        todas.addAll(Collections.list(findResources(name)))
        parent?.getResources(name)?.let { todas.addAll(Collections.list(it)) }
        return Collections.enumeration(todas)
    }

    override fun getResourceAsStream(name: String) = getResource(name)?.openStream()
}
