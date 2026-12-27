package kaori.app

/**
 * The server's own copy of every page it shows (Suwayomi's manga-cache, in Kaori 2's temp folder): it speeds up
 * opening a page again, but Suwayomi never deletes it (895 MB after a day of reading). Kaori 2 keeps it in check —
 * pages older than a week go, and it never passes 1 GB — and Apariencia shows it with a «Vaciar» button. Downloads
 * (Descargas) are elsewhere and never touched. Given by the platform (Windows: LimpiezaCache).
 */
interface CachePaginas {
    /** Bytes it takes now. */
    suspend fun tamano(): Long

    /** Old pages out, and the oldest until it's under the limit. */
    suspend fun limpiar()

    /** Everything out (pages come back from the site when shown again). */
    suspend fun vaciar()
}
