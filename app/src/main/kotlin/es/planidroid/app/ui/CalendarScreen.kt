package es.planidroid.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import es.planidroid.app.domain.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

private data class AgendaEvent(val id:String,val start:Long,val end:Long,val title:String,val session:Session,val task:Task?)
private val spanish=Locale("es","ES")
private fun dayLabel(day:LocalDate)=day.format(DateTimeFormatter.ofPattern("EEE d MMM",spanish)).replaceFirstChar{it.uppercase()}
private fun monthLabel(day:LocalDate)=day.format(DateTimeFormatter.ofPattern("MMMM yyyy",spanish)).replaceFirstChar{it.uppercase()}

internal fun isAllDayEvent(session:Session,zone:ZoneId=ZoneId.systemDefault()):Boolean =
    session.calendarTitle.isNotBlank() && session.end>session.start &&
        listOf(session.start,session.end).all{Instant.ofEpochMilli(it).atZone(zone).toLocalTime()==LocalTime.MIDNIGHT}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun CalendarScreen(tasks:List<Task>,sessions:List<Session>,edit:(Task)->Unit,plan:()->Unit,addEvent:(LocalDate)->Unit={},importFile:()->Unit={},openEvent:(Session)->Unit={},focusDay:String?=null,consumeFocus:()->Unit={}){
    var dateText by rememberSaveable{mutableStateOf(LocalDate.now().toString())}
    val date=LocalDate.parse(dateText)
    val initialView=LocalViewPreferences.current.calendar
    var mode by rememberSaveable(initialView){mutableStateOf(initialView)}
    LaunchedEffect(focusDay){if(focusDay!=null){dateText=focusDay;mode="Día";consumeFocus()}}
    val taskMap=remember(tasks){tasks.associateBy{it.id}}
    val events=remember(sessions,tasks){
        sessions.filter{it.end>it.start&&taskMap.containsKey(it.taskId)}.map{s->val t=taskMap[s.taskId];AgendaEvent("s:"+s.id,s.start,s.end,if(s.isBreak)"Descanso" else s.calendarTitle.ifBlank{t?.title.orEmpty()},s,t)}
    }
    val week=date.minusDays((date.dayOfWeek.value-1).toLong())
    val zone=ZoneId.systemDefault()
    val days=if(mode=="Semana")(0L..6L).map{week.plusDays(it)}else listOf(date)
    fun choose(d:LocalDate){dateText=d.toString();mode="Día"}
    fun navigate(delta:Long){dateText=when(mode){"Semana"->date.plusWeeks(delta);"Mes"->date.plusMonths(delta);else->date.plusDays(delta)}.toString()}
    fun open(event:AgendaEvent){openEvent(event.session)}
    val eventAnchors=sessions.filter{it.calendarTitle.isNotBlank()}.map{it.taskId}.toSet()
    val due=tasks.filter{it.id !in eventAnchors&&it.due==date.toString()&&it.status !in listOf(Status.DONE,Status.ARCHIVED)}
    var openDue by remember(date){mutableStateOf(false)}
    var actions by remember{mutableStateOf(false)}
    var datePicker by remember{mutableStateOf(false)}
    val today=LocalDate.now()
    val modes=listOf("Día","Semana","Mes","Agenda")
    BoxWithConstraints(Modifier.fillMaxSize()){
    val compactHeight=maxHeight<340.dp
    Column(Modifier.fillMaxSize().padding(horizontal=12.dp)){
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            TextButton(onClick={datePicker=true},modifier=Modifier.weight(1f).semantics{contentDescription="Ir a fecha"},
                contentPadding=PaddingValues(horizontal=4.dp)){
                Icon(Icons.Default.DateRange,null,Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text(if(mode=="Mes"||mode=="Semana")monthLabel(date) else dayLabel(date),
                    Modifier.weight(1f),style=MaterialTheme.typography.titleMedium,maxLines=1,overflow=TextOverflow.Ellipsis)
            }
            IconButton(onClick={navigate(-1)}){Icon(Icons.Default.ChevronLeft,"Anterior")}
            IconButton(onClick={navigate(1)}){Icon(Icons.Default.ChevronRight,"Siguiente")}
            if(compactHeight){
                Box{
                    IconButton(onClick={actions=true}){Icon(Icons.Default.MoreVert,"Opciones del calendario")}
                    DropdownMenu(actions,{actions=false}){
                        DropdownMenuItem(text={Text("Hoy")},onClick={actions=false;dateText=today.toString()})
                        modes.forEach{view->
                            DropdownMenuItem(text={Text(view)},onClick={actions=false;mode=view},
                                leadingIcon=if(mode==view)({Icon(Icons.Default.Check,null)})else null)
                        }
                        HorizontalDivider()
                        DropdownMenuItem(text={Text("Nuevo evento")},onClick={actions=false;addEvent(date)})
                        DropdownMenuItem(text={Text("Planificar")},onClick={actions=false;plan()})
                        DropdownMenuItem(text={Text("Importar archivo de calendario")},onClick={actions=false;importFile()})
                        if(due.isNotEmpty())DropdownMenuItem(text={Text("Vencimientos")},onClick={actions=false;openDue=true})
                    }
                }
            }else TextButton(onClick={dateText=today.toString()}){Text("Hoy")}
        }
        if(!compactHeight){
            ActionFlow{modes.forEach{view->FilterChip(selected=mode==view,onClick={mode=view},label={Text(view)})}}
            ActionFlow{
                OutlinedButton(onClick={addEvent(date)}){Text("Nuevo evento")}
                FilledTonalButton(onClick=plan){Text("Planificar")}
                IconButton(onClick=importFile){Icon(Icons.Default.FileOpen,"Importar archivo de calendario")}
            }
            if(due.isNotEmpty())TextButton(onClick={openDue=true}){
                Text(due.size.toString()+" vencimientos · "+dayLabel(date))
            }
        }
        when(mode){
            "Mes"->Column(Modifier.weight(1f).verticalScroll(rememberScrollState())){
                val first=date.withDayOfMonth(1);val offset=first.dayOfWeek.value-1
                Row{listOf("L","M","X","J","V","S","D").forEach{Text(it,Modifier.weight(1f),textAlign=androidx.compose.ui.text.style.TextAlign.Center,style=MaterialTheme.typography.labelMedium)}}
                repeat((offset+date.lengthOfMonth()+6)/7){w->
                    Row(horizontalArrangement=Arrangement.spacedBy(3.dp)){repeat(7){c->
                        val n=w*7+c-offset+1
                        if(n !in 1..date.lengthOfMonth())Spacer(Modifier.weight(1f).height(50.dp))
                        else{
                            val d=first.withDayOfMonth(n)
                            val bounds=TimelineLayout.bounds(d,zone)
                            val visible=events.filter{it.start<bounds.end&&it.end>bounds.start}
                            val deadline=tasks.any{it.id !in eventAnchors&&it.due==d.toString()&&it.status !in listOf(Status.DONE,Status.ARCHIVED)}
                            CalendarDayCell(d,date,today,visible,deadline,Modifier.weight(1f)){choose(d)}
                        }
                    }}
                }
                Spacer(Modifier.height(12.dp));Text("Toca un día para abrir su horario.",style=MaterialTheme.typography.bodySmall)
            }
            "Agenda"->LazyColumn(Modifier.weight(1f).fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp),contentPadding=PaddingValues(bottom=16.dp)){
                val first=TimelineLayout.bounds(date,zone).start
                val visible=events.filter{it.end>first}.sortedBy{it.start}
                if(visible.isEmpty())item{Text("No hay eventos próximos.",modifier=Modifier.padding(16.dp))}
                visible.groupBy{maxOf(date,sessionDate(it.start))}.forEach{(day,group)->
                    item{
                        val heading=if(day==today||day==today.plusDays(1))agendaDistance(day,today)+" · "+dayLabel(day) else dayLabel(day)
                        Text(heading,style=MaterialTheme.typography.titleMedium,modifier=Modifier.padding(top=8.dp))
                    }
                    items(group,key={it.id}){e->
                        AgendaEntryCard(e.session,e.task,today,showDay=false){open(e)}
                    }
                }
            }
            else->{
                val allDay=events.filter{isAllDayEvent(it.session)&&days.any{day->
                    val bounds=TimelineLayout.bounds(day,zone)
                    it.start<bounds.end&&it.end>bounds.start
                }}
                if(allDay.isNotEmpty())Box(Modifier.fillMaxWidth().heightIn(max=if(compactHeight)52.dp else 100.dp).verticalScroll(rememberScrollState())){
                    ActionFlow {
                        allDay.forEach{event->AssistChip(onClick={open(event)},label={Text(event.title,maxLines=1,overflow=TextOverflow.Ellipsis)},
                            leadingIcon={Icon(Icons.Default.Today,null,Modifier.size(16.dp))})}
                    }
                }
                TimeGrid(days,date,events.filterNot{isAllDayEvent(it.session)},Modifier.weight(1f),::choose,::open)
            }
        }
    }
    }
    if(datePicker){
        val configuration=LocalConfiguration.current
        val useTextInput=configuration.screenHeightDp<440||configuration.screenWidthDp<360
        val picker=rememberDatePickerState(
            initialSelectedDateMillis=date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            initialDisplayMode=if(useTextInput)DisplayMode.Input else DisplayMode.Picker)
        DatePickerDialog(onDismissRequest={datePicker=false},confirmButton={
            TextButton(enabled=picker.selectedDateMillis!=null,onClick={
                picker.selectedDateMillis?.let{dateText=Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()}
                datePicker=false
            }){Text("Ir")}
        },dismissButton={TextButton(onClick={datePicker=false}){Text("Cancelar")}}){
            Column(Modifier.verticalScroll(rememberScrollState())){DatePicker(picker,title={Text("Ir a una fecha",Modifier.padding(16.dp))})}
        }
    }
    if(openDue)AlertDialog(onDismissRequest={openDue=false},title={Text("Vencimientos")},
        text={Column(Modifier.heightIn(max=360.dp).verticalScroll(rememberScrollState())){
            due.forEach{task->TextButton(onClick={openDue=false;edit(task)}){Text(task.title)}}
        }},confirmButton={TextButton(onClick={openDue=false}){Text("Cerrar")}})
}
@Composable private fun CalendarDayCell(day:LocalDate,selected:LocalDate,today:LocalDate,events:List<AgendaEvent>,
    deadline:Boolean,modifier:Modifier,open:()->Unit){
    val colors=MaterialTheme.colorScheme
    val description=dayLabel(day)+(if(events.isEmpty())"" else ", "+events.size+" eventos")+(if(deadline)", con vencimiento" else "")
    Surface(onClick=open,modifier=modifier.heightIn(min=50.dp).semantics{contentDescription=description},
        shape=RoundedCornerShape(10.dp),color=if(day==selected)colors.primaryContainer else colors.surface,
        border=if(day==today)BorderStroke(1.dp,colors.primary)else null){
        Column(Modifier.padding(horizontal=2.dp,vertical=5.dp),horizontalAlignment=Alignment.CenterHorizontally,
            verticalArrangement=Arrangement.spacedBy(4.dp,Alignment.CenterVertically)){
            Text(day.dayOfMonth.toString(),style=MaterialTheme.typography.labelLarge,
                color=if(day==selected)colors.onPrimaryContainer else colors.onSurface)
            Row(horizontalArrangement=Arrangement.spacedBy(2.dp)){
                events.take(if(deadline)2 else 3).forEach{event->
                    Box(Modifier.size(4.dp).background(eventAccent(event),RoundedCornerShape(3.dp)))
                }
                if(deadline)Box(Modifier.size(4.dp).background(Peach,RoundedCornerShape(3.dp)))
            }
        }
    }
}

