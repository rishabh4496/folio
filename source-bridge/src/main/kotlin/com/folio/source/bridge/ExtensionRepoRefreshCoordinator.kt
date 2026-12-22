package com.folio.source.bridge

import android.content.Context
import com.folio.core.domain.model.ExtensionRepo
import com.folio.core.domain.repository.ExtensionRepoRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class ExtensionRepoRefreshState(
    val refreshingRepoIds: Set<Long> = emptySet(),
    val catalogs: Map<Long, ExtensionCatalog> = emptyMap(),
    val errors: Map<Long, String> = emptyMap(),
) {
    val isRefreshing: Boolean get() = refreshingRepoIds.isNotEmpty()
}

@Singleton
class ExtensionRepoRefreshCoordinator @Inject constructor(
    private val repositories: ExtensionRepoRepository,
    private val client: ExtensionRepoClient,
    private val ratingPreferences: ExtensionContentRatingPreferences,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refreshMutex = Mutex()
    private val mutableState = MutableStateFlow(ExtensionRepoRefreshState())
    val state: StateFlow<ExtensionRepoRefreshState> = mutableState.asStateFlow()
    @Volatile private var monitor: Job? = null

    @Synchronized
    fun start() {
        if (monitor != null) return
        monitor = scope.launch {
            repositories.observeRepositories().collectLatest(::refresh)
        }
    }

    fun refreshEnabledRepositories(): Job = scope.launch {
        refresh(repositories.observeRepositories().first())
    }

    private suspend fun refresh(saved: List<ExtensionRepo>) = refreshMutex.withLock {
        val enabled = saved.filter(ExtensionRepo::enabled)
        val enabledIds = enabled.mapTo(mutableSetOf(), ExtensionRepo::id)
        mutableState.update {
            it.copy(
                refreshingRepoIds = enabledIds,
                catalogs = it.catalogs.filterKeys(enabledIds::contains),
                errors = it.errors.filterKeys(enabledIds::contains),
            )
        }
        try {
            kotlinx.coroutines.coroutineScope {
                enabled.map { repository ->
                    async { refreshOne(repository) }
                }.awaitAll()
            }
        } finally {
            mutableState.update { it.copy(refreshingRepoIds = emptySet()) }
        }
    }

    private suspend fun refreshOne(repository: ExtensionRepo) {
        try {
            val remote = client.fetch(repository)
            val safeCatalog = remote.copy(
                extensions = remote.extensions.filter { ratingPreferences.allows(it.contentRating) }.toList(),
            )
            mutableState.update {
                it.copy(
                    catalogs = it.catalogs + (repository.id to safeCatalog),
                    errors = it.errors - repository.id,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            mutableState.update { it.copy(errors = it.errors + (repository.id to (error.message ?: "Repository refresh failed"))) }
        }
    }
}

enum class ExtensionContentRatingLevel { SAFE, MIXED, ADULT }

@Singleton
class ExtensionContentRatingPreferences @Inject constructor(@ApplicationContext context: Context) {
    private val preferences = context.getSharedPreferences("folio_extension_ratings", Context.MODE_PRIVATE)

    var level: ExtensionContentRatingLevel
        get() = preferences.getString(KEY_LEVEL, null)
            ?.let { runCatching { ExtensionContentRatingLevel.valueOf(it) }.getOrNull() }
            ?: ExtensionContentRatingLevel.SAFE
        set(value) {
            preferences.edit().putString(KEY_LEVEL, value.name).apply()
        }

    fun allows(rating: ContentRating): Boolean = allows(rating, level)

    companion object {
        private const val KEY_LEVEL = "maximum_content_rating"

        fun allows(rating: ContentRating, level: ExtensionContentRatingLevel): Boolean = when (rating) {
            ContentRating.SAFE -> true
            ContentRating.MIXED -> level != ExtensionContentRatingLevel.SAFE
            ContentRating.ADULT -> level == ExtensionContentRatingLevel.ADULT
        }
    }
}
