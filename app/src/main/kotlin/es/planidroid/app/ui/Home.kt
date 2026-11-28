package es.planidroid.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import es.planidroid.app.domain.*
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

private val spanish=Locale.forLanguageTag("es-ES")
private fun dayLabel(day:LocalDate,pattern:String="EEEE d 'de' MMMM")=
    day.format(DateTimeFormatter.ofPattern(pattern,spanish)).replaceFirstChar{it.uppercase(spanish)}

@Composable internal fun Home(
    tasks:List<Task>,sessions:List<Session>,openEntry:(Session)->Unit,openTask:(Task)->Unit,
    inventory:()->Unit,shopping:()->Unit,calendar:()->Unit,buyCount:Int,
    focus:()->Unit,recipes:()->Unit,assistant:()->Unit={}
){
    val now by produceState(System.currentTimeMillis()){
        while(true){
            value=System.currentTimeMillis()
            delay(30_000)
        }
    }
    val today=sessionDate(now)
    var more by rememberSaveable{mutableStateOf(false)}
    val taskMap=tasks.associateBy{it.id}
    val agenda=homeAgenda(tasks,sessions,now,today)
    val recent=agenda.recent.take(4)
    val upcoming=agenda.upcoming
    val todayEntries=sessions.filter{!it.isBreak&&sessionDate(it.start)<=today&&sessionDate(it.end-1)>=today}
    val events=todayEntries.count{it.calendarTitle.isNotBlank()}
    val sessionsToday=todayEntries.size-events


    BoxWithConstraints(Modifier.fillMaxSize()){
        val wide=maxWidth>=740.dp
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal=if(wide)28.dp else ScreenGutter,vertical=16.dp),
            verticalArrangement=Arrangement.spacedBy(22.dp)){
            Surface(onClick=calendar,shape=RoundedCornerShape(24.dp),modifier=Modifier.fillMaxWidth(),
                color=MaterialTheme.colorScheme.primaryContainer,contentColor=MaterialTheme.colorScheme.onPrimaryContainer){
                Row(Modifier.padding(20.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
                        Text(dayLabel(today),style=MaterialTheme.typography.headlineSmall)
                        val summary=listOfNotNull(
                            if(events>0)if(events==1)"1 evento" else "$events eventos" else null,
                            if(sessionsToday>0)if(sessionsToday==1)"1 sesión" else "$sessionsToday sesiones" else null)
                        Text(summary.joinToString(" · ").ifBlank{"Agenda despejada"},style=MaterialTheme.typography.bodyMedium)
                    }
                    Icon(Icons.Default.CalendarMonth,"Abrir calendario",Modifier.size(28.dp))
                }
            }
            val timeline:@Composable ()->Unit={
                Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
                    Text("A continuación",style=MaterialTheme.typography.titleLarge)
                    if(upcoming.isEmpty())Text("No tienes nada programado.",color=MaterialTheme.colorScheme.onSurfaceVariant)
                    (if(more)upcoming else upcoming.take(6)).groupBy{it.day}.forEach{(day,entries)->
                        AgendaDayHeading(day,today)
                        entries.forEach{item->
                            val entry=item.entry
                            if(entry!=null)AgendaEntryCard(entry,item.task,today,ongoing=entry.start<=now,
                                deadline=item.deadline,showDay=false){openEntry(entry)}
                            else item.task?.let{task->
                                HomeAgendaCard(task.title,if(day<today)"Vencida · sin planificar" else "Vencimiento · sin planificar",
                                    null,Icons.Default.Flag,if(day<today)MaterialTheme.colorScheme.error else Peach){openTask(task)}
                            }
                        }
                    }
                    if(upcoming.size>6)TextButton(onClick={more=!more}){Text(if(more)"Ver menos" else "Ver más")}
                    if(recent.isNotEmpty()){
                        Spacer(Modifier.height(6.dp))
                        Text("Recientes",style=MaterialTheme.typography.titleLarge)
                        recent.forEach{entry->AgendaEntryCard(entry,taskMap[entry.taskId],today){openEntry(entry)}}
                    }
                }
            }
            val extras:@Composable ()->Unit={
                Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
                    Text("Accesos rápidos",style=MaterialTheme.typography.titleLarge)
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        HomeShortcut("Compra",if(buyCount==0)"Al día" else "$buyCount pendientes",Icons.Default.ShoppingCart,Peach,Modifier.weight(1f),shopping)
                        HomeShortcut("Hogar","Inventario",Icons.Default.Home,Mint,Modifier.weight(1f),inventory)
                    }
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        HomeShortcut("Recetario","Mis recetas",Icons.Default.MenuBook,Lilac,Modifier.weight(1f),recipes)
                        HomeShortcut("Concentración","Temporizador",Icons.Default.Timer,Blue,Modifier.weight(1f),focus)
                    }
                    HomeShortcut("Gemini","Asistente",Icons.Default.AutoAwesome,Lilac,Modifier.fillMaxWidth(),assistant)
                }
            }
            if(wide)Row(horizontalArrangement=Arrangement.spacedBy(22.dp)){
                Box(Modifier.weight(3f)){timeline()}
                Box(Modifier.weight(2f)){extras()}
            } else {
                timeline()
                extras()
            }
        }
    }
}

