package space.wanderstories.ridgeline

import android.app.Notification
import android.content.Intent
import android.content.pm.ServiceInfo
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import space.wanderstories.ridgeline.recording.RecordingService

@RunWith(RobolectricTestRunner::class)
class RecordingServiceTest {

    @Test
    fun `runs as a location service and shows whether recording is paused`() {
        val controller = Robolectric.buildService(RecordingService::class.java, Intent()).create()
        val service = controller.get()

        service.onStartCommand(Intent(), 0, 1)
        assertEquals("Recording your track", title(service))
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION, service.foregroundServiceType)

        service.onStartCommand(Intent().putExtra("paused", true), 0, 2)
        assertEquals("Recording paused", title(service))
    }

    private fun title(service: RecordingService): String =
        shadowOf(service).lastForegroundNotification.extras
            .getCharSequence(Notification.EXTRA_TITLE).toString()
}
