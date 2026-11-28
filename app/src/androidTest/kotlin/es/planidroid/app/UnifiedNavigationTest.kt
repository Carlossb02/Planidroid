package es.planidroid.app

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.espresso.Espresso.pressBack
import androidx.test.platform.app.InstrumentationRegistry
import es.planidroid.app.domain.*
import es.planidroid.app.ui.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class UnifiedNavigationTest {
    @get:Rule val compose=createComposeRule()

    @Test fun bothBackControlsUnwindSearchFurnitureAndHouseInOrder(){
        val app=InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
        val model=PlanidroidModel(app)
        val house=Home(name="Casa de prueba")
        val furniture=Furniture(name="Nevera de la cocina",type=FurnitureType.FRIDGE,homeId=house.id)
        compose.setContent{
            PlanidroidTheme("Claro",false){
                val sections=remember{SectionNavigation()}
                BackHandler(sections.canGoBack){sections.goBack()}
                CompositionLocalProvider(LocalSectionNavigation provides sections){
                    Column{
                        AppHeader(sections.title?:"Hogar",if(sections.canGoBack)({sections.goBack()})else null)
                        Box(Modifier.weight(1f)){HomesScreen("local",listOf(house),listOf(furniture),emptyList(),model)}
                    }
                }
            }
        }
        compose.onNodeWithText(house.name).performClick()
        compose.onNodeWithText(furniture.name).performScrollTo().performClick()
        compose.onNodeWithContentDescription("Volver").assertIsDisplayed()
        compose.onNodeWithContentDescription("Opciones del mueble").performScrollTo().performClick()
        compose.onNodeWithText("Buscar contenido").performClick()
        compose.onNodeWithText("Buscar productos").assertExists()
        compose.onNodeWithContentDescription("Volver").performClick()
        compose.onNodeWithText("Buscar productos").assertDoesNotExist()
        compose.onNodeWithText(furniture.name).assertIsDisplayed()
        pressBack()
        compose.onNodeWithText(house.name).assertIsDisplayed()
        compose.onNodeWithText("Muebles").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Volver").performClick()
        compose.onNodeWithText("Casas").assertIsDisplayed()
        compose.onNodeWithContentDescription("Volver").assertDoesNotExist()
    }

    @Test fun dockKeepsTheSameDestinationsInAFullScreenEditor(){
        var selected=DockPage.HOME
        compose.setContent{
            PlanidroidTheme("Claro",false){
                var open by remember{mutableStateOf(false)}
                val dock=DockNavigation(DockPage.HOME){selected=it}
                CompositionLocalProvider(LocalDockNavigation provides dock){
                    Column{
                        Button(onClick={open=true}){Text("Abrir editor")}
                        AppDock(dock)
                    }
                    if(open)ScreenDialog({open=false}){
                        Column(Modifier.fillMaxSize().screenInsets()){AppHeader("Editar",{open=false})}
                    }
                }
            }
        }
        compose.onNodeWithText("Abrir editor").performClick()
        val editor=hasAnyAncestor(isDialog())
        listOf("Inicio","Calendario","Tareas").forEach{title->
            compose.onNode(hasText(title) and editor).assertIsDisplayed().assertHasClickAction()
        }
        compose.onNodeWithText("Espacios").assertDoesNotExist()
        compose.onNodeWithText("Añadir").assertDoesNotExist()
        compose.onNode(hasText("Calendario") and editor).performClick()
        compose.runOnIdle{assertEquals(DockPage.CALENDAR,selected)}
        compose.onNodeWithText("Editar",substring=false).assertDoesNotExist()
    }

    @Test fun gridMovesAndResizesTheCompartmentWithoutCoveringItsNeighbour(){
        val shelf=Zone("Balda móvil",x=0,y=0,w=2,h=1)
        val fixed=Zone("Estante fijo",x=1,y=1,w=1,h=1)
        val furniture=Furniture(name="Despensa",type=FurnitureType.PANTRY,zones=listOf(shelf,fixed))
        var updated:Furniture?=null
        compose.setContent{
            PlanidroidTheme("Claro",false){
                CompositionLocalProvider(LocalDockNavigation provides DockNavigation(DockPage.HOME){}){
                    LayoutEditor(furniture,emptyList(),{}){change,done->updated=change.furniture(furniture);done(null)}
                }
            }
        }
        compose.onNodeWithContentDescription("Editar "+shelf.name).performScrollTo().performClick()
        compose.onNodeWithContentDescription("Fila 2, columna 2, ocupada por Estante fijo")
            .performScrollTo().assertIsNotEnabled()
        compose.onNodeWithContentDescription("Fila 3, columna 2").performScrollTo().performClick()
        compose.onNodeWithText("Cambiar tamaño").performScrollTo().performClick()
        val corner=compose.onNodeWithContentDescription("Fila 4, columna 4")
        corner.performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithText("Tamaño: 3 × 2 celdas").assertExists()
        compose.onNodeWithText("Aplicar",substring=false).performScrollTo().performClick()
        compose.onNodeWithText("Guardar distribución").performScrollTo().performClick()
        compose.runOnIdle{
            assertEquals(listOf(shelf.copy(x=1,y=2,w=3,h=2),fixed),updated?.zones)
        }
    }
}
