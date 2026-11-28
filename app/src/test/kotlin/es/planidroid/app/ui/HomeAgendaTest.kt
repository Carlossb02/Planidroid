package es.planidroid.app.ui

import es.planidroid.app.domain.Session
import es.planidroid.app.domain.Task
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class HomeAgendaTest {
    private val today=LocalDate.of(2026,11,28)
    private val now=today.atTime(12,0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val hour=3_600_000L

    @Test fun aPlannedTaskKeepsOnlyItsNextSessionWithItsDeadline(){
        val task=Task(title="Informe",due=today.plusDays(2).toString())
        val past=Session(taskId=task.id,start=now-3*hour,end=now-2*hour,done=true)
        val first=Session(taskId=task.id,start=now+hour,end=now+2*hour)
        val later=Session(taskId=task.id,start=now+3*hour,end=now+4*hour)
        val agenda=homeAgenda(listOf(task),listOf(later,past,first),now,today)

        assertEquals(first,agenda.upcoming.single().entry)
        assertEquals(today.plusDays(2),agenda.upcoming.single().deadline)
        assertTrue(agenda.recent.isEmpty())
    }

    @Test fun deadlineOutlivesAnOldSessionWhileSeparateEventsStayVisible(){
        val task=Task(title="Informe",due=today.toString())
        val past=Session(taskId=task.id,start=now-3*hour,end=now-2*hour)
        val eventTask=Task(title="Consulta",due=today.toString())
        val eventA=Session(taskId=eventTask.id,start=now+hour,end=now+2*hour,calendarTitle="Consulta")
        val eventB=Session(taskId=eventTask.id,start=now+4*hour,end=now+5*hour,calendarTitle="Seguimiento")
        val agenda=homeAgenda(listOf(task,eventTask),listOf(past,eventA,eventB),now,today)

        assertEquals(listOf(eventA,eventB),agenda.upcoming.mapNotNull{it.entry})
        assertEquals(task,agenda.upcoming.single{it.entry==null}.task)
        assertTrue(agenda.recent.isEmpty())
    }
    @Test fun temporarilyMissingTaskDoesNotDuplicateItsLinkedSessions(){
        val earlier=Session(taskId="restoring",start=now+hour,end=now+2*hour)
        val later=Session(taskId="restoring",start=now+3*hour,end=now+4*hour)
        val old=Session(taskId="restoring",start=now-2*hour,end=now-hour)
        val agenda=homeAgenda(emptyList(),listOf(later,old,earlier),now,today)
        assertEquals(earlier,agenda.upcoming.single().entry)
        assertTrue(agenda.recent.isEmpty())
    }

}