@Composable private fun eventBackground(e:AgendaEvent)=if(e.session.isBreak==true)MaterialTheme.colorScheme.surfaceVariant else soft(if(e.session.calendarTitle.isNotBlank())Lilac else taskColor(e.task),if(e.session.done==true).13f else .34f)
@Composable private fun eventAccent(e:AgendaEvent)=if(e.session.isBreak==true)MaterialTheme.colorScheme.outline else if(e.session.calendarTitle.isNotBlank())Lilac else taskColor(e.task)

@Composable private fun TimeGrid(days:List<LocalDate>,selected:LocalDate,events:List<AgendaEvent>,modifier:Modifier,choose:(LocalDate)->Unit,open:(AgendaEvent)->Unit){
    val zone=ZoneId.systemDefault();val hourHeight=if(days.size==1)96.dp else 78.dp
    val vScroll=rememberScrollState();val hScroll=rememberScrollState();val density=LocalDensity.current
    val selectedBounds=TimelineLayout.bounds(selected,zone)
    val first=events.filter{it.start<selectedBounds.end&&it.end>selectedBounds.start}.minOfOrNull{maxOf(it.start,selectedBounds.start)}
    val initialHour=if(first==null)8 else (((first-selectedBounds.start)/3600000).toInt()-1).coerceIn(0,23)
    LaunchedEffect(days,selected){vScroll.scrollTo(with(density){(hourHeight*initialHour).roundToPx()});if(days.size>1)hScroll.scrollTo(with(density){(118.dp*days.indexOf(selected).coerceAtLeast(0)).roundToPx()})}
    val maxHours=days.maxOf{d->val bound=TimelineLayout.bounds(d,zone);((bound.end-bound.start)/3600000).toInt()}
    BoxWithConstraints(modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surface)){
        val dayWidth=if(days.size==1)(maxWidth-48.dp).coerceAtLeast(80.dp)else 118.dp
        Column{
            Row(Modifier.fillMaxWidth()){
                Box(Modifier.width(48.dp).height(48.dp),contentAlignment=Alignment.Center){Text("Hora",style=MaterialTheme.typography.labelSmall)}
                Row(Modifier.weight(1f).horizontalScroll(hScroll)){
                    days.forEach{d->
                        Surface(Modifier.width(dayWidth).height(48.dp).clickable{choose(d)},color=if(d==selected)soft(Blue,.17f)else MaterialTheme.colorScheme.surface){
                            Box(contentAlignment=Alignment.Center){Text(dayLabel(d),style=MaterialTheme.typography.labelLarge)}
                        }
                    }
                }
            }
            HorizontalDivider()
            Row(Modifier.weight(1f).fillMaxWidth().verticalScroll(vScroll)){
                Box(Modifier.width(48.dp).height(hourHeight*maxHours)){
                    for(hour in 0 until maxHours){val label=selectedBounds.start+hour*3600000L;Text(time(label),Modifier.offset(y=hourHeight*hour).padding(start=5.dp,top=3.dp),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
                }
                Row(Modifier.weight(1f).horizontalScroll(hScroll)){
                    days.forEach{d->DayColumn(d,events,dayWidth,hourHeight,maxHours,open)}
                }
            }
        }
    }
}
@Composable private fun DayColumn(day:LocalDate,events:List<AgendaEvent>,width:Dp,hourHeight:Dp,maxHours:Int,open:(AgendaEvent)->Unit){
    val bounds=TimelineLayout.bounds(day,ZoneId.systemDefault())
    val placed=remember(events,bounds){TimelineLayout.place(events.map{TimelineSpan(it.id,it.start,it.end)},bounds)}
    val byId=remember(events){events.associateBy{it.id}}
    val hours=((bounds.end-bounds.start)/3600000).toInt()
    Box(Modifier.width(width).height(hourHeight*maxHours).border(.5.dp,MaterialTheme.colorScheme.outlineVariant)){
        for(hour in 0 until hours)Box(Modifier.offset(y=hourHeight*hour).fillMaxWidth().height(.6.dp).background(MaterialTheme.colorScheme.outlineVariant))
        placed.forEach{p->key(p.id){
            val e=byId.getValue(p.id)
            val y=hourHeight*((p.start-bounds.start)/3600000f)
            val height=hourHeight*((p.end-p.start)/3600000f)
            val lane=width/p.lanes
            val accent=eventAccent(e);val bg=eventBackground(e)
            Surface(Modifier.offset(x=lane*p.lane,y=y).width(lane).height(height).padding(horizontal=2.dp).clip(RoundedCornerShape(7.dp)).clickable{open(e)}.semantics{contentDescription=e.title+", "+time(p.start)+" a "+time(p.end)},shape=RoundedCornerShape(7.dp),color=bg){
                Row(Modifier.fillMaxSize()){
                    Box(Modifier.width(3.dp).fillMaxHeight().background(accent))
                    Column(Modifier.weight(1f).padding(horizontal=4.dp,vertical=if(height>=28.dp)4.dp else 0.dp)){
                        Text(e.title,maxLines=if(height>=70.dp)2 else 1,overflow=TextOverflow.Ellipsis,fontSize=if(height<22.dp)9.sp else 12.sp,lineHeight=if(height<22.dp)10.sp else 14.sp)
                        if(height>=40.dp)Text(time(p.start)+"–"+time(p.end),fontSize=10.sp,maxLines=1)
                        if(height>=80.dp)e.task?.phases?.find{it.id==e.session.phaseId}?.let{Text(it.title,fontSize=10.sp,maxLines=2,overflow=TextOverflow.Ellipsis)}
                    }
                }
            }
        }}
        if(day==LocalDate.now()){val elapsed=System.currentTimeMillis()-bounds.start;if(elapsed in 0 until (bounds.end-bounds.start))Box(Modifier.offset(y=hourHeight*(elapsed/3600000f)).fillMaxWidth().height(2.dp).background(MaterialTheme.colorScheme.error))}
    }
}
@Composable internal fun SessionDetails(s:Session,task:Task?,sessions:List<Session>,tasks:List<Task>,close:()->Unit,save:(Session)->Unit,delete:()->Unit,edit:(Task)->Unit){
    var date by remember(s.id){mutableStateOf(sessionDate(s.start).toString())}
    var startText by remember(s.id){mutableStateOf(time(s.start))}
    var duration by remember(s.id){mutableStateOf(((s.end-s.start)/60000).toString())}
    var done by remember(s.id){mutableStateOf(s.done)}
    var error by remember(s.id){mutableStateOf("")};var confirmDelete by remember(s.id){mutableStateOf(false)}
    AlertDialog(onDismissRequest=close,title={Text(if(s.isBreak)"Descanso" else task?.title?:"Evento")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
        DateField(date,{date=it},"Fecha",false);Field(startText,{startText=it},"Inicio HH:mm");Field(duration,{duration=it},"Duración (min)")
        if(s.isBreak)Text(task?.planHints?.breakReason?.takeIf{it.isNotBlank()}?:"Pausa reservada",style=MaterialTheme.typography.bodySmall)
        else{Row(verticalAlignment=Alignment.CenterVertically){Checkbox(done,{done=it});Text("Completada")};if(task!=null)TextButton(onClick={edit(task)}){Text("Abrir tarea")}}
        if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
        TextButton(onClick={confirmDelete=true}){Text(if(s.isBreak)"Eliminar descanso" else "Eliminar sesión",color=MaterialTheme.colorScheme.error)}
    }},confirmButton={TextButton(onClick={
        runCatching{
            val a=LocalDate.parse(date).atTime(LocalTime.parse(startText)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val n=duration.toInt();require(n in 1..1440){"Duración inválida"}
            val v=s.copy(start=a,end=a+n*60000L,done=done)
            require(sessions.none{OverlapPolicy.conflict(v,it,tasks)}){"Ese horario está ocupado"}
            v
        }.onSuccess(save).onFailure{error=it.message?:"Datos inválidos"}
    }){Text("Guardar")}},dismissButton={TextButton(onClick=close){Text("Cerrar")}})
    if(confirmDelete)Confirm("Eliminar bloque","Se quitará del calendario.",{confirmDelete=false},delete)
}