private fun entryTitle(entry:Session,task:Task?)=entry.calendarTitle.ifBlank{
    if(entry.isBreak)"Descanso" else task?.title?:"Sesión"
}

private fun entryTime(entry:Session,today:LocalDate?=null):String{
    val start=sessionDate(entry.start)
    val allDay=isAllDayEvent(entry)
    val end=sessionDate(entry.end-if(allDay)1 else 0)
    val date=when(start){
        today->"Hoy"
        today?.minusDays(1)->"Ayer"
        else->dayLabel(start,if(today!=null)"EEE d MMM" else "EEEE d 'de' MMMM")
    }
    val startTime=time(entry.start)
    val endTime=time(entry.end)
    val endDate=dayLabel(end)
    return when{
        allDay&&start==end->"$date · Todo el día"
        allDay->"$date – $endDate · Todo el día"
        start==end->"$date · $startTime–$endTime"
        else->"$date, $startTime – $endDate, $endTime"
    }
}

internal data class HomeAgendaItem(val day:LocalDate,val task:Task?,val entry:Session?=null,val deadline:LocalDate?=null)
internal data class HomeAgenda(val upcoming:List<HomeAgendaItem>,val recent:List<Session>)

internal fun homeAgenda(tasks:List<Task>,sessions:List<Session>,now:Long,today:LocalDate=sessionDate(now)):HomeAgenda{
    val taskMap=tasks.associateBy{it.id}
    val entries=sessions.filter{!it.isBreak}
    val calendarAnchors=entries.filter{it.calendarTitle.isNotBlank()}.mapTo(mutableSetOf()){it.taskId}
    val active=taskMap.values.filter{it.id !in calendarAnchors&&it.status !in listOf(Status.DONE,Status.ARCHIVED)}
    val deadlines=active.mapNotNull{task->
        runCatching{LocalDate.parse(task.due)}.getOrNull()?.let{date->task.id to date}
    }.toMap()
    val scheduledTasks=mutableSetOf<String>()
    val planned=entries.filter{!it.done&&it.end>now}.sortedBy{it.start}.mapNotNull{entry->
        val task=taskMap[entry.taskId]
        val isEvent=entry.calendarTitle.isNotBlank()
        if(!isEvent&&(entry.taskId in calendarAnchors||task?.status in listOf(Status.DONE,Status.ARCHIVED)||
            !scheduledTasks.add(entry.taskId.ifBlank{entry.id})))null
        else HomeAgendaItem(maxOf(today,sessionDate(entry.start)),task,entry,
            if(isEvent)null else deadlines[entry.taskId])
    }
    val unplanned=active.filter{it.id !in scheduledTasks}.mapNotNull{task->
        deadlines[task.id]?.let{HomeAgendaItem(it,task)}
    }
    val upcoming=(unplanned+planned).sortedWith(compareBy({it.day},{it.entry?.start?:Long.MAX_VALUE}))
    val alreadyShown=scheduledTasks+unplanned.mapNotNull{it.task?.id}
    val recentTasks=alreadyShown.toMutableSet()
    val recent=entries.filter{it.start<=now&&(it.done||it.end<=now)&&sessionDate(it.end-1)>=today.minusDays(7)}
        .sortedByDescending{it.end}.filter{entry->
            entry.calendarTitle.isNotBlank()||(entry.taskId !in calendarAnchors&&recentTasks.add(entry.taskId.ifBlank{entry.id}))
        }
    return HomeAgenda(upcoming,recent)
}

internal fun agendaDistance(day:LocalDate,today:LocalDate):String{
    val days=ChronoUnit.DAYS.between(today,day)
    return when {
        days==0L->"Hoy"
        days==1L->"Mañana"
        days== -1L->"Ayer"
        days>1L->"En "+days+" días"
        else->"Hace "+(-days)+" días"
    }
}

@Composable private fun AgendaDayHeading(day:LocalDate,today:LocalDate){
    val colors=MaterialTheme.colorScheme
    val label=agendaDistance(day,today)
    val date=dayLabel(day,"EEE d MMM")
    Surface(Modifier.padding(top=4.dp),shape=RoundedCornerShape(10.dp),
        color=if(day==today)colors.primaryContainer else colors.surfaceVariant,
        contentColor=if(day==today)colors.onPrimaryContainer else colors.onSurfaceVariant){
        Text(if(day==today||day==today.plusDays(1))label else label+" · "+date,
            Modifier.padding(horizontal=10.dp,vertical=5.dp),style=MaterialTheme.typography.labelLarge)
    }
}

