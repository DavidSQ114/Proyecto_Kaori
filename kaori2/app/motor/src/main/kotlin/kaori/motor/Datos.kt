package kaori.motor

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** A series as the engine keeps it: its source's data plus what the user did with it. */
data class FilaManga(
    val id: Int,
    val fuente: Long,
    val url: String,
    val titulo: String,
    val autor: String?,
    val artista: String?,
    val descripcion: String?,
    val generos: List<String>,
    val estado: Int,
    val portada: String?,
    val inicializada: Boolean,
    val biblioteca: Boolean,
    /** Seconds. */
    val bibliotecaDesde: Long?,
    val memo: String?,
)

data class FilaCapitulo(
    val id: Int,
    val manga: Int,
    val url: String,
    val nombre: String,
    val numero: Double,
    /** Milliseconds (0: the site gives no date). */
    val fecha: Long,
    val orden: Int,
    val scan: String?,
    val leido: Boolean,
    val marcado: Boolean,
    val ultimaPagina: Int,
    val paginas: Int,
    /** Seconds: when the engine first saw it. */
    val obtenido: Long,
    val memo: String?,
)

/**
 * The engine's database (SQLite, inside the app's folder): the series met in the sources, their chapters and what
 * was read. Ids are the screens' ids (what Suwayomi's database gives on the PC). Called off the interface thread.
 */
