package es.planidroid.app

import android.app.Application
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import es.planidroid.app.domain.*
import es.planidroid.app.ui.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class ExperienceTest {
    @get:Rule val compose=createComposeRule()

    @Test fun tasksCanBeFilteredByTodayAndPlannedFromTheirOwnList(){
        val today=LocalDate.now()
        val target=Task(title="Revisar informe",due=today.toString())
        val tomorrow=Task(title="Llamar al taller",due=today.plusDays(1).toString())
        var planned:Task?=null
        compose.setContent{
            PlanidroidTheme("Claro",false){
                TaskList(listOf(target,tomorrow),{},{},{},{_,_->},openPlan={planned=it})
            }
        }
        compose.onNodeWithContentDescription("Filtrar tareas").performClick()
        compose.onNode(hasText("Hoy",substring=false) and hasAnyAncestor(isPopup())).performClick()
        compose.onNodeWithText(tomorrow.title).assertDoesNotExist()
        compose.onNodeWithContentDescription("Opciones de "+target.title).performClick()
        compose.onNodeWithText("Planificar",substring=false).performClick()
        compose.runOnIdle{assertEquals(target,planned)}
    }

    @Test fun assistantKeepsTheDraftWhenReturningAndLetsYouRemoveTheFoodContext(){
        val app=InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
        val model=PlanidroidModel(app)
        val session=AssistantConversation()
        compose.setContent{
            PlanidroidTheme("Claro",false){
                var active by remember{mutableStateOf(true)}
                if(active)AssistantScreen("local",emptyList(),emptyList(),model,{},"",
                    listOf(Item(name="Arroz",furnitureId="pantry",amount=2.0)),session)
                else Button(onClick={active=true}){Text("Volver al chat")}
                LaunchedEffect(session.turns.size){if(session.turns.isNotEmpty())active=false}
            }
        }
        compose.onNodeWithText("Ideas para cocinar").performClick()
        compose.onNodeWithText("Alimentos",substring=false).assertIsDisplayed()
        compose.onNodeWithContentDescription("Contexto de la consulta").performClick()
        compose.onNodeWithText("Quitar alimentos").performClick()
        compose.onNodeWithText("Alimentos",substring=false).assertDoesNotExist()
        val draft="Propón una receta sencilla con lo que tengo."
        compose.runOnIdle{
            assertEquals(draft,session.input)
            session.turns=listOf(GeminiTurn("test","Pregunta anterior","Respuesta",null))
        }
        compose.onNodeWithText("Volver al chat").performClick()
        compose.onNodeWithText(draft).assertIsDisplayed()
    }
    @Test fun calendarKeepsTheSelectedDateWhenOpeningAndConfirmingThePicker(){
        val selected=LocalDate.now().minusMonths(2).withDayOfMonth(15)
        var added:LocalDate?=null
        compose.setContent{
            PlanidroidTheme("Claro",false){
                CalendarScreen(emptyList(),emptyList(),{}, {},addEvent={added=it},focusDay=selected.toString())
            }
        }
        compose.onNodeWithContentDescription("Ir a fecha").performClick()
        compose.onNodeWithText("Ir a una fecha").assertIsDisplayed()
        compose.onNodeWithText("Ir",substring=false).performClick()
        val actions=compose.onAllNodesWithContentDescription("Opciones del calendario")
        if(actions.fetchSemanticsNodes().isNotEmpty())actions[0].performClick()
        compose.onNodeWithText("Nuevo evento").performClick()
        compose.runOnIdle{assertEquals(selected,added)}
    }
}