@Composable internal fun AgendaEntryCard(entry:Session,task:Task?,today:LocalDate,ongoing:Boolean=false,
    deadline:LocalDate?=null,showDay:Boolean=true,open:()->Unit){
    val fixed=entry.calendarTitle.isNotBlank()
    val tint=if(fixed)MaterialTheme.colorScheme.tertiary else taskColor(task)
    val kind=if(fixed)"Evento" else if(entry.done)"Sesión completada" else if(showDay)"Sesión" else "En calendario"
    val timing=if(isAllDayEvent(entry))"Todo el día" else time(entry.start)+"–"+time(entry.end)
    val deadlineText=deadline?.let{date->
        when{
            date<today->"Vencida"
            date==today->"Vence hoy"
            else->"Vence "+agendaDistance(date,today).lowercase(spanish)
        }
    }
    HomeAgendaCard(entryTitle(entry,task),listOfNotNull(kind,timing,deadlineText).joinToString(" · "),
        if(ongoing)"En curso" else if(showDay)agendaDistance(sessionDate(entry.start),today) else null,
        if(fixed)Icons.Default.Event else if(entry.done)Icons.Default.CheckCircle else Icons.Default.Schedule,tint,open)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun HomeAgendaCard(title:String,detail:String,relative:String?,icon:ImageVector,tint:Color,open:()->Unit){
    Surface(onClick=open,shape=RoundedCornerShape(18.dp),modifier=Modifier.fillMaxWidth(),
        color=soft(tint,.10f),border=androidx.compose.foundation.BorderStroke(1.dp,soft(tint,.28f))){
        Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
            Surface(shape=RoundedCornerShape(12.dp),color=soft(tint,.24f)){
                Icon(icon,null,Modifier.padding(9.dp).size(23.dp),tint=MaterialTheme.colorScheme.onSurface)
            }
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)){
                Text(title,style=MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                    if(relative!=null)Surface(shape=RoundedCornerShape(8.dp),color=soft(tint,.22f)){
                        Text(relative,Modifier.padding(horizontal=7.dp,vertical=3.dp),style=MaterialTheme.typography.labelMedium)
                    }
                    Text(detail,Modifier.padding(vertical=3.dp),style=MaterialTheme.typography.bodySmall,
                        color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Icon(Icons.Default.ChevronRight,null,tint=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable internal fun AgendaEntryDetails(entry:Session,task:Task?,close:()->Unit,onEdit:()->Unit,onDone:(Boolean)->Unit,onShare:(()->Unit)?=null){
    val fixed=entry.calendarTitle.isNotBlank()
    Dialog(onDismissRequest=close){
        Surface(shape=RoundedCornerShape(24.dp),modifier=Modifier.fillMaxWidth()){
            Column(Modifier.padding(16.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    AppBackButton(close)
                    Text(if(fixed)"Evento" else if(entry.isBreak)"Descanso" else "Sesión",
                        modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                    if(onShare!=null)IconButton(onClick=onShare){Icon(Icons.Default.Share,"Compartir evento")}
                    if(!fixed||task!=null)IconButton(onClick=onEdit){
                        Icon(Icons.Default.Edit,if(fixed)"Editar evento" else "Editar sesión")
                    }
                }
                Column(Modifier.weight(1f,fill=false).verticalScroll(rememberScrollState()).padding(8.dp),
                    verticalArrangement=Arrangement.spacedBy(14.dp)){
                    Text(entryTitle(entry,task),style=MaterialTheme.typography.headlineSmall)
                    DetailLine(Icons.Default.Schedule,entryTime(entry))
                    if(fixed&&task!=null){
                        if(task.goal.isNotBlank())DetailLine(Icons.Default.LocationOn,task.goal)
                        if(task.reminder)DetailLine(Icons.Default.Notifications,"Recordatorio activado")
                        DetailLine(Icons.Default.EventAvailable,
                            if(OverlapPolicy.calendarFree(entry,task))"Disponible durante este evento" else "Tiempo reservado")
                    }
                    task?.description?.takeIf{it.isNotBlank()}?.let{description->
                        Text("Notas",style=MaterialTheme.typography.titleMedium)
                        Text(description)
                    }
                    if(!fixed&&!entry.isBreak)FilledTonalButton(onClick={onDone(!entry.done)}){
                        Text(if(entry.done)"Marcar como pendiente" else "Marcar como hecha")
                    }
                }
            }
        }
    }
}

@Composable private fun DetailLine(icon:ImageVector,text:String){
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
        Icon(icon,null,tint=MaterialTheme.colorScheme.primary)
        Text(text,style=MaterialTheme.typography.bodyMedium)
    }
}

@Composable private fun HomeShortcut(title:String,detail:String,icon:ImageVector,tint:Color,modifier:Modifier,onClick:()->Unit){
    Surface(onClick=onClick,modifier=modifier,shape=RoundedCornerShape(14.dp)){
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
            Icon(icon,null,tint=tint)
            Text(title,style=MaterialTheme.typography.titleSmall)
            Text(detail,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
