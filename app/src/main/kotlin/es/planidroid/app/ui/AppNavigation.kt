package es.planidroid.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal enum class DockPage(val label:String,val icon:ImageVector){
    HOME("Inicio",Icons.Outlined.Home),
    CALENDAR("Calendario",Icons.Outlined.CalendarMonth),
    TASKS("Tareas",Icons.Outlined.Checklist)
}

internal data class DockNavigation(val selected:DockPage,val open:(DockPage)->Unit)
internal val LocalDockNavigation=compositionLocalOf<DockNavigation?>{null}

@Composable internal fun AppBackButton(back:()->Unit,enabled:Boolean=true){
    FilledTonalIconButton(onClick=back,enabled=enabled,shape=RoundedCornerShape(15.dp)){
        Icon(Icons.AutoMirrored.Filled.ArrowBack,"Volver",Modifier.size(22.dp))
    }
}

@Composable internal fun AppHeader(title:String,back:(()->Unit)?=null,trailing:@Composable ()->Unit={}){
    Row(Modifier.fillMaxWidth().padding(horizontal=ScreenGutter,vertical=4.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
        if(back!=null)AppBackButton(back)
        Text(title,Modifier.weight(1f),maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.titleLarge)
        trailing()
    }
}

@Composable internal fun AppDock(navigation:DockNavigation,enabled:Boolean=true){
    Box(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=5.dp),contentAlignment=Alignment.Center){
        Surface(Modifier.widthIn(max=440.dp).fillMaxWidth(),shape=RoundedCornerShape(24.dp),
            color=MaterialTheme.colorScheme.surfaceContainerHigh,shadowElevation=3.dp,
            border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant)){
            Row(Modifier.fillMaxWidth().selectableGroup().padding(4.dp),horizontalArrangement=Arrangement.spacedBy(2.dp),
                verticalAlignment=Alignment.CenterVertically){
                DockPage.entries.forEach{page->
                    val selected=page==navigation.selected
                    val shape=RoundedCornerShape(19.dp)
                    Surface(Modifier.weight(1f).clip(shape).selectable(selected,enabled=enabled,role=Role.Tab,
                        onClick={navigation.open(page)}),shape=shape,
                        color=if(selected)MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor=if(selected)MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant){
                        Column(Modifier.heightIn(min=52.dp).padding(horizontal=3.dp,vertical=5.dp),
                            horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(2.dp,Alignment.CenterVertically)){
                            Icon(page.icon,null,Modifier.size(20.dp))
                            Text(page.label,style=MaterialTheme.typography.labelMedium,textAlign=TextAlign.Center,
                                fontWeight=if(selected)FontWeight.SemiBold else FontWeight.Normal)
                        }
                    }
                }
            }
        }
    }
}
