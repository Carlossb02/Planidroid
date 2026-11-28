package es.planidroid.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import es.planidroid.app.domain.*
import es.planidroid.app.sync.AiConfig
import es.planidroid.app.sync.SharedCloud
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal data class GeminiTurn(val id:String,val question:String,val answer:String,val action:AssistantAction?)

internal class AssistantConversation {
    var input by mutableStateOf("")
    var turns by mutableStateOf(emptyList<GeminiTurn>())
    var includeAgenda by mutableStateOf(false)
    var includePantry by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var failure by mutableStateOf("")
    fun reset(){
        input="";turns=emptyList();includeAgenda=false;includePantry=false;failure=""
    }
}

@Composable internal fun AssistantScreen(
    uid:String,tasks:List<Task>,lists:List<ShoppingList>,model:PlanidroidModel,
    openPlan:(Task)->Unit,availability:String,inventory:List<Item>,conversation:AssistantConversation
){
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val listState=rememberLazyListState()
    val eligible=remember(tasks){tasks.filter{
        it.status in setOf(Status.PENDING,Status.ACTIVE)&&TaskConstraints.unmet(it,tasks).isEmpty()
    }}
    val foods=remember(inventory,java.time.LocalDate.now()){inventory.filter(::usablePantryItem)
        .sortedBy{it.expiry.ifBlank{"9999"}}.take(24)}
    val personalLists=rememberPersonalShoppingLists(uid,lists)
    var pending by remember(uid){mutableStateOf<GeminiTurn?>(null)}
    var job by remember{mutableStateOf<Job?>(null)}
    var connect by remember{mutableStateOf(false)}
    var contextOpen by remember{mutableStateOf(false)}
    var clearOpen by remember{mutableStateOf(false)}
    fun finish(turn:GeminiTurn){
        conversation.turns=conversation.turns.map{if(it.id==turn.id)it.copy(action=null)else it}
        pending=null
    }
    fun draft(value:String){
        conversation.input=value
        conversation.failure=""
    }
    fun ask(){
        val question=conversation.input.trim()
        if(conversation.busy||question.isBlank())return
        if(!AiConfig.configured(context,uid)){connect=true;return}
        val previous=conversation.turns.takeLast(4).joinToString("\n"){
            "Usuario: "+it.question.take(500)+"\nGemini: "+it.answer.take(700)
        }
        val included=if(conversation.includeAgenda)eligible.take(20)else emptyList()
        val agenda=if(conversation.includeAgenda){
            included.joinToString("\n"){task->
                task.id+" | "+task.title.take(120)+" | "+task.due.ifBlank{"sin fecha"}+" | "+task.minutes+" min"
            }.take(2500)+"\nBloques ocupados: "+availability.take(1700)
        }else ""
        val pantry=if(conversation.includePantry)foods.joinToString("\n"){item->
            item.name.take(120)+" | "+amountText(item.amount)+" "+item.unit.take(25)+
                (if(item.expiry.isNotBlank())" | "+item.expiry else "")
        }else ""
        job=scope.launch(start=CoroutineStart.UNDISPATCHED){
            conversation.busy=true
            conversation.failure=""
            try{
                val answer=AiConfig.provider(context,uid).assistantReply(question,previous,agenda,included.map{it.id}.toSet(),pantry)
                conversation.turns=(conversation.turns+GeminiTurn(newId(),question,answer.answer,answer.action)).takeLast(12)
                conversation.input=""
            }catch(cancellation:CancellationException){throw cancellation}
            catch(exception:Exception){conversation.failure=exception.localizedMessage?:"No se pudo consultar Gemini."}
            finally{conversation.busy=false}
        }
    }
    fun localTasks(){
        val question=conversation.input.trim()
        val tasks=CaptureParser.parse(question).take(12)
        if(tasks.isEmpty())return
        val turn=GeminiTurn(newId(),question,"Borrador generado en el dispositivo.",AssistantAction.Tasks(tasks))
        conversation.turns=(conversation.turns+turn).takeLast(12)
        conversation.input=""
        conversation.failure=""
        pending=turn
    }
    LaunchedEffect(conversation.turns.lastOrNull()?.id,conversation.busy,conversation.failure){
        if(conversation.busy||conversation.failure.isNotBlank())listState.scrollToItem(maxOf(1,conversation.turns.size))
        else if(conversation.turns.isNotEmpty())listState.scrollToItem(conversation.turns.lastIndex)
    }
    Column(Modifier.fillMaxSize().padding(horizontal=ScreenGutter,vertical=6.dp),
        verticalArrangement=Arrangement.spacedBy(6.dp)){
        LazyColumn(Modifier.weight(1f).fillMaxWidth(),state=listState,contentPadding=PaddingValues(vertical=10.dp),
            verticalArrangement=Arrangement.spacedBy(14.dp)){
            if(conversation.turns.isEmpty())item{
                GlassCard(tint=Lilac){
                    Icon(Icons.Default.AutoAwesome,null,tint=MaterialTheme.colorScheme.primary)
                    Text("¿En qué te ayudo?",style=MaterialTheme.typography.headlineSmall)
                    ActionFlow{
                        AssistChip(onClick={draft("Ayúdame a organizar lo que queda del día.");conversation.includeAgenda=true},
                            enabled=!conversation.busy,label={Text("Organizar el día")})
                        AssistChip(onClick={draft("Ayúdame a preparar una lista de la compra: ")},
                            enabled=!conversation.busy,label={Text("Preparar una compra")})
                        AssistChip(onClick={draft("Propón una receta sencilla con lo que tengo.");conversation.includePantry=foods.isNotEmpty()},
                            enabled=!conversation.busy,label={Text("Ideas para cocinar")})
                    }
                }
            }
            items(conversation.turns,key={it.id}){turn->
                Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(7.dp)){
                    Surface(Modifier.align(Alignment.End).widthIn(max=460.dp),shape=RoundedCornerShape(18.dp),
                        color=MaterialTheme.colorScheme.primaryContainer){
                        Text(turn.question,Modifier.padding(horizontal=14.dp,vertical=10.dp),style=MaterialTheme.typography.bodyMedium)
                    }
                    if(turn.answer.isNotBlank())Surface(shape=RoundedCornerShape(18.dp),color=MaterialTheme.colorScheme.surface){
                        Column(Modifier.padding(horizontal=14.dp,vertical=10.dp)){
                            Text(turn.answer,style=MaterialTheme.typography.bodyLarge)
                            TextButton(onClick={
                                context.getSystemService(android.content.ClipboardManager::class.java)
                                    .setPrimaryClip(android.content.ClipData.newPlainText("Respuesta de Gemini",turn.answer))
                            }){Text("Copiar")}
                        }
                    }
                    val label=when(turn.action){
                        is AssistantAction.Tasks->"Revisar tareas"
                        is AssistantAction.ShoppingItems->"Revisar compra"
                        is AssistantAction.Plan->"Revisar planificación"
                        is AssistantAction.Recipe->"Revisar receta"
                        null->null
                    }
                    if(label!=null)FilledTonalButton(enabled=!conversation.busy,onClick={pending=turn}){Text(label)}
                }
            }
            if(conversation.busy)item{
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("Gemini está preparando la respuesta",Modifier.padding(top=6.dp), style=MaterialTheme.typography.bodySmall)
            }
            if(conversation.failure.isNotBlank())item{
                Surface(shape=RoundedCornerShape(16.dp),color=MaterialTheme.colorScheme.errorContainer){
                    Column(Modifier.fillMaxWidth().padding(12.dp)){
                        Text(conversation.failure,color=MaterialTheme.colorScheme.onErrorContainer,style=MaterialTheme.typography.bodyMedium)
                        ActionFlow{
                            TextButton(onClick=::ask){Text("Reintentar")}
                            TextButton(onClick=::localTasks){Text("Crear borrador de tareas sin Gemini")}
                        }
                    }
                }
            }
        }
        if(conversation.includeAgenda||conversation.includePantry){
            val sources=listOfNotNull("Agenda".takeIf{conversation.includeAgenda},"Alimentos".takeIf{conversation.includePantry})
            Text(sources.joinToString(" · "),Modifier.padding(horizontal=4.dp),
                style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
        }
        OutlinedTextField(conversation.input,{draft(it.take(3000))},Modifier.fillMaxWidth(),
            label={Text("Pregunta a Gemini")},minLines=1,maxLines=3,
            readOnly=conversation.busy,shape=RoundedCornerShape(18.dp),
            leadingIcon={
                Box{
                    IconButton(enabled=!conversation.busy,onClick={contextOpen=true}){
                        Icon(Icons.Default.Tune,"Contexto de la consulta")
                    }
                    DropdownMenu(contextOpen,{contextOpen=false}){
                        DropdownMenuItem(text={Text(if(conversation.includeAgenda)"Quitar agenda" else "Incluir agenda")},
                            onClick={conversation.includeAgenda=!conversation.includeAgenda;contextOpen=false})
                        DropdownMenuItem(text={Text(if(conversation.includePantry)"Quitar alimentos" else "Incluir alimentos disponibles")},
                            enabled=foods.isNotEmpty()||conversation.includePantry,
                            onClick={conversation.includePantry=!conversation.includePantry;contextOpen=false})
                        if(conversation.turns.isNotEmpty()){
                            HorizontalDivider()
                            DropdownMenuItem(text={Text("Nueva conversación")},onClick={contextOpen=false;clearOpen=true})
                        }
                    }
                }
            },
            trailingIcon={
                if(conversation.busy)IconButton(onClick={job?.cancel()}){Icon(Icons.Default.Close,"Cancelar consulta")}
                else IconButton(onClick=::ask,enabled=conversation.input.isNotBlank()){
                    Icon(Icons.AutoMirrored.Filled.Send,"Enviar consulta")
                }
            })
    }
    if(connect)PersonalGeminiDialog(uid){connect=false}
    if(clearOpen)Confirm("Nueva conversación","Se borrará la conversación de esta sesión.",{clearOpen=false},conversation::reset)
    pending?.let{turn->
        when(val action=turn.action){
            is AssistantAction.Tasks -> ReviewAssistantTasks(action.entries,{pending=null}){entries,done->
                model.saveAssistantTasks(entries){failure->done(failure);if(failure==null)finish(turn)}
            }
            is AssistantAction.ShoppingItems -> ReviewAssistantShopping(action.entries,personalLists,{pending=null}){entries,list,newList,done->
                model.saveAssistantShopping(entries,list,newList){failure->done(failure);if(failure==null)finish(turn)}
            }
            is AssistantAction.Plan -> {
                val target=eligible.find{it.id==action.taskId}
                if(target!=null)Confirm("Planificar "+target.title,"Revisa la disponibilidad en la propuesta del calendario.",
                    {pending=null},{finish(turn);openPlan(target)})
                else AlertDialog(onDismissRequest={pending=null},title={Text("Tarea no disponible")},
                    text={Text("La tarea ha cambiado. Puedes pedir otra propuesta.")},
                    confirmButton={TextButton(onClick={finish(turn)}){Text("Cerrar")}})
            }
            is AssistantAction.Recipe -> RecipeEditor(action.entry,{pending=null}){recipe,done->
                model.saveRecipes(listOf(recipe)){failure->done(failure);if(failure==null)finish(turn)}
            }
            null -> Unit
        }
    }
}

