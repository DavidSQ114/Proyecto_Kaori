package kaori.nucleo.anilist

// Kaori 1's AniList queries (integrations/anilist.py, identity.py, romance.py, covers.py), unchanged.
// "§" stands for GraphQL's "$" so Kotlin doesn't read it as a template.
private fun gql(texto: String) = texto.replace('§', '$')

internal const val CAMPOS_MEDIA =
    "id title { romaji english } synonyms averageScore popularity countryOfOrigin isAdult genres tags { name rank } coverImage { large }"

internal val CONSULTA_DETALLES = gql(
    """
query (§id: Int) {
  Media(id: §id) {
    title { romaji english native }
    description(asHtml: false)
    status
    format
    chapters
    volumes
    startDate { year }
    endDate { year }
    averageScore
    popularity
    favourites
    genres
    siteUrl
    countryOfOrigin
    coverImage { extraLarge }
    bannerImage
    reviews(sort: RATING_DESC, perPage: 3) {
      nodes { summary score rating ratingAmount siteUrl user { name } }
    }
  }
}
""",
)

internal val CONSULTA_RECOMENDACIONES_ID = gql(
    "query (§id: Int) { Media(id: §id, type: MANGA) { recommendations(sort: RATING_DESC, perPage: 25) { " +
        "nodes { rating mediaRecommendation { $CAMPOS_MEDIA } } } } }",
)

internal val CONSULTA_EQUIPO = gql(
    "query (§id: Int) { Media(id: §id, type: MANGA) { staff(perPage: 10, sort: [RELEVANCE]) { " +
        "edges { role node { id name { full native } } } } } }",
)

internal val CONSULTA_OBRAS = gql(
    "query (§id: Int) { Staff(id: §id) { name { full native } " +
        "staffMedia(type: MANGA, sort: [POPULARITY_DESC], perPage: 25) { edges { staffRole node { $CAMPOS_MEDIA } } } } }",
)

internal val CONSULTA_BUSCAR = gql(
    "query (§search: String) { Page(perPage: 8) { media(search: §search, type: MANGA, format_not: NOVEL) { $CAMPOS_MEDIA } } }",
)

internal val CONSULTA_RECOMENDACIONES = gql(
    "query (§search: String) { Media(search: §search, type: MANGA) { id title { romaji english native } synonyms " +
        "recommendations(sort: RATING_DESC, perPage: 16) { nodes { mediaRecommendation { $CAMPOS_MEDIA } } } } }",
)

internal val CONSULTA_POR_GENERO = gql(
    "query (§genres: [String]) { Page(perPage: 16) { " +
        "media(type: MANGA, genre_in: §genres, sort: POPULARITY_DESC, isAdult: false, format_not: NOVEL) { $CAMPOS_MEDIA } } }",
)

internal val CONSULTA_ROMANCE = gql(
    "query (§page: Int, §tag: String) { Page(page: §page, perPage: 50) { pageInfo { hasNextPage } " +
        "media(type: MANGA, tag_in: [§tag], minimumTagRank: 60, sort: POPULARITY_DESC) { title { romaji english native } synonyms } } }",
)

internal val CONSULTA_PORTADAS = gql(
    "query (§ids: [Int]) { Page(perPage: 50) { media(id_in: §ids, type: MANGA) { id coverImage { extraLarge } } } }",
)

internal val CONSULTA_PERSONAJES = gql(
    "query (§search: String) { Page(perPage: 4) { characters(search: §search) { name { full native alternative } " +
        "media(perPage: 4, type: MANGA) { nodes { id title { english romaji } } } } } }",
)

internal val CONSULTA_POR_TITULO = gql(
    "query (§search: String) { Page(perPage: 5) { media(search: §search, type: MANGA) { id title { english romaji native } synonyms } } }",
)
