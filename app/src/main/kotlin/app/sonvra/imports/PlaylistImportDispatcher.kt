package app.sonvra.imports

import app.sonvra.core.domain.ImportSource
import app.sonvra.core.domain.PlaylistImporter
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Both import routes implement the same contract; the UI picks one by
 * [ImportSource] so it never needs to know which module owns it.
 */
@Singleton
class PlaylistImportDispatcher @Inject constructor(
    importers: Set<@JvmSuppressWildcards PlaylistImporter>,
) {
    private val byKind = importers.associateBy { it.kind }

    fun importer(kind: ImportSource): PlaylistImporter? = byKind[kind]
}