@Composable internal fun ReviewAssistantTasks(
    entries:List<Task>,close:()->Unit,save:(List<Task>,(String?)->Unit)->Unit
){
    var selected by remember(entries){mutableStateOf(entries.map{it.id}.toSet())}
    var drafts by remember(entries){mutableStateOf(entries)}
    var expanded by remember(entries){mutableStateOf<String?>(null)}
    var busy by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf("")}
    val outgoing=drafts.filter{it.id in selected}
    val valid=outgoing.isNotEmpty()&&outgoing.all{it.title.isNotBlank()&&
        (it.due.isEmpty()||runCatching{java.time.LocalDate.parse(it.due)}.isSuccess)}
    AlertDialog(onDismissRequest={if(!busy)close()},title={Text("Crear tareas")},text={
        Column(Modifier.heightIn(max=360.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
            drafts.forEach{task->
                Row(verticalAlignment=Alignment.CenterVertically){
                    Checkbox(task.id in selected,{selected=if(it)selected+task.id else selected-task.id},enabled=!busy)
                    Column(Modifier.weight(1f)){
                        Text(task.title.ifBlank{"Tarea sin título"},style=MaterialTheme.typography.titleSmall)
                        val detail=listOfNotNull(task.due.takeIf{it.isNotBlank()},task.minutes.takeIf{it>0}?.let{it.toString()+" min"}).joinToString(" · ")
                        if(detail.isNotBlank())Text(detail,style=MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick={expanded=if(expanded==task.id)null else task.id},enabled=!busy){Text("Editar")}
                }
                if(expanded==task.id){
                    Field(task.title,{value->drafts=drafts.map{if(it.id==task.id)it.copy(title=value.take(180))else it}},"Título")
                    DateField(task.due,{value->drafts=drafts.map{if(it.id==task.id)it.copy(due=value,category=if(value.isBlank())Category.INBOX else Category.DEADLINE)else it}},"Fecha límite")
                    Field(task.minutes.takeIf{it>0}?.toString().orEmpty(),{value->
                        val minutes=value.ifBlank{"0"}.toIntOrNull()?.takeIf{it in 0..100000}
                        if(minutes!=null)drafts=drafts.map{if(it.id==task.id)it.copy(minutes=minutes)else it}
                    },"Duración (min)")
                }
            }
            if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
        }
    },confirmButton={Button(enabled=valid&&!busy,onClick={
        busy=true;error=""
        save(outgoing){failure->busy=false;error=failure.orEmpty()}
    }){Text("Guardar")}},dismissButton={TextButton(enabled=!busy,onClick=close){Text("Cancelar")}})
}

@Composable internal fun rememberPersonalShoppingLists(uid:String,lists:List<ShoppingList>):List<ShoppingList>{
    val context=LocalContext.current
    val cloud=remember(uid){if(uid=="local")null else runCatching{SharedCloud(context)}.getOrNull()}
    var shared by remember(uid){mutableStateOf(cloud?.cached()?.first.orEmpty())}
    LaunchedEffect(cloud){cloud?.observeCached()?.collect{shared=it.first}}
    return lists.filter{list->
        shared.none{it.kind=="shopping_list"&&it.role=="owner"&&it.sourceId==list.id}
    }
}

@Composable internal fun ReviewAssistantShopping(
    entries:List<Shopping>,lists:List<ShoppingList>,close:()->Unit,
    save:(List<Shopping>,ShoppingList,Boolean,(String?)->Unit)->Unit
){
    var selected by remember(entries){mutableStateOf(entries.map{it.id}.toSet())}
    var drafts by remember(entries){mutableStateOf(entries)}
    var amounts by remember(entries){mutableStateOf(entries.associate{it.id to if(it.quantitySpecified)amountText(it.quantity)else ""})}
    var expanded by remember(entries){mutableStateOf<String?>(null)}
    var target by remember(entries){mutableStateOf(lists.firstOrNull()?.id.orEmpty())}
    var name by remember(entries){mutableStateOf("Compra")}
    var busy by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf("")}
    val existing=lists.find{it.id==target}
    fun amount(id:String)=amounts[id].orEmpty().trim().replace(',','.').toDoubleOrNull()
    val outgoing=drafts.filter{it.id in selected}
    val valid=outgoing.isNotEmpty()&&(if(target.isBlank())name.isNotBlank()else existing!=null)&&outgoing.all{
        val number=amount(it.id)
        it.name.isNotBlank()&&(amounts[it.id].isNullOrBlank()||(number!=null&&number.isFinite()&&number>0&&number<=100000))
    }
    AlertDialog(onDismissRequest={if(!busy)close()},title={Text("Añadir a la compra")},text={
        Column(Modifier.heightIn(max=360.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
            if(lists.isNotEmpty())Choice("Lista personal",lists.map{it.id}+listOf(""),target,
                {id->lists.find{it.id==id}?.name?:"Nueva lista"}){if(!busy)target=it}
            if(target.isBlank())Field(name,{name=it.take(180)},"Nombre de la nueva lista")
            drafts.forEach{item->
                Row(verticalAlignment=Alignment.CenterVertically){
                    Checkbox(item.id in selected,{selected=if(it)selected+item.id else selected-item.id},enabled=!busy)
                    ProductGlyph(item.name,Modifier.size(30.dp),item.icon)
                    Column(Modifier.weight(1f).padding(start=8.dp)){
                        Text(item.name.ifBlank{"Producto sin nombre"},style=MaterialTheme.typography.titleSmall)
                        if(!amounts[item.id].isNullOrBlank())Text((amounts[item.id].orEmpty()+" "+item.unit).trim(),style=MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick={expanded=if(expanded==item.id)null else item.id},enabled=!busy){Text("Editar")}
                }
                if(expanded==item.id){
                    Field(item.name,{value->drafts=drafts.map{if(it.id==item.id)it.copy(name=value.take(180),icon=guessIcon(value))else it}},"Nombre del producto")
                    Field(amounts[item.id].orEmpty(),{value->amounts=amounts+(item.id to value.take(18))},"Cantidad")
                    UnitSelector(item.unit,{value->drafts=drafts.map{if(it.id==item.id)it.copy(unit=value)else it}})
                }
            }
            if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
        }
    },confirmButton={Button(enabled=valid&&!busy,onClick={
        busy=true;error=""
        val products=outgoing.map{item->
            val value=amount(item.id)
            item.copy(name=item.name.trim(),quantity=value?:1.0,quantitySpecified=value!=null,
                unit=if(value!=null)item.unit else "")
        }
        save(products,existing?:ShoppingList(name=name.trim()),existing==null){
            busy=false;error=it.orEmpty()
        }
    }){Text("Añadir")}},dismissButton={TextButton(enabled=!busy,onClick=close){Text("Cancelar")}})
}
