package com.folio.core.domain.model

data class GenreReadCount(val genre: String, val mediaCount: Int)

data class ReadingStatistics(
    val totalChapters: Int,
    val totalEpisodes: Int,
    val timeSpentMs: Long,
    val activeDayEpochs: Set<Long>,
    val topGenres: List<GenreReadCount>,
)
