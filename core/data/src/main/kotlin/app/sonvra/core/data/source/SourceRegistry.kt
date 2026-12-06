package app.sonvra.core.data.source

import app.sonvra.core.data.network.PinCapture
import app.sonvra.core.data.network.SourceHttp
import app.sonvra.core.data.network.TlsPinning
import app.sonvra.core.data.network.sync
import app.sonvra.core.data.settings.SettingsRepository
import app.sonvra.core.domain.MusicSource
import app.sonvra.core.domain.SourceConfig
import app.sonvra.core.domain.SourceError
import app.sonvra.core.domain.SourceHealth
import app.sonvra.core.domain.SourceResult
import app.sonvra.core.domain.SourceType
import app.sonvra.core.domain.SourceUrl
import app.sonvra.core.domain.UrlCheck
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Data the editor submits; [password] is null when an edit keeps the old one. */
data class SourceDraft(
    val id: String? = null,
    val type: SourceType = SourceType.SUBSONIC,
    val displayName: String = "",
    val serverUrl: String = "",
    val username: String = "",
    val password: String? = null,
    val allowSelfSigned: Boolean = false,
    val allowCleartext: Boolean = false,
)

sealed interface ConnectionTest {
    data class Ok(val detail: String?) : ConnectionTest
    data class NeedsPin(
        val fingerprint: String,
        val changed: Boolean,
        val detail: String?,
    ) : ConnectionTest
    data class Failed(val error: SourceError) : ConnectionTest
}

/**
 * Owns configured sources: validation, secrets, priority, health and the
 * lazily-built client instances. Every source is built from its stored row, so
 * a disabled or deleted source cannot stay reachable by accident.
 */
