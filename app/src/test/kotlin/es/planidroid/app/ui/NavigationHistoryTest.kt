package es.planidroid.app.ui
import org.junit.Assert.*
import org.junit.Test
class NavigationHistoryTest{
    @Test fun backReturnsToActualEntry(){
        val fromHome=pushDestination(listOf("HOME"),"INVENTORY")
        assertEquals(listOf("HOME"),popDestination(fromHome))
        val fromSpaces=pushDestination(listOf("HOME","SPACES"),"INVENTORY")
        assertEquals(listOf("HOME","SPACES"),popDestination(fromSpaces))
    }
    @Test fun repeatedDestinationDoesNotDuplicate(){
        assertEquals(listOf("HOME","SHOPPING"),pushDestination(listOf("HOME","SHOPPING"),"SHOPPING"))
        assertEquals(listOf("HOME"),popDestination(listOf("HOME")))
    }
    @Test fun reenteringAParentDiscardsTheAbandonedFlow(){
        val withDetail=listOf("HOME","TASKS","CAPTURE")
        val tasks=pushDestination(withDetail,"TASKS")
        assertEquals(listOf("HOME","TASKS"),tasks)
        assertEquals(listOf("HOME"),popDestination(tasks))
    }

    @Test fun dockSwitchNeverStoresAnotherTabsFlow(){
        val calendar=dockDestination("HOME","CALENDAR")
        assertEquals(listOf("HOME","CALENDAR"),calendar)
        assertEquals(listOf("HOME"),popDestination(calendar))
        assertEquals(listOf("HOME"),dockDestination("HOME","HOME"))
    }

}
