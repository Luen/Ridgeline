package space.wanderstories.ridgeline

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import space.wanderstories.ridgeline.data.LocalLogbookRepository
import space.wanderstories.ridgeline.data.SyncState
import space.wanderstories.ridgeline.data.TrackPoint
import space.wanderstories.ridgeline.data.WaypointCategory
import java.io.File

@RunWith(RobolectricTestRunner::class)
class LocalLogbookRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var logbook: LocalLogbookRepository

    @Before
    fun setUp() {
        logbook = LocalLogbookRepository(folder.root)
    }

    /** A second instance reads from disk, as the app does after a restart. */
    private fun afterRestart() = LocalLogbookRepository(folder.root)

    private suspend fun LocalLogbookRepository.waypoints() = observeWaypoints("").first()

    private suspend fun LocalLogbookRepository.tracks() = observeTracks("").first()

    private suspend fun addCamp(name: String = "Camp") =
        logbook.addWaypoint(name, WaypointCategory.CAMP, -41.5, 146.25, 812.5, "Near \"creek\"\nflat")

    private suspend fun saveTrack(points: List<TrackPoint>) = logbook.saveRecordedTrack(
        "Ridge", "Windy", 1234.5, 100.0, 90.0, 10.0, 110.0, 3_600_000L, points
    )

    @Test
    fun `a waypoint survives a restart unchanged`() = runTest {
        assertEquals(SyncState.LOCAL, addCamp().getOrThrow())
        val saved = logbook.waypoints().single()
        val restored = afterRestart().waypoints().single()
        assertEquals(saved, restored)
        assertEquals(-41.5, restored.latitude, 0.0)
        assertEquals("Near \"creek\"\nflat", restored.notes)
    }

    @Test
    fun `a track survives a restart with every point and time`() = runTest {
        val points = List(300) { TrackPoint(-41.5 + it / 1e4, 146.25, 800.0 + it, 1_798_000_000_000L + it) }
        saveTrack(points).getOrThrow()
        val restored = afterRestart().tracks().single()
        assertEquals(points, restored.parsedPoints())
        assertEquals(logbook.tracks().single(), restored)
    }

    @Test
    fun `a long track is reduced to what an account accepts, keeping both ends`() = runTest {
        val points = List(5000) { TrackPoint(it / 1e3, 0.0, 0.0, it.toLong()) }
        saveTrack(points).getOrThrow()
        val saved = logbook.tracks().single().parsedPoints()
        assertEquals(480, saved.size)
        assertEquals(points.first(), saved.first())
        assertEquals(points.last(), saved.last())
    }

    @Test
    fun `edits and deletions survive a restart`() = runTest {
        addCamp("Keep")
        addCamp("Remove")
        val (keep, remove) = logbook.waypoints().sortedBy { it.name }
        logbook.updateWaypoint(keep.id, "Renamed", WaypointCategory.WATER, 1.0, 2.0, 3.0, "").getOrThrow()
        logbook.deleteWaypoint(remove.id).getOrThrow()
        val restored = afterRestart().waypoints().single()
        assertEquals("Renamed", restored.name)
        assertEquals(WaypointCategory.WATER, restored.parsedCategory())
        assertEquals(keep.createdAt, restored.createdAt)
    }

    @Test
    fun `one damaged file does not hide the others and is not deleted`() = runTest {
        addCamp()
        val damaged = File(folder.root, "waypoints/damaged.json").apply { writeText("{\"id\":") }
        assertEquals("Camp", afterRestart().waypoints().single().name)
        assertTrue(damaged.exists())
    }

    @Test
    fun `invalid input is refused and nothing is saved`() = runTest {
        assertTrue(addCamp("  ").isFailure)
        assertTrue(logbook.addWaypoint("X", WaypointCategory.CAMP, 91.0, 0.0, 0.0, "").isFailure)
        assertTrue(logbook.addWaypoint("X", WaypointCategory.CAMP, Double.NaN, 0.0, 0.0, "").isFailure)
        assertTrue(afterRestart().waypoints().isEmpty())
    }

    @Test
    fun `a failed save is reported, so a recording is not discarded`() = runTest {
        File(folder.root, "tracks").writeText("a file where the folder should be")
        assertTrue(saveTrack(listOf(TrackPoint(1.0, 2.0))).isFailure)
        assertTrue(logbook.tracks().isEmpty())
    }
}