@Singleton
class SourceRegistry @Inject constructor(
    private val dao: SourceDao,
    private val trackDao: SourceTrackDao,
    private val secrets: SecretStore,
    private val http: SourceHttp,
    private val factories: Set<@JvmSuppressWildcards SourceFactory>,
    private val settings: SettingsRepository,
) {

    private val mutex = Mutex()
    private val built = mutableMapOf<String, MusicSource>()

    val configs: Flow<List<SourceConfig>> = dao.observeAll()
        .onEach { rows -> http.policy.sync(rows.map { it.toDomain() }) }
        .map { rows -> rows.map { it.toDomain() } }

    suspend fun all(): List<SourceConfig> = dao.all().map { it.toDomain() }.also {
        http.policy.sync(it)
    }

    suspend fun enabled(): List<SourceConfig> = all().filter { it.enabled }

    suspend fun config(id: String): SourceConfig? = dao.byId(id)?.toDomain()

    suspend fun source(id: String): MusicSource? = mutex.withLock {
        val row = dao.byId(id) ?: return@withLock null
        if (!row.enabled) return@withLock null
        val config = row.toDomain()
        if (!isAllowed(config)) return@withLock null
        built[id]?.let { return@withLock it }
        val secret = if (config.type.requiresSecret()) {
            secrets.get(id) ?: return@withLock null
        } else {
            ""
        }
        val factory = factories.firstOrNull { it.type == config.type } ?: return@withLock null
        factory.create(config, secret, http.clientFor(config)).also { built[id] = it }
    }

    /** Enabled sources in priority order, skipping rows with no usable secret. */
    suspend fun activeSources(): List<MusicSource> {
        val rows = dao.enabled().map { it.toDomain() }
        http.policy.sync(dao.all().map { it.toDomain() })
        return rows.mapNotNull { row ->
            if (row.type.requiresSecret() && secrets.get(row.id) == null) null else source(row.id)
        }
    }

    /** One-time seeding: add a YouTube Music row when none exists yet. */
    suspend fun seedYoutubeMusicIfMissing(): Boolean {
        if (dao.all().any { it.type == SourceType.YOUTUBE_MUSIC.name }) return false
        val draft = SourceDraft(
            type = SourceType.YOUTUBE_MUSIC,
            displayName = YOUTUBE_MUSIC_NAME,
        )
        return save(draft) is SourceResult.Success
    }

    /**
     * Builds each active source and lets it warm any cached handshake. Runs
     * off the main thread; a failing source is simply skipped.
     */
    suspend fun warmUp() {
        if (!settings.current().ytMusicEnabled) return
        activeSources().forEach { source -> runCatching { source.warmUp() } }
    }

    suspend fun save(draft: SourceDraft): SourceResult<SourceConfig> {
        val isYtMusic = draft.type == SourceType.YOUTUBE_MUSIC
        if (isYtMusic && !settings.current().ytMusicEnabled) {
            return SourceResult.Failed(SourceError.Unsupported("YOUTUBE_DISABLED"))
        }

        val check = if (isYtMusic) null else SourceUrl.validate(draft.serverUrl)
        if (!isYtMusic && check !is UrlCheck.Ok) {
            return SourceResult.Failed(SourceError.InvalidUrl((check as UrlCheck.Invalid).problem.name))
        }
        if (!isYtMusic && check is UrlCheck.Ok && check.cleartext && !draft.allowCleartext) {
            return SourceResult.Failed(SourceError.InvalidUrl("CLEARTEXT_NOT_ALLOWED"))
        }
        if (!isYtMusic && draft.username.isBlank()) {
            return SourceResult.Failed(SourceError.InvalidInput("MISSING_USERNAME"))
        }
        if (factories.none { it.type == draft.type }) {
            return SourceResult.Failed(SourceError.Unsupported("source type"))
        }

        val existing = draft.id?.let { dao.byId(it) }
        val password = draft.password
        if (existing == null && !isYtMusic && password.isNullOrBlank()) {
            return SourceResult.Failed(SourceError.InvalidInput("MISSING_PASSWORD"))
        }

        val normalizedUrl = if (isYtMusic) YOUTUBE_MUSIC_URL else (check as UrlCheck.Ok).normalized
        val now = System.currentTimeMillis()
        val id = existing?.id ?: UUID.randomUUID().toString()
        val row = if (existing == null) {
            SourceEntity(
                id = id,
                type = draft.type.name,
                displayName = draft.displayName.trim()
                    .ifBlank { if (isYtMusic) YOUTUBE_MUSIC_NAME else normalizedUrl },
                serverUrl = normalizedUrl,
                username = if (isYtMusic) "" else draft.username.trim(),
                enabled = true,
                priority = (dao.all().maxOfOrNull { it.priority } ?: -1) + 1,
                allowSelfSigned = if (isYtMusic) false else draft.allowSelfSigned,
                allowCleartext = if (isYtMusic) false else draft.allowCleartext,
                certificatePin = null,
                healthStatus = "unreachable",
                healthDetail = "Not checked yet",
                lastCheckedAtMs = 0L,
                createdAtMs = now,
            )
        } else {
            val urlChanged = !isYtMusic && existing.serverUrl != normalizedUrl
            val userChanged = !isYtMusic && existing.username != draft.username.trim()
            val secretChanged = !isYtMusic && !password.isNullOrEmpty()
            val keepPin = !isYtMusic &&
                existing.allowSelfSigned &&
                draft.allowSelfSigned &&
                !urlChanged
            SourceEntity(
                id = id,
                type = existing.type,
                displayName = draft.displayName.trim()
                    .ifBlank { if (isYtMusic) YOUTUBE_MUSIC_NAME else normalizedUrl },
                serverUrl = if (existing.type == SourceType.YOUTUBE_MUSIC.name) {
                    YOUTUBE_MUSIC_URL
                } else {
                    normalizedUrl
                },
                username = if (existing.type == SourceType.YOUTUBE_MUSIC.name) {
                    ""
                } else {
                    draft.username.trim()
                },
                enabled = existing.enabled,
                priority = existing.priority,
                allowSelfSigned = if (isYtMusic) false else draft.allowSelfSigned,
                allowCleartext = if (isYtMusic) false else draft.allowCleartext,
                certificatePin = if (keepPin) existing.certificatePin else null,
                healthStatus = if (urlChanged || userChanged || secretChanged) {
                    "unreachable"
                } else {
                    existing.healthStatus
                },
                healthDetail = if (urlChanged || userChanged || secretChanged) {
                    "Not checked yet"
                } else {
                    existing.healthDetail
                },
                lastCheckedAtMs = if (urlChanged || userChanged || secretChanged) {
                    0L
                } else {
                    existing.lastCheckedAtMs
                },
                createdAtMs = existing.createdAtMs,
            )
        }

        if (!isYtMusic && !password.isNullOrEmpty()) secrets.put(id, password)
        dao.upsert(row)
        invalidate(id)
        http.policy.sync(all())
        return SourceResult.Success(row.toDomain())
    }

    suspend fun setEnabled(id: String, enabled: Boolean) {
        val row = dao.byId(id) ?: return
        dao.upsert(row.copy(enabled = enabled))
        invalidate(id)
        http.policy.sync(all())
    }

    suspend fun reorder(ids: List<String>) {
        ids.forEachIndexed { index, id -> dao.updatePriority(id, index) }
        invalidateAll()
    }

    suspend fun delete(id: String) {
        dao.delete(id)
        trackDao.deleteForSource(id)
        secrets.remove(id)
        invalidate(id)
        http.policy.sync(all())
    }

    suspend fun secret(id: String): String? = secrets.get(id)

    suspend fun test(id: String): ConnectionTest {
        val row = dao.byId(id) ?: return ConnectionTest.Failed(
            SourceError.Unavailable("Source was deleted"),
        )
        val config = row.toDomain()
        if (!isAllowed(config)) {
            return ConnectionTest.Failed(SourceError.Unsupported("YOUTUBE_DISABLED"))
        }
        val secret = if (config.type.requiresSecret()) {
            secrets.get(id) ?: return ConnectionTest.Failed(
                SourceError.Unauthorized("Password is not stored"),
            )
        } else {
            ""
        }
        val factory = factories.firstOrNull { it.type == config.type }
            ?: return ConnectionTest.Failed(SourceError.Unsupported("source type"))

        val first = runTest(factory, config, secret)
        if (!config.allowSelfSigned) {
            return finish(id, first)
        }

        if (config.certificatePin == null) {
            // First TOFU pass: capture the certificate, do not trust it yet.
            val capture = PinCapture()
            val captured = runTest(factory, config, secret, capture)
            val fingerprint = capture.fingerprint
            if (fingerprint != null && captured.isOk) {
                persistHealth(id, captured)
                return ConnectionTest.NeedsPin(
                    fingerprint = fingerprint,
                    changed = false,
                    detail = captured.detailOrNull(),
                )
            }
            return finish(id, captured, fallbackError = first)
        }

        if (first.isOk) return finish(id, first)

        // A pinned source failed: re-capture to tell a dead server from a
        // replaced certificate, and ask the user before trusting the new one.
        val capture = PinCapture()
        val captured = runTest(factory, config, secret, capture)
        val fingerprint = capture.fingerprint
        if (fingerprint != null && captured.isOk &&
            !TlsPinning.matches(config.certificatePin, fingerprint)
        ) {
            return ConnectionTest.NeedsPin(
                fingerprint = fingerprint,
                changed = true,
                detail = captured.detailOrNull(),
            )
        }
        return finish(id, first)
    }

    suspend fun confirmPin(id: String, fingerprint: String) {
        val row = dao.byId(id) ?: return
        dao.upsert(
            row.copy(
                certificatePin = fingerprint,
                healthStatus = "unreachable",
                healthDetail = "Certificate confirmed",
                lastCheckedAtMs = 0L,
            ),
        )
        invalidate(id)
    }

    suspend fun clearPin(id: String) {
        val row = dao.byId(id) ?: return
        dao.upsert(row.copy(certificatePin = null))
        invalidate(id)
    }

    private suspend fun runTest(
        factory: SourceFactory,
        config: SourceConfig,
        secret: String,
        capture: PinCapture? = null,
    ): SourceHealth {
        val source = factory.create(config, secret, http.clientFor(config, capture))
        return source.health()
    }

    private suspend fun finish(
        id: String,
        health: SourceHealth,
        fallbackError: SourceHealth? = null,
    ): ConnectionTest {
        val chosen = if (health.isOk) health else fallbackError ?: health
        persistHealth(id, chosen)
        return when (chosen) {
            is SourceHealth.Ok -> ConnectionTest.Ok(chosen.detail)
            is SourceHealth.Rejected -> ConnectionTest.Failed(
                SourceError.Unauthorized(chosen.reason),
            )
            is SourceHealth.Unreachable -> ConnectionTest.Failed(
                SourceError.Network(chosen.reason),
            )
        }
    }

    private suspend fun persistHealth(id: String, health: SourceHealth) {
        val row = dao.byId(id) ?: return
        val status = when (health) {
            is SourceHealth.Ok -> "ok"
            is SourceHealth.Rejected -> "rejected"
            is SourceHealth.Unreachable -> "unreachable"
        }
        val detail = when (health) {
            is SourceHealth.Ok -> health.detail
            is SourceHealth.Rejected -> health.reason
            is SourceHealth.Unreachable -> health.reason
        }
        dao.upsert(
            row.copy(
                healthStatus = status,
                healthDetail = detail,
                lastCheckedAtMs = System.currentTimeMillis(),
            ),
        )
    }

    private fun SourceHealth.detailOrNull(): String? = when (this) {
        is SourceHealth.Ok -> detail
        is SourceHealth.Rejected -> reason
        is SourceHealth.Unreachable -> reason
    }

    private fun invalidate(id: String) {
        built.remove(id)
    }

    private fun invalidateAll() {
        built.clear()
    }

    /** The kill switch applies to every runtime path, not only the editor. */
    private suspend fun isAllowed(config: SourceConfig): Boolean =
        config.type != SourceType.YOUTUBE_MUSIC || settings.current().ytMusicEnabled
}

/** Credential-less sources never block on a stored secret. */
private fun SourceType.requiresSecret(): Boolean = this == SourceType.SUBSONIC

private const val YOUTUBE_MUSIC_URL = "https://music.youtube.com"
private const val YOUTUBE_MUSIC_NAME = "YouTube Music"

internal fun SourceEntity.toDomain(): SourceConfig = SourceConfig(
    id = id,
    type = runCatching { SourceType.valueOf(type) }.getOrDefault(SourceType.SUBSONIC),
    displayName = displayName,
    serverUrl = serverUrl,
    username = username,
    enabled = enabled,
    priority = priority,
    allowSelfSigned = allowSelfSigned,
    allowCleartext = allowCleartext,
    certificatePin = certificatePin,
    health = when (healthStatus) {
        "ok" -> SourceHealth.Ok(healthDetail)
        "rejected" -> SourceHealth.Rejected(healthDetail.orEmpty())
        else -> SourceHealth.Unreachable(healthDetail.orEmpty())
    },
    lastCheckedAtMs = lastCheckedAtMs,
    createdAtMs = createdAtMs,
)
