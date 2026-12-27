package kaori.nucleo.servidor

// The GraphQL Kaori 1 sends (integrations/queries.py), unchanged. "§" stands for GraphQL's "$" so
// Kotlin doesn't read "$id" as one of its own templates.
private fun gql(texto: String) = texto.replace('§', '$')

private val CAMPOS_CAPITULO = listOf(
    "sourceOrder", "chapterNumber", "name", "pageCount", "uploadDate",
    "isBookmarked", "isDownloaded", "isRead", "lastPageRead", "lastReadAt", "fetchedAt",
)
internal val CAPITULO = "id\n" + CAMPOS_CAPITULO.joinToString("\n")

internal const val EXTENSION = "pkgName iconUrl name lang versionName versionCode apkName apkUrl jarUrl isInstalled isNsfw contentWarning hasUpdate isObsolete"

internal const val MANGA_BASE = "id title author artist description genre status initialized inLibrary unreadCount realUrl thumbnailUrl sourceId"

internal object Consultas {
    val BIBLIOTECA = gql(
        """
        query GetLibrary(§first: Int, §after: Cursor) {
          mangas(condition: { inLibrary: true }, first: §first, after: §after) {
            nodes {
              $MANGA_BASE
              firstUnreadChapter { $CAPITULO }
              lastReadChapter { $CAPITULO }
              chapters { totalCount }
              inLibraryAt
              latestUploadedChapter { uploadDate }
              latestFetchedChapter { fetchedAt }
            }
            pageInfo { hasNextPage endCursor }
          }
        }
        """,
    )

    val FUENTES = """
        query GetSources {
          sources { nodes { id name lang iconUrl isConfigurable isNsfw extension { pkgName name } } }
        }
    """

    val MANGA = gql(
        """
        mutation FetchMangaAndChapters(§id: Int!) {
          fetchMangaAndChapters(input: { id: §id, fetchManga: true, fetchChapters: true }) {
            manga { $MANGA_BASE firstUnreadChapter { id } lastReadChapter { id } }
            chapters { $CAPITULO }
          }
        }
        """,
    )

    // Only the server's database: no request to the site (no internet, site down)
    val MANGA_GUARDADA = gql(
        """
        query GetStoredManga(§id: Int!) {
          manga(id: §id) {
            $MANGA_BASE
            firstUnreadChapter { id }
            lastReadChapter { id }
            chapters { nodes { $CAPITULO } }
          }
        }
        """,
    )

    val ULTIMAS_LECTURAS = gql("""
        query LastRead(§first: Int) {
          chapters(filter: { lastReadAt: { greaterThan: "0" } }, orderBy: LAST_READ_AT, orderByType: DESC, first: §first) {
            nodes { id name isRead lastPageRead lastReadAt pageCount manga { id title thumbnailUrl chapters { totalCount } } }
          }
        }
    """)

    val CAPITULOS_DESCARGADOS = """
        query GetDownloadedChapters {
          chapters(filter: { isDownloaded: { equalTo: true } }) {
            nodes { $CAPITULO manga { id title source { displayName } } }
          }
        }
    """

    val CAPITULOS = gql(
        """
        query GetChaptersManga(§mangaId: Int!) {
          chapters(condition: { mangaId: §mangaId }) { nodes { $CAPITULO } totalCount }
        }
        """,
    )

    val GENEROS = "query GetGenres { mangas { nodes { sourceId genre } } }"

    val TITULOS_Y_GENEROS = "query { mangas { nodes { title genre } } }"

    // Asks the site for one series (BL/GL and +18 filters, for series listed without genres)
    val GENEROS_DE = gql("mutation (§id: Int!) { fetchManga(input: {id: §id}) { manga { id genre } } }")

    val CALENDARIO = gql(
        """
        query GetSchedule(§ids: [Int!]) {
          mangas(filter: { id: { in: §ids } }) {
            nodes { id title status thumbnailUrl source { displayName } chapters { nodes { chapterNumber uploadDate fetchedAt } } }
          }
        }
        """,
    )

