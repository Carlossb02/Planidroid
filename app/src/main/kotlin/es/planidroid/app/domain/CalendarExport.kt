package es.planidroid.app.domain

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

internal object CalendarExport {
    private val utc=DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss'Z'",Locale.ROOT).withZone(ZoneOffset.UTC)
    private val date=DateTimeFormatter.BASIC_ISO_DATE

    fun write(event:CalendarDraft,zone:ZoneId=ZoneId.systemDefault(),created:Instant=Instant.now()):ByteArray{
        require(event.title.isNotBlank()&&event.end>event.start)
        val start=Instant.ofEpochMilli(event.start)
        val end=Instant.ofEpochMilli(event.end)
        val uid=UUID.nameUUIDFromBytes(("planidroid:"+event.sourceId).toByteArray(Charsets.UTF_8))
        val lines=buildList {
            addAll(listOf("BEGIN:VCALENDAR","VERSION:2.0","PRODID:-//Planidroid//Calendario//ES",
                "BEGIN:VEVENT","UID:$uid@planidroid","DTSTAMP:"+utc.format(created)))
            if(event.allDay){
                add("DTSTART;VALUE=DATE:"+date.format(start.atZone(zone).toLocalDate()))
                add("DTEND;VALUE=DATE:"+date.format(end.atZone(zone).toLocalDate()))
            }else{
                add("DTSTART:"+utc.format(start))
                add("DTEND:"+utc.format(end))
            }
            add("SUMMARY:"+escaped(event.title))
            if(event.location.isNotBlank())add("LOCATION:"+escaped(event.location))
            if(event.notes.isNotBlank())add("DESCRIPTION:"+escaped(event.notes))
            add(if(event.blocksTime)"TRANSP:OPAQUE" else "TRANSP:TRANSPARENT")
            addAll(listOf("END:VEVENT","END:VCALENDAR"))
        }
        return lines.joinToString(separator="\r\n",postfix="\r\n",transform=::fold).toByteArray(Charsets.UTF_8)
    }

    private fun escaped(text:String)=text.replace("\\","\\\\").replace("\r\n","\n").replace('\r','\n')
        .replace("\n","\\n").replace(",","\\,").replace(";","\\;")
        .filter{!it.isISOControl()||it=='\t'}

    private fun fold(line:String)=buildString{
        var offset=0
        var bytes=0
        while(offset<line.length){
            val point=line.codePointAt(offset)
            val size=when{point<=0x7F->1;point<=0x7FF->2;point<=0xFFFF->3;else->4}
            if(bytes+size>75){append("\r\n ");bytes=1}
            appendCodePoint(point)
            bytes+=size
            offset+=Character.charCount(point)
        }
    }
}
