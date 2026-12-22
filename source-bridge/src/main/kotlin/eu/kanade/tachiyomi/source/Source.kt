package eu.kanade.tachiyomi.source

import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import rx.Observable

interface Source {
    val id: Long
    val name: String
    val lang: String get() = ""
    val language: String get() = when (lang) { "all" -> "mul"; "", "other" -> "und"; else -> lang }
    val supportsLatest: Boolean get() = false
    fun getFilterList(): FilterList = FilterList()
    suspend fun getPopularManga(page: Int): MangasPage = fetchPopularManga(page).awaitOne()
    suspend fun getLatestUpdates(page: Int): MangasPage = fetchLatestUpdates(page).awaitOne()
    suspend fun getSearchManga(page: Int, query: String, filters: FilterList): MangasPage = fetchSearchManga(page, query, filters).awaitOne()
    suspend fun getMangaDetails(manga: SManga): SManga = fetchMangaDetails(manga).awaitOne()
    suspend fun getChapterList(manga: SManga): List<SChapter> = fetchChapterList(manga).awaitOne()
    suspend fun getPageList(chapter: SChapter): List<Page> = fetchPageList(chapter).awaitOne()
    suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate = SMangaUpdate(
        if (fetchDetails) getMangaDetails(manga) else manga,
        if (fetchChapters) getChapterList(manga) else chapters,
    )

    fun fetchPopularManga(page: Int): Observable<MangasPage> = throw UnsupportedOperationException()
    fun fetchLatestUpdates(page: Int): Observable<MangasPage> = throw UnsupportedOperationException()
    fun fetchSearchManga(page: Int, query: String, filters: FilterList): Observable<MangasPage> = throw UnsupportedOperationException()
    fun fetchMangaDetails(manga: SManga): Observable<SManga> = throw UnsupportedOperationException()
    fun fetchChapterList(manga: SManga): Observable<List<SChapter>> = throw UnsupportedOperationException()
    fun fetchPageList(chapter: SChapter): Observable<List<Page>> = throw UnsupportedOperationException()
}