    val EXTENSIONES = gql(
        """
        mutation FetchExtensions(§input: FetchExtensionsInput = {}) {
          fetchExtensions(input: §input) { extensions { $EXTENSION } }
        }
        """,
    )

    val CAMBIAR_EXTENSION = gql(
        """
        mutation UpdateExtension(§pkgName: String!, §install: Boolean, §update: Boolean, §uninstall: Boolean) {
          updateExtension(input: { id: §pkgName, patch: { install: §install, update: §update, uninstall: §uninstall } }) {
            extension { $EXTENSION }
          }
        }
        """,
    )

    val PAGINAS_CAPITULO = gql(
        """
        mutation FetchChapterPages(§chapterId: Int!) {
          fetchChapterPages(input: { chapterId: §chapterId }) {
            chapter { id pageCount isDownloaded manga { id downloadCount } }
            pages
          }
        }
        """,
    )

    val CAMBIAR_CAPITULO = gql(
        """
        mutation UpdateChapter(§id: Int!, §isRead: Boolean, §isBookmarked: Boolean, §lastPageRead: Int) {
          updateChapter(input: { id: §id, patch: { isRead: §isRead, isBookmarked: §isBookmarked, lastPageRead: §lastPageRead } }) {
            chapter { $CAPITULO manga { id unreadCount } }
          }
        }
        """,
    )

    val CAMBIAR_CAPITULOS = gql(
        """
        mutation UpdateChapters(§ids: [Int!]!, §isRead: Boolean) {
          updateChapters(input: { ids: §ids, patch: { isRead: §isRead } }) { chapters { $CAPITULO } }
        }
        """,
    )

    val BORRAR_DESCARGA = gql(
        """
        mutation DeleteDownloadedChapter(§id: Int!) {
          deleteDownloadedChapter(input: { id: §id }) { chapters { id isDownloaded manga { id downloadCount } } }
        }
        """,
    )

    val EN_BIBLIOTECA = gql(
        """
        mutation SetMangaLibrary(§id: Int!, §inLibrary: Boolean!) {
          updateManga(input: { id: §id, patch: { inLibrary: §inLibrary } }) { manga { id title inLibrary inLibraryAt unreadCount } }
        }
        """,
    )

    val METAS_LECTOR = gql(
        """
        query GetReaderMeta(§id: Int!) {
          manga(id: §id) { id meta { key value } }
          metas { nodes { key value } }
        }
        """,
    )

    val PONER_META = gql(
        """
        mutation SetMangaMeta(§mangaId: Int!, §key: String!, §value: String!) {
          setMangaMeta(input: { meta: { mangaId: §mangaId, key: §key, value: §value } }) { meta { mangaId key value } }
        }
        """,
    )

    val METAS_GLOBALES = "query GetGlobalReaderMeta { metas { nodes { key value } } }"

    val PONER_META_GLOBAL = gql(
        """
        mutation SetGlobalMeta(§key: String!, §value: String!) {
          setGlobalMeta(input: { meta: { key: §key, value: §value } }) { meta { key value } }
        }
        """,
    )

    val ESTADO_DESCARGAS = """
        query GetDownloadStatus {
          downloadStatus { state queue { chapter { id name } manga { id title } progress state tries } }
        }
    """

    val ENCOLAR = gql("mutation EnqueueChapterDownload(§id: Int!) { enqueueChapterDownload(input: { id: §id }) { downloadStatus { state } } }")
    val ENCOLAR_VARIOS = gql("mutation EnqueueChapterDownloads(§ids: [Int!]!) { enqueueChapterDownloads(input: { ids: §ids }) { downloadStatus { state } } }")
    val QUITAR_DE_COLA = gql("mutation DequeueChapterDownload(§id: Int!) { dequeueChapterDownload(input: { id: §id }) { downloadStatus { state } } }")
    val REORDENAR = gql(
        "mutation ReorderChapterDownload(§chapterId: Int!, §to: Int!) { " +
            "reorderChapterDownload(input: { chapterId: §chapterId, to: §to }) { downloadStatus { state } } }",
    )
    val VACIAR_COLA = "mutation ClearDownloader { clearDownloader(input: {}) { downloadStatus { state } } }"
    val INICIAR_DESCARGAS = "mutation StartDownloader { startDownloader(input: {}) { downloadStatus { state } } }"
    val PARAR_DESCARGAS = "mutation StopDownloader { stopDownloader(input: {}) { downloadStatus { state } } }"