class Datos(context: Context) : SQLiteOpenHelper(context, "motor.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE manga(
                id INTEGER PRIMARY KEY AUTOINCREMENT, fuente INTEGER NOT NULL, url TEXT NOT NULL,
                titulo TEXT NOT NULL DEFAULT '', autor TEXT, artista TEXT, descripcion TEXT,
                generos TEXT NOT NULL DEFAULT '', estado INTEGER NOT NULL DEFAULT 0, portada TEXT,
                inicializada INTEGER NOT NULL DEFAULT 0, biblioteca INTEGER NOT NULL DEFAULT 0, biblioteca_desde INTEGER,
                memo TEXT, UNIQUE(fuente, url))""",
        )
        db.execSQL(
            """CREATE TABLE capitulo(
                id INTEGER PRIMARY KEY AUTOINCREMENT, manga INTEGER NOT NULL REFERENCES manga(id) ON DELETE CASCADE,
                url TEXT NOT NULL, nombre TEXT NOT NULL DEFAULT '', numero REAL NOT NULL DEFAULT -1,
                fecha INTEGER NOT NULL DEFAULT 0, orden INTEGER NOT NULL DEFAULT 0, scan TEXT,
                leido INTEGER NOT NULL DEFAULT 0, marcado INTEGER NOT NULL DEFAULT 0, ultima_pagina INTEGER NOT NULL DEFAULT 0,
                paginas INTEGER NOT NULL DEFAULT 0, obtenido INTEGER NOT NULL DEFAULT 0, memo TEXT, UNIQUE(manga, url))""",
        )
        db.execSQL("CREATE INDEX capitulo_manga ON capitulo(manga)")
        db.execSQL("CREATE TABLE meta(clave TEXT PRIMARY KEY, valor TEXT)")
    }

    override fun onUpgrade(db: SQLiteDatabase, antes: Int, ahora: Int) {}

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
        db.enableWriteAheadLogging()
    }

    // --- Series ---

    /** The id of the series [url] of [fuente], created (with what the listing gave) if new. Saved data isn't overwritten
     *  by a listing's, except the cover and title when it never had them. */
    fun idManga(fuente: Long, url: String, titulo: String, portada: String?): Int {
        val db = writableDatabase
        db.rawQuery("SELECT id, portada FROM manga WHERE fuente = ? AND url = ?", arrayOf(fuente.toString(), url)).use { c ->
            if (c.moveToFirst()) {
                val id = c.getInt(0)
                if (c.isNull(1) && portada != null) db.update("manga", ContentValues().apply { put("portada", portada) }, "id = ?", arrayOf(id.toString()))
                return id
            }
        }
        return db.insertOrThrow("manga", null, ContentValues().apply {
            put("fuente", fuente); put("url", url); put("titulo", titulo); put("portada", portada)
        }).toInt()
    }

    fun manga(id: Int): FilaManga? =
        readableDatabase.rawQuery("SELECT * FROM manga WHERE id = ?", arrayOf(id.toString())).use { if (it.moveToFirst()) it.manga() else null }

    fun mangas(ids: Collection<Int>): List<FilaManga> {
        if (ids.isEmpty()) return emptyList()
        return ids.chunked(500).flatMap { trozo ->
            readableDatabase.rawQuery("SELECT * FROM manga WHERE id IN (${trozo.joinToString(",")})", null).use { it.todos { manga() } }
        }
    }

    fun biblioteca(): List<FilaManga> =
        readableDatabase.rawQuery("SELECT * FROM manga WHERE biblioteca = 1", null).use { it.todos { manga() } }

    fun todasLasSeries(): List<FilaManga> =
        readableDatabase.rawQuery("SELECT * FROM manga", null).use { it.todos { manga() } }

    /** What the site said of the series (the details page). */
    fun guardarDetalles(id: Int, titulo: String, autor: String?, artista: String?, descripcion: String?, generos: List<String>,
                        estado: Int, portada: String?, memo: String?) {
        writableDatabase.update("manga", ContentValues().apply {
            if (titulo.isNotBlank()) put("titulo", titulo)
            put("autor", autor); put("artista", artista); put("descripcion", descripcion)
            put("generos", generos.joinToString(SEPARADOR)); put("estado", estado)
            if (!portada.isNullOrBlank()) put("portada", portada)
            put("inicializada", 1); put("memo", memo)
        }, "id = ?", arrayOf(id.toString()))
    }

    fun ponerEnBiblioteca(id: Int, si: Boolean) {
        writableDatabase.update("manga", ContentValues().apply {
            put("biblioteca", if (si) 1 else 0)
            if (si) put("biblioteca_desde", System.currentTimeMillis() / 1000) else putNull("biblioteca_desde")
        }, "id = ?", arrayOf(id.toString()))
    }

    // --- Chapters ---

    fun capitulos(manga: Int): List<FilaCapitulo> =
        readableDatabase.rawQuery("SELECT * FROM capitulo WHERE manga = ? ORDER BY orden", arrayOf(manga.toString())).use { it.todos { capitulo() } }

    fun capitulosDe(mangas: Collection<Int>): Map<Int, List<FilaCapitulo>> {
        if (mangas.isEmpty()) return emptyMap()
        return mangas.chunked(500).flatMap { trozo ->
            readableDatabase.rawQuery("SELECT * FROM capitulo WHERE manga IN (${trozo.joinToString(",")}) ORDER BY orden", null).use { it.todos { capitulo() } }
        }.groupBy { it.manga }
    }

    fun capitulo(id: Int): FilaCapitulo? =
        readableDatabase.rawQuery("SELECT * FROM capitulo WHERE id = ?", arrayOf(id.toString())).use { if (it.moveToFirst()) it.capitulo() else null }

    fun sinLeer(manga: Int): Int =
        readableDatabase.rawQuery("SELECT COUNT(*) FROM capitulo WHERE manga = ? AND leido = 0", arrayOf(manga.toString())).use { it.moveToFirst(); it.getInt(0) }

    /** Unread chapters of each series. */
    fun sinLeerDe(mangas: Collection<Int>): Map<Int, Int> {
        if (mangas.isEmpty()) return emptyMap()
        return readableDatabase.rawQuery(
            "SELECT manga, SUM(leido = 0) FROM capitulo WHERE manga IN (${mangas.joinToString(",")}) GROUP BY manga", null,
        ).use { it.todos { getInt(0) to getInt(1) } }.toMap()
    }

    /** The site's chapter list, as it is now: new ones are added (seen now), known ones keep what was read, and those
     *  the site no longer lists are removed. [nuevos] in the site's order (newest first). */
    fun guardarCapitulos(manga: Int, nuevos: List<CapituloSitio>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val conocidos = capitulos(manga).associateBy { it.url }
            val ahora = System.currentTimeMillis() / 1000
            nuevos.forEachIndexed { i, c ->
                val v = ContentValues().apply {
                    put("nombre", c.nombre); put("numero", c.numero); put("fecha", c.fecha)
                    put("orden", nuevos.size - i); put("scan", c.scan); put("memo", c.memo)
                }
                val viejo = conocidos[c.url]
                if (viejo != null) db.update("capitulo", v, "id = ?", arrayOf(viejo.id.toString()))
                else db.insert("capitulo", null, v.apply { put("manga", manga); put("url", c.url); put("obtenido", ahora) })
            }
            val siguen = nuevos.mapTo(HashSet()) { it.url }
            conocidos.values.filter { it.url !in siguen }.forEach { db.delete("capitulo", "id = ?", arrayOf(it.id.toString())) }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun cambiarCapitulo(id: Int, leido: Boolean?, marcado: Boolean?, ultimaPagina: Int?, paginas: Int? = null) {
        val v = ContentValues().apply {
            leido?.let { put("leido", if (it) 1 else 0) }
            marcado?.let { put("marcado", if (it) 1 else 0) }
            ultimaPagina?.let { put("ultima_pagina", it) }
            paginas?.let { put("paginas", it) }
        }
        if (v.size() > 0) writableDatabase.update("capitulo", v, "id = ?", arrayOf(id.toString()))
    }

    // --- Engine settings ---

    fun meta(clave: String): String? =
        readableDatabase.rawQuery("SELECT valor FROM meta WHERE clave = ?", arrayOf(clave)).use { if (it.moveToFirst()) it.getString(0) else null }

    fun ponerMeta(clave: String, valor: String) {
        writableDatabase.insertWithOnConflict("meta", null, ContentValues().apply { put("clave", clave); put("valor", valor) }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun Cursor.manga() = FilaManga(
        id = entero("id"), fuente = getLong(getColumnIndexOrThrow("fuente")), url = texto("url")!!, titulo = texto("titulo").orEmpty(),
        autor = texto("autor"), artista = texto("artista"), descripcion = texto("descripcion"),
        generos = texto("generos").orEmpty().split(SEPARADOR).filter { it.isNotBlank() }, estado = entero("estado"),
        portada = texto("portada"), inicializada = entero("inicializada") == 1, biblioteca = entero("biblioteca") == 1,
        bibliotecaDesde = getColumnIndexOrThrow("biblioteca_desde").let { if (isNull(it)) null else getLong(it) }, memo = texto("memo"),
    )

    private fun Cursor.capitulo() = FilaCapitulo(
        id = entero("id"), manga = entero("manga"), url = texto("url")!!, nombre = texto("nombre").orEmpty(),
        numero = getDouble(getColumnIndexOrThrow("numero")), fecha = getLong(getColumnIndexOrThrow("fecha")), orden = entero("orden"),
        scan = texto("scan"), leido = entero("leido") == 1, marcado = entero("marcado") == 1, ultimaPagina = entero("ultima_pagina"),
        paginas = entero("paginas"), obtenido = getLong(getColumnIndexOrThrow("obtenido")), memo = texto("memo"),
    )

    private fun Cursor.entero(columna: String) = getInt(getColumnIndexOrThrow(columna))
    private fun Cursor.texto(columna: String): String? = getColumnIndexOrThrow(columna).let { if (isNull(it)) null else getString(it) }
    private inline fun <T> Cursor.todos(fila: Cursor.() -> T): List<T> = buildList { while (moveToNext()) add(fila()) }

    private companion object {
        // Genres are kept as one text; a character no genre has
        const val SEPARADOR = "\u001F"
    }

    /** A whole, consistent copy of the database in one file (for the daily backup): the WAL written in first. */
    @Synchronized
    fun copiarA(destino: java.io.File) {
        destino.delete()
        val db = writableDatabase
        runCatching { db.execSQL("VACUUM INTO ?", arrayOf(destino.absolutePath)) }.onFailure {
            // SQLite older than 3.27 (Android 9-10): checkpoint, then the file as it is
            db.rawQuery("PRAGMA wal_checkpoint(FULL)", null).use { it.moveToFirst() }
            java.io.File(db.path).copyTo(destino, overwrite = true)
        }
    }
}

/** A chapter as the site lists it now (what [Datos.guardarCapitulos] takes). */
data class CapituloSitio(
    val url: String,
    val nombre: String,
    val numero: Double,
    /** Milliseconds (0: no date). */
    val fecha: Long,
    val scan: String?,
    val memo: String?,
)
