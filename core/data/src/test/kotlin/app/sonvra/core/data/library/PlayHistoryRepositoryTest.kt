package app.sonvra.core.data.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.sonvra.core.domain.LOCAL_SOURCE_ID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayHistoryRepositoryTest {

    private lateinit var db: SonvraDatabase
    private lateinit var repository: DefaultPlayHistoryRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, SonvraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = DefaultPlayHistoryRepository(db.trackPlayDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun recordPlayIncrementsCountAndStampsTime() = runTest {
        repository.recordPlay(LOCAL_SOURCE_ID, "content://media/1")
        repository.recordPlay(LOCAL_SOURCE_ID, "content://media/1")

        val stats = db.trackPlayDao().stats(LOCAL_SOURCE_ID, "content://media/1")
        assertEquals(2, stats?.playCount)
        assertTrue((stats?.lastPlayedAtMs ?: 0L) > 0L)
    }

    @Test
    fun statsFlowCanBeReadThroughDao() = runTest {
        repository.recordPlay(LOCAL_SOURCE_ID, "content://media/2")

        val stats = db.trackPlayDao().observeStats(LOCAL_SOURCE_ID, "content://media/2").first()
        assertEquals(1, stats?.playCount)
    }

    @Test
    fun blankIdentifiersAreIgnored() = runTest {
        repository.recordPlay("", "content://media/3")
        repository.recordPlay(LOCAL_SOURCE_ID, "")

        assertEquals(null, db.trackPlayDao().stats("", "content://media/3"))
        assertEquals(null, db.trackPlayDao().stats(LOCAL_SOURCE_ID, ""))
    }
}