    val PAGINA_FUENTE = gql(
        """
        mutation GetSourceManga(§source: LongString!, §type: FetchSourceMangaType!, §page: Int!, §query: String, §filters: [FilterChangeInput!]) {
          fetchSourceManga(input: { source: §source, type: §type, page: §page, query: §query, filters: §filters }) {
            hasNextPage
            mangas { $MANGA_BASE firstUnreadChapter { id } lastReadChapter { id } chapters { totalCount } }
          }
        }
        """,
    )

    private const val HOJAS_FILTRO = """
        ... on CheckBoxFilter { type: __typename name checkBoxDefault: default }
        ... on HeaderFilter { type: __typename name }
        ... on SelectFilter { type: __typename name values selectDefault: default }
        ... on TriStateFilter { type: __typename name triStateDefault: default }
        ... on TextFilter { type: __typename name textDefault: default }
        ... on SortFilter { type: __typename name values sortDefault: default { index ascending } }
        ... on SeparatorFilter { type: __typename name }
    """

    private fun arbolFiltros(profundidad: Int): String =
        if (profundidad == 0) HOJAS_FILTRO
        else HOJAS_FILTRO + "... on GroupFilter { type: __typename name filters { " + arbolFiltros(profundidad - 1) + " } }"

    val FILTROS_FUENTE = gql("query GetSourceFilters(§id: LongString!) { source(id: §id) { filters { ${arbolFiltros(2)} } } }")

    val AJUSTES_SERVIDOR = "query GetServerSettings { settings { downloadAsCbz downloadsPath extensionRepos } }"

    val CAMBIAR_AJUSTES = gql(
        """
        mutation SetServerSettings(§settings: PartialSettingsTypeInput!) {
          setSettings(input: {settings: §settings}) { settings { downloadAsCbz downloadsPath extensionRepos } }
        }
        """,
    )

    // currentValue/default have different types per preference kind, hence the aliases
    val PREFERENCIAS_FUENTE = gql(
        """
        query GetSourcePreferences(§id: LongString!) {
          source(id: §id) {
            preferences {
              __typename
              ... on SwitchPreference { key title summary switchValue: currentValue switchDefault: default visible }
              ... on CheckBoxPreference { key title summary checkValue: currentValue checkDefault: default visible }
              ... on ListPreference { key title summary listValue: currentValue listDefault: default entries entryValues visible }
              ... on EditTextPreference { key title summary textValue: currentValue textDefault: default dialogTitle dialogMessage visible }
              ... on MultiSelectListPreference { key title summary multiValue: currentValue multiDefault: default entries entryValues visible }
            }
          }
        }
        """,
    )

    val CAMBIAR_PREFERENCIA = gql(
        """
        mutation UpdateSourcePreference(§source: LongString!, §change: SourcePreferenceChangeInput!) {
          updateSourcePreference(input: { source: §source, change: §change }) { source { id } }
        }
        """,
    )

    val FUENTES_DE_MANGAS = gql("query GetMangaSources(§ids: [Int!]) { mangas(filter: { id: { in: §ids } }) { nodes { id sourceId } } }")

    /** Kaori 2: title, genres and source of several series at once (+18 and BL/GL of Tus Lecturas). */
    val MANGAS_POR_ID = gql("query GetMangasById(§ids: [Int!]) { mangas(filter: { id: { in: §ids } }) { nodes { id title genre sourceId thumbnailUrl inLibrary } } }")

    val FUENTE_DE_MANGA = gql("query GetMangaSource(§id: Int!) { manga(id: §id) { source { id name displayName } } }")

    val DESCRIPCIONES = gql("query GetMangaDescriptions(§ids: [Int!]) { mangas(filter: { id: { in: §ids } }) { nodes { id description } } }")
}
