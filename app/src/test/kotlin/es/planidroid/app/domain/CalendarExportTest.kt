package es.planidroid.app.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class CalendarExportTest {
    private val zone=ZoneId.of("Europe/Madrid")
    private val created=Instant.parse("2026-11-27T12:00:00Z")

    @Test fun timedEventRoundTripsWithItsTextAndFreeStatus(){
        val start=Instant.parse("2026-11-29T09:00:00Z").toEpochMilli()
        val notes="Preparación, revisión; café 🍵 ".repeat(8).trim()+"\nTraer \\ documentación"
        val original=CalendarDraft("draft-a","Reunión, día 2",start,start+3_600_000,
            location="Madrid; calle 1",notes=notes,blocksTime=false)

        val bytes=CalendarExport.write(original,zone,created)
        val text=bytes.toString(Charsets.UTF_8)
        assertTrue(text.contains("DTSTART:20261129T090000Z"))
        assertTrue(text.contains("\r\n "))
        assertTrue(text.split("\r\n").all{it.toByteArray(Charsets.UTF_8).size<=75})
        val event=CalendarFiles.parse(bytes,zone).events.single()
        assertEquals(original.copy(sourceId=event.sourceId),event)
        assertEquals(event.sourceId,CalendarFiles.parse(CalendarExport.write(original,zone,created.plusSeconds(2)),zone)
            .events.single().sourceId)
    }

    @Test fun allDayEventUsesAnExclusiveEndDate(){
        val day=LocalDate.of(2026,11,29)
        val start=day.atStartOfDay(zone).toInstant().toEpochMilli()
        val end=day.plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
        val event=CalendarDraft("draft-b","Dos días",start,end,allDay=true)
        val data=CalendarExport.write(event,zone,created)

        assertTrue(data.toString(Charsets.UTF_8).contains("DTEND;VALUE=DATE:20261201"))
        val parsed=CalendarFiles.parse(data,zone).events.single()
        assertTrue(parsed.allDay)
        assertEquals(start,parsed.start)
        assertEquals(end,parsed.end)
    }
}
