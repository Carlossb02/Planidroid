package es.planidroid.app

import android.content.Intent
import androidx.test.platform.app.InstrumentationRegistry
import es.planidroid.app.domain.CalendarDraft
import es.planidroid.app.domain.CalendarFiles
import es.planidroid.app.ui.calendarShareIntent
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CalendarSharingTest {
    @Test fun androidShareGrantsReadAccessToAnImportableCalendarAttachment()=runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val original=CalendarDraft("test","Excursión",1795939200000,1795942800000,notes="Llevar abrigo")
        val intent=calendarShareIntent(context,original)
        val attachment=checkNotNull(intent.clipData).getItemAt(0).uri
        assertEquals(Intent.ACTION_SEND,intent.action)
        assertEquals("text/calendar",intent.type)
        assertEquals("content",attachment.scheme)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION !=0)
        val bytes=checkNotNull(context.contentResolver.openInputStream(attachment)).use{it.readBytes()}
        val exported=CalendarFiles.parse(bytes).events.single()
        assertEquals(original.copy(sourceId=exported.sourceId),exported)
    }
}
