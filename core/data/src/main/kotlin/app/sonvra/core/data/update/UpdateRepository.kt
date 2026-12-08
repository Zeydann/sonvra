package app.sonvra.core.data.update

import app.sonvra.core.data.settings.SettingsRepository
import app.sonvra.core.data.settings.UpdateCacheSnapshot
import app.sonvra.core.domain.DebugReleaseInjector
import app.sonvra.core.domain.ReleaseFeed
import app.sonvra.core.domain.ReleaseInfo
import app.sonvra.core.domain.SemanticVersion
import app.sonvra.core.domain.UpdateConfig
import app.sonvra.core.domain.UpdateErrorKind
import app.sonvra.core.domain.UpdateFetchResult
import app.sonvra.core.domain.UpdateState
import java.util.Optional
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Singleton
class UpdateRepository internal constructor(
    private val feed: ReleaseFeed,
    private val settingsRepository: SettingsRepository,
    private val debugInjector: Optional<DebugReleaseInjector>,
    private val nowMs: () -> Long,
) {
    @Inject
    constructor(
        feed: ReleaseFeed,
        settingsRepository: SettingsRepository,
        debugInjector: Optional<DebugReleaseInjector>,
    ) : this(
        feed = feed,
        settingsRepository = settingsRepository,
        debugInjector = debugInjector,
        nowMs = System::currentTimeMillis,
    )

    private val mutex = Mutex()
    private val _state = MutableStateFlow(UpdateState())
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    val supportsDebugSimulation: Boolean
        get() = debugInjector.isPresent

    /**
     * Checks at most once every 24 hours on startup when the toggle is ON.
     * Failures are silent in the background so offline or private-repo users
     * are never interrupted.
     */
    suspend fun checkOnStartup(currentVersionName: String) {
        check(currentVersionName = currentVersionName, manual = false)
    }

    /** Manual check from Settings; bypasses the 24-hour gate when enabled. */
    suspend fun checkManually(currentVersionName: String) {
        check(currentVersionName = currentVersionName, manual = true)
    }

    suspend fun setCheckForUpdates(enabled: Boolean) {
        settingsRepository.setCheckForUpdates(enabled)
        if (!enabled) {
            _state.update {
                it.copy(
                    checking = false,
                    available = null,
                    upToDateNotice = false,
                    manualError = null,
                )
            }
        }
    }

    fun dismissForSession() {
        _state.update { it.copy(dismissedForSession = true) }
    }

    suspend fun skipVersion(versionName: String) {
        settingsRepository.setSkippedUpdateVersion(versionName)
        _state.update {
            it.copy(
                skippedVersion = versionName,
                dismissedForSession = true,
            )
        }
    }

    /** Debug-only helper to preview the update card on a device. */
    fun simulateUpdateForDebug() {
        val sample = debugInjector.orElse(null)?.sampleRelease() ?: return
        _state.update {
            it.copy(
                checking = false,
                available = sample,
                skippedVersion = null,
                dismissedForSession = false,
                upToDateNotice = false,
                manualError = null,
            )
        }
    }

    private suspend fun check(currentVersionName: String, manual: Boolean) = mutex.withLock {
        val currentVersion = SemanticVersion.parseOrNull(currentVersionName) ?: return
        val enabled = settingsRepository.current().checkForUpdates
        if (!enabled) {
            _state.update {
                it.copy(
                    checking = false,
                    available = null,
                    upToDateNotice = false,
                    manualError = null,
                )
            }
            return
        }

        val cache = settingsRepository.readUpdateCache()
        val cachedNewer = cache.toReleaseIfNewer(currentVersion)
        val now = nowMs()

        if (!manual &&
            cache.lastCheckedAtMs > 0L &&
            now - cache.lastCheckedAtMs in 0 until UpdateConfig.CHECK_INTERVAL_MS
        ) {
            _state.update {
                it.copy(
                    checking = false,
                    available = cachedNewer,
                    skippedVersion = cache.skippedVersion,
                    manualError = null,
                )
            }
            return
        }

        if (manual) {
            _state.update {
                it.copy(
                    checking = true,
                    upToDateNotice = false,
                    manualError = null,
                )
            }
        }

        when (val result = feed.fetchLatest(currentVersion.versionName, cache.etag)) {
            is UpdateFetchResult.Available -> {
                val release = result.release
                val isNewer = release.version > currentVersion
                settingsRepository.saveUpdateCheck(
                    checkedAtMs = now,
                    etag = result.etag,
                    cachedVersion = release.version.versionName,
                    cachedUrl = release.htmlUrl,
                    cachedNotes = release.notes,
                )
                _state.update {
                    val versionChanged = isNewer && release.version != it.available?.version
                    it.copy(
                        checking = false,
                        available = if (isNewer) release else null,
                        skippedVersion = cache.skippedVersion,
                        dismissedForSession = if ((manual && isNewer) || versionChanged) {
                            false
                        } else {
                            it.dismissedForSession
                        },
                        upToDateNotice = manual && !isNewer,
                        manualError = null,
                    )
                }
            }

            is UpdateFetchResult.NotModified -> {
                settingsRepository.saveUpdateCheckedTime(now, result.etag)
                _state.update {
                    it.copy(
                        checking = false,
                        available = cachedNewer,
                        skippedVersion = cache.skippedVersion,
                        dismissedForSession = if (manual && cachedNewer != null) false else it.dismissedForSession,
                        upToDateNotice = manual && cachedNewer == null,
                        manualError = null,
                    )
                }
            }

            UpdateFetchResult.None -> {
                settingsRepository.saveUpdateCheck(
                    checkedAtMs = now,
                    etag = null,
                    cachedVersion = null,
                    cachedUrl = null,
                    cachedNotes = null,
                )
                _state.update {
                    it.copy(
                        checking = false,
                        available = null,
                        skippedVersion = cache.skippedVersion,
                        upToDateNotice = manual,
                        manualError = null,
                    )
                }
            }

            UpdateFetchResult.Offline -> handleFailure(manual, UpdateErrorKind.OFFLINE, cachedNewer, cache.skippedVersion)
            UpdateFetchResult.RateLimited -> handleFailure(manual, UpdateErrorKind.RATE_LIMITED, cachedNewer, cache.skippedVersion)
            UpdateFetchResult.NotFound,
            UpdateFetchResult.Failed,
            -> handleFailure(manual, UpdateErrorKind.UNAVAILABLE, cachedNewer, cache.skippedVersion)
        }
    }

    private fun handleFailure(
        manual: Boolean,
        kind: UpdateErrorKind,
        cachedNewer: ReleaseInfo?,
        skippedVersion: String?,
    ) {
        _state.update {
            it.copy(
                checking = false,
                available = cachedNewer,
                skippedVersion = skippedVersion,
                upToDateNotice = false,
                manualError = if (manual) kind else null,
            )
        }
    }

    private fun UpdateCacheSnapshot.toReleaseIfNewer(current: SemanticVersion): ReleaseInfo? {
        val version = SemanticVersion.parseOrNull(cachedVersion) ?: return null
        if (version <= current) return null
        val url = cachedUrl?.takeIf(UpdateConfig::isAllowedReleaseUrl) ?: return null
        return ReleaseInfo(
            version = version,
            htmlUrl = url,
            notes = cachedNotes.orEmpty(),
        )
    }
}
