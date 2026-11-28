package es.planidroid.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import es.planidroid.app.domain.*
import java.time.LocalDate

internal enum class TaskOrder(val label:String){
    DUE("Fecha límite"), PRIORITY("Prioridad"), TITLE("Nombre")
}

internal fun visibleTasks(tasks:List<Task>,query:String,filter:String,order:TaskOrder,today:LocalDate):List<Task>{
    val term=InventoryConsumption.fold(query.trim())
    val due=tasks.associate{it.id to runCatching{LocalDate.parse(it.due)}.getOrNull()}
    val candidates=tasks.filter{task->
        val open=task.status !in setOf(Status.DONE,Status.ARCHIVED)
        val date=due[task.id]
        val matches=when(filter){
            "Pendientes"->open
            "Completadas"->task.status==Status.DONE
            "Archivadas"->task.status==Status.ARCHIVED
            "Hoy"->open&&date==today
            "Atrasadas"->open&&date!=null&&date<today
            "Sin fecha"->open&&date==null
            "Todas"->true
            else->task.category.label==filter&&task.status!=Status.ARCHIVED
        }
        matches&&(term.isBlank()||listOf(task.title,task.description,task.tags.joinToString(" "))
            .any{InventoryConsumption.fold(it).contains(term)})
    }
    val dueOrder=compareBy<Task>{due[it.id]?:LocalDate.MAX}.thenByDescending{it.priority.ordinal}
    return when(order){
        TaskOrder.DUE->candidates.sortedWith(dueOrder)
        TaskOrder.PRIORITY->candidates.sortedWith(compareByDescending<Task>{it.priority.ordinal}.then(dueOrder))
        TaskOrder.TITLE->candidates.sortedBy{InventoryConsumption.fold(it.title)}
    }
}

@Composable fun TaskList(
    tasks:List<Task>,edit:(Task)->Unit,add:()->Unit,delete:(Task)->Unit,changeStatus:(Task,Status)->Unit,
    projects:(()->Unit)?=null,openPlan:((Task)->Unit)?=null
){
    var query by rememberSaveable{mutableStateOf("")}
    var filter by rememberSaveable{mutableStateOf("Pendientes")}
    var order by rememberSaveable{mutableStateOf(TaskOrder.DUE)}
    var filtersOpen by remember{mutableStateOf(false)}
    var sortOpen by remember{mutableStateOf(false)}
    var showSearch by rememberSaveable{mutableStateOf(false)}
    var remove by remember{mutableStateOf<Task?>(null)}
    SectionBack(showSearch,priority=10){showSearch=false;query=""}
    val today=LocalDate.now()
    val shown=remember(tasks,query,filter,order,today){visibleTasks(tasks,query,filter,order,today)}
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        item{
            Surface(shape=RoundedCornerShape(22.dp),color=MaterialTheme.colorScheme.surfaceContainerLow){
                Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(7.dp)){
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Column(Modifier.weight(1f)){
                            Text(filter,style=MaterialTheme.typography.titleLarge)
                            Text(if(shown.size==1)"1 tarea" else shown.size.toString()+" tareas",
                                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Box{
                            IconButton(onClick={filtersOpen=true}){Icon(Icons.Default.FilterList,"Filtrar tareas")}
                            DropdownMenu(filtersOpen,{filtersOpen=false}){
                                (listOf("Pendientes","Hoy","Atrasadas","Sin fecha","Completadas","Archivadas","Todas")+Category.entries.map{it.label})
                                    .forEach{option->
                                        DropdownMenuItem(text={Text(option)},onClick={filter=option;filtersOpen=false},
                                            leadingIcon=if(option==filter)({Icon(Icons.Default.Check,null)})else null)
                                    }
                            }
                        }
                        Box{
                            IconButton(onClick={sortOpen=true}){Icon(Icons.Default.Sort,"Ordenar tareas")}
                            DropdownMenu(sortOpen,{sortOpen=false}){
                                TaskOrder.entries.forEach{option->
                                    DropdownMenuItem(text={Text(option.label)},onClick={order=option;sortOpen=false},
                                        leadingIcon=if(order==option)({Icon(Icons.Default.Check,null)})else null)
                                }
                            }
                        }
                        IconButton(onClick={showSearch=!showSearch;if(!showSearch)query=""}){
                            Icon(if(showSearch)Icons.Default.Close else Icons.Default.Search,
                                if(showSearch)"Cerrar búsqueda" else "Buscar tareas")
                        }
                    }
                    if(showSearch)OutlinedTextField(query,{query=it.take(180)},Modifier.fillMaxWidth(),
                        singleLine=true,label={Text("Buscar tareas")},shape=RoundedCornerShape(14.dp))
                    ActionFlow{
                        FilledTonalButton(onClick=add){
                            Icon(Icons.Default.Add,null);Spacer(Modifier.width(8.dp));Text("Añadir tarea")
                        }
                        if(projects!=null)TextButton(onClick=projects){
                            Icon(Icons.Default.FolderOpen,null);Spacer(Modifier.width(8.dp));Text("Proyectos")
                        }
                    }
                }
            }
            if(shown.isEmpty())Text(if(query.isBlank())"Esta vista no tiene tareas." else "No hay coincidencias.",
                color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(vertical=12.dp))
        }
        items(shown,key={it.id}){task->
            TaskListRow(task,today,{edit(task)},openPlan?.takeIf{
                task.status in setOf(Status.PENDING,Status.ACTIVE)&&TaskConstraints.unmet(task,tasks).isEmpty()
            }?.let{schedule->{schedule(task)}},{changeStatus(task,it)},{remove=task})
        }
    }
    remove?.let{task->Confirm("Eliminar "+task.title,"Se eliminarán también sus sesiones, descansos y recordatorios.",
        {remove=null},{delete(task)})}
}

@Composable private fun TaskListRow(
    task:Task,today:LocalDate,edit:()->Unit,plan:(()->Unit)?,changeStatus:(Status)->Unit,remove:()->Unit
){
    var menu by remember(task.id){mutableStateOf(false)}
    val completed=task.status==Status.DONE
    val archived=task.status==Status.ARCHIVED
    val date=runCatching{LocalDate.parse(task.due)}.getOrNull()
    val due=date?.let{if(it<today&&!completed&&!archived)"Vencida" else agendaDistance(it,today)}
    Surface(Modifier.fillMaxWidth(),shape=RoundedCornerShape(18.dp),color=MaterialTheme.colorScheme.surface){
        Row(Modifier.padding(horizontal=4.dp,vertical=3.dp),verticalAlignment=Alignment.CenterVertically){
            if(!archived)IconButton(onClick={changeStatus(if(completed)Status.PENDING else Status.DONE)}){
                Icon(if(completed)Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                    if(completed)"Reabrir tarea" else "Completar tarea",tint=taskColor(task))
            }else Icon(Icons.Default.Archive,null,Modifier.padding(12.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.weight(1f).clickable(onClick=edit).padding(vertical=10.dp,horizontal=4.dp),
                verticalArrangement=Arrangement.spacedBy(3.dp)){
                Text(task.title,style=MaterialTheme.typography.titleMedium)
                val details=listOfNotNull(due,task.status.label.takeIf{task.status!=Status.PENDING},
                    task.minutes.takeIf{it>0}?.let{it.toString()+" min"})
                if(details.isNotEmpty())Text(details.joinToString(" · "),style=MaterialTheme.typography.bodySmall,
                    color=if(due=="Vencida")MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box{
                IconButton(onClick={menu=true}){Icon(Icons.Default.MoreVert,"Opciones de "+task.title)}
                DropdownMenu(menu,{menu=false}){
                    if(plan!=null)DropdownMenuItem(text={Text("Planificar")},onClick={menu=false;plan()},
                        leadingIcon={Icon(Icons.Default.EventAvailable,null)})
                    DropdownMenuItem(text={Text("Editar")},onClick={menu=false;edit()},leadingIcon={Icon(Icons.Default.Edit,null)})
                    DropdownMenuItem(text={Text(if(archived)"Restaurar tarea" else "Archivar tarea")},
                        onClick={menu=false;changeStatus(if(archived)Status.PENDING else Status.ARCHIVED)},
                        leadingIcon={Icon(if(archived)Icons.Default.Unarchive else Icons.Default.Archive,null)})
                    DropdownMenuItem(text={Text("Eliminar tarea",color=MaterialTheme.colorScheme.error)},
                        onClick={menu=false;remove()},leadingIcon={Icon(Icons.Default.DeleteOutline,null,tint=MaterialTheme.colorScheme.error)})
                }
            }
        }
    }
}
