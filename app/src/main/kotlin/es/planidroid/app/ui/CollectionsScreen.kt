package es.planidroid.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import es.planidroid.app.domain.*
import es.planidroid.app.sync.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.collect

private class CollectionAccess(val api:SharedCloud?,private val scope:CoroutineScope){
    var spaces by mutableStateOf(api?.cached()?.first.orEmpty())
        private set
    var invites by mutableStateOf(api?.cached()?.second.orEmpty())
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf("")
        private set
    fun work(refresh:Boolean=true,finished:((String?)->Unit)?=null,action:suspend (SharedCloud)->Unit={}){
        val cloud=api?:run{
            error="No hay acceso compartido para esta cuenta. Comprueba tu sesión."
            finished?.invoke(error)
            return
        }
        if(busy){
            error="Hay otra operación en curso. Inténtalo en unos segundos."
            finished?.invoke(error)
            return
        }
        busy=true;error=""
        scope.launch{
            var failure:String?=null
            try{
                val updated=withTimeoutOrNull(25_000){
                    action(cloud)
                    if(refresh)cloud.list(requireFresh=true) else cloud.cached()
                }?:error("No se pudo confirmar la operación. Actualiza antes de repetirla.")
                spaces=updated.first
                invites=updated.second
            }
            catch(e:CancellationException){throw e}
            catch(e:com.google.firebase.firestore.FirebaseFirestoreException){failure=if(e.code==com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED)"Acceso denegado. Comprueba en Ajustes si tu cuenta está autorizada." else e.localizedMessage?:"No se pudo conectar"}
            catch(e:Exception){failure=e.localizedMessage?:"No se pudo conectar"}
            finally{busy=false}
            error=failure.orEmpty()
            finished?.invoke(failure)
        }
    }
    suspend fun observe(){api?.observeCached()?.collect{r->spaces=r.first;invites=r.second}}
    suspend fun refreshNow(){val r=api!!.list();spaces=r.first;invites=r.second}
}
@Composable private fun collectionAccess(uid:String):CollectionAccess{
    val ctx=LocalContext.current;val scope=rememberCoroutineScope()
    val state=remember(uid){CollectionAccess(if(uid=="local")null else runCatching{SharedCloud(ctx)}.getOrNull(),scope)}
    LaunchedEffect(state){state.observe()}
    LaunchedEffect(state){if(state.api?.needsRefresh()==true&&Cloud.networkAvailable(ctx))state.work()}
    return state
}
@Composable private fun OnlineCollections(state:CollectionAccess,uid:String){
    val online=LocalOnlineAccess.current
    if(uid=="local"){
        OutlinedButton(onClick={online("recibir y compartir contenido")},modifier=Modifier.fillMaxWidth()){Icon(Icons.Outlined.People,null);Spacer(Modifier.width(8.dp));Text("Compartido")}
    }else{
        Row(verticalAlignment=Alignment.CenterVertically){
            Text("Compartido",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
            IconButton(onClick={state.work()},enabled=!state.busy){Icon(Icons.Outlined.Refresh,"Actualizar")}
        }
        val pending=state.api?.pendingEdits()?.size?:0
        if(pending>0)Text("$pending cambios compartidos pendientes",style=MaterialTheme.typography.bodySmall)
        if(!Cloud.networkAvailable(LocalContext.current))Text("Sin conexión · copia local",style=MaterialTheme.typography.bodySmall)
        if(state.busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(state.error.isNotBlank())Text(state.error,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
        state.invites.forEach{m->GlassCard(tint=Lilac){
            Text("Invitación recibida",style=MaterialTheme.typography.titleMedium)
            Text("Permiso: "+roleLabel(m.role),style=MaterialTheme.typography.bodySmall)
            Row{TextButton(enabled=!state.busy,onClick={state.work{it.respond(m,true)}}){Text("Aceptar")};TextButton(enabled=!state.busy,onClick={state.work{it.respond(m,false)}}){Text("Rechazar")}}
        }}
    }
}
private fun roleLabel(role:String)=when(role){"owner"->"Propio";"reader"->"Solo lectura";"editor"->"Puede editar";"admin"->"Administrador";else->"Compartido"}
@Composable private fun CollectionNameDialog(title:String,close:()->Unit,save:(String)->Unit,initial:String=""){
    var name by remember(initial){mutableStateOf(initial)}
    AlertDialog(onDismissRequest=close,title={Text(title)},text={Field(name,{name=it.take(180)},"Nombre")},confirmButton={Button(enabled=name.isNotBlank(),onClick={save(name.trim());close()}){Text(if(initial.isBlank())"Crear" else "Guardar")}},dismissButton={TextButton(onClick=close){Text("Cancelar")}})
}
@Composable private fun PublishCollection(title:String,body:String,access:CollectionAccess,close:()->Unit,
    publish:suspend (SharedCloud)->Unit
){
    var busy by remember{mutableStateOf(false)}
    var failure by remember{mutableStateOf<String?>(null)}
    AlertDialog(onDismissRequest={if(!busy)close()},title={Text(title)},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text(body)
            if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
            failure?.let{Text(it,color=MaterialTheme.colorScheme.error)}
        }
    },confirmButton={TextButton(enabled=!busy,onClick={
        busy=true
        failure=null
        access.work(refresh=false,finished={result->
            busy=false
            failure=result
            if(result==null)close()
        },action=publish)
    }){Text("Continuar")}},dismissButton={TextButton(enabled=!busy,onClick=close){Text("Cancelar")}})
}

@Composable private fun CollectionInvite(space:SharedSpace,access:CollectionAccess,close:()->Unit){
    val api=access.api?:return
    val scope=rememberCoroutineScope()
    var email by remember(space.id){mutableStateOf("")}
    var role by remember(space.id){mutableStateOf("editor")}
    var people by remember(space.id){mutableStateOf(emptyList<Membership>())}
    var revision by remember(space.id){mutableIntStateOf(0)}
    var loadError by remember(space.id){mutableStateOf("")}
    var error by remember(space.id){mutableStateOf("")}
    var notice by remember(space.id){mutableStateOf("")}
    var busy by remember(space.id){mutableStateOf(false)}
    LaunchedEffect(space.id,revision){
        loadError=""
        try{
            people=withTimeoutOrNull(10_000){api.participants(space)}?:error("No se pudo actualizar la lista de participantes.")
        }catch(e:CancellationException){throw e}
        catch(_:Exception){loadError="No se pudo actualizar la lista de participantes."}
    }
    fun work(action:suspend ()->Unit){
        busy=true;error="";notice=""
        scope.launch{
            try{
                withTimeoutOrNull(15_000){action();true}?:error("No se pudo confirmar la operación. Actualiza los participantes.")
                revision++
            }catch(e:CancellationException){throw e}
            catch(e:Exception){error=e.localizedMessage?:"No se pudo compartir."}
            finally{busy=false}
        }
    }
    AlertDialog(onDismissRequest={if(!busy)close()},title={Text("Compartir "+space.title)},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Text("La otra persona puede aceptar desde Ajustes → Compartido.")
            Field(email,{email=it.take(254)},"Correo de Google")
            Choice("Permiso",listOf("reader","editor"),role,::roleLabel){role=it}
            people.forEach{member->
                Row(verticalAlignment=Alignment.CenterVertically){
                    Column(Modifier.weight(1f)){
                        Text(member.email)
                        Text(roleLabel(member.role)+" · "+when(member.status){
                            "accepted"->"Aceptada";"declined"->"Rechazada";else->"Pendiente"
                        },style=MaterialTheme.typography.bodySmall)
                    }
                    TextButton(enabled=!busy,onClick={work{api.revoke(member);notice="Acceso revocado."}}){Text("Revocar")}
                }
            }
            if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
            if(notice.isNotBlank())Text(notice,color=MaterialTheme.colorScheme.primary)
            if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
            if(loadError.isNotBlank()){
                Text(loadError,color=MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(enabled=!busy,onClick={revision++}){Text("Actualizar participantes")}
            }
        }
    },confirmButton={Button(enabled=!busy&&email.isNotBlank(),onClick={
        val target=email.trim()
        val permission=role
        work{
            check(people.none{it.status=="accepted"&&it.email.equals(target,ignoreCase=true)}){"Esta persona ya tiene acceso."}
            api.invite(space,target,permission)
            email=""
            notice="Invitación enviada a "+target+"."
        }
    }){Text("Invitar")}},dismissButton={TextButton(enabled=!busy,onClick=close){Text("Cerrar")}})
}

@Composable fun ShoppingListsScreen(uid:String,lists:List<ShoppingList>,shopping:List<Shopping>,history:List<Purchase>,inventory:List<Item>,model:PlanidroidModel){
    val access=collectionAccess(uid);val online=LocalOnlineAccess.current
    val legacy=ShoppingList(id="legacy-shopping",name="Mi compra")
    val local=lists+if(shopping.any{it.listId.isBlank()}||history.any{it.listId.isBlank()})listOf(legacy)else emptyList()
    val shared=access.spaces.filter{it.kind=="shopping_list"}
    var selectedId by rememberSaveable(uid){mutableStateOf<String?>(null)}
    val selected=local.find{it.id==selectedId}
    var remote by rememberSaveable(uid){mutableStateOf<String?>(null)}
    var create by remember{mutableStateOf(false)}
    var publish by remember{mutableStateOf<ShoppingList?>(null)}
    var renameList by remember(uid){mutableStateOf<ShoppingList?>(null)}
    var renameSharedList by remember(uid){mutableStateOf<SharedSpace?>(null)}
    var removeList by remember(uid){mutableStateOf<ShoppingList?>(null)}
    var removeSharedList by remember(uid){mutableStateOf<SharedSpace?>(null)}
    var invite by remember{mutableStateOf<String?>(null)}
    val currentRemote=shared.find{it.id==remote}
    fun key(l:ShoppingList)=if(l.id==legacy.id)"" else l.id
    SectionBack(selectedId!=null||remote!=null,currentRemote?.title?:selected?.name){selectedId=null;remote=null}
    if(currentRemote!=null){
        SharedShoppingDetail(currentRemote,access,{invite=currentRemote.id},{removeSharedList=currentRemote},{renameSharedList=currentRemote})
    }else if(selected!=null){
        val l=selected!!
        ShoppingScreen(shopping.filter{it.listId==key(l)},history.filter{it.listId==key(l)},inventory,model,key(l),{if(uid=="local")online("compartir esta lista")else publish=l},removeList={removeList=l},renameList=if(l.id==legacy.id)null else ({renameList=l}),listName=l.name)
    }else{
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){Text("Tus listas",Modifier.weight(1f),style=MaterialTheme.typography.headlineMedium);FilledIconButton(onClick={create=true}){Icon(Icons.Outlined.Add,"Crear lista")}}
            if(local.isEmpty()&&shared.isEmpty())Text("Crea una lista para empezar.",color=MaterialTheme.colorScheme.onSurfaceVariant)
            local.filter{l->shared.none{it.role=="owner"&&it.sourceId==l.id}}.forEach{l->
                val count=shopping.count{it.listId==key(l)&&ShoppingLogic.needed(it,inventory.find{p->p.id==it.itemId})>0}
                CollectionTile(l.name,count.toString()+" pendientes",false,{selectedId=l.id}){Icon(Icons.Outlined.ShoppingBasket,null)}
            }
            shared.filter{it.role=="owner"}.forEach{s->CollectionTile(s.title,"Propia · en la nube",false,{remote=s.id}){Icon(Icons.Outlined.ShoppingBasket,null)}}
            OnlineCollections(access,uid)
            shared.filter{it.role!="owner"}.forEach{s->CollectionTile(s.title,roleLabel(s.role),true,{remote=s.id}){Icon(Icons.Outlined.ShoppingBasket,null)}}
        }
    }
    renameList?.let{list->CollectionNameDialog("Renombrar lista",{renameList=null},{model.save(list.copy(name=it))},list.name)}
    renameSharedList?.let{list->CollectionNameDialog("Renombrar lista",{renameSharedList=null},{name->
        access.work(refresh=false){it.update(list,name,list.body)}
    },list.title)}
    removeList?.let { list ->
        Confirm("¿Eliminar ${list.name}?", "Se eliminarán los productos y el historial de esta lista. El inventario y las recetas se conservan.", { removeList=null }) {
            model.delete(key(list), Kind.SHOPPING_LIST) { selectedId=null }
        }
    }
    removeSharedList?.let { list ->
        val privateCopy=local.find{it.id==list.sourceId}
        Confirm("¿Eliminar ${list.title}?", "Se eliminarán los productos y el historial compartidos para todos los participantes."+
            if(privateCopy!=null)" También se eliminará tu copia privada." else "", { removeSharedList=null }) {
            access.work(refresh=false,finished={failure->
                if(failure==null){
                    remote=null
                    if(privateCopy!=null&&model.scope.value==uid)model.delete(key(privateCopy),Kind.SHOPPING_LIST)
                }
            }) { it.archive(list) }
        }
    }
    if(create)CollectionNameDialog("Nueva lista",{create=false},{model.save(ShoppingList(name=it))})
    publish?.let{list->
        PublishCollection("Compartir esta lista","Se creará una lista colaborativa con los productos actuales. El historial y los enlaces al inventario permanecen privados.",
            access,{publish=null}){api->
            val sharedList=api.publishShopping(list,shopping.filter{it.listId==key(list)})
            selectedId=null;remote=sharedList.id;invite=sharedList.id
        }
    }
    invite?.let{id->shared.find{it.id==id}?.let{s->CollectionInvite(s,access){invite=null}}}
}

@Composable private fun SharedShoppingDetail(s:SharedSpace,access:CollectionAccess,invite:()->Unit,removeList:()->Unit,renameList:()->Unit){
    val shareContext=LocalContext.current
    val data=remember(s.id,s.version,s.body){decode<SharedShopping>(s.body)}
    val write=s.role in listOf("owner","editor","admin");val ctx=LocalContext.current
    var quick by remember(s.id){mutableStateOf("")};var scan by remember(s.id){mutableStateOf(false)};var editing by remember(s.id){mutableStateOf<Shopping?>(null)}
    var recipes by remember{mutableStateOf(false)};var shoppingAi by remember{mutableStateOf(false)};var menu by remember{mutableStateOf(false)};var historyOpen by rememberSaveable(s.id){mutableStateOf(false)}
    var selecting by remember(s.id){mutableStateOf(false)};var selectedIds by remember(s.id){mutableStateOf(emptySet<String>())};var confirmDelete by remember{mutableStateOf(false)}
    var search by rememberSaveable(s.id){mutableStateOf<String?>(null)}
    var paste by remember(s.id){mutableStateOf(false)}
    val pending=data.items.filter{it.pending};val filtered=pending.filter{matchesShopping(it.name,search)}
    val visibleIds=filtered.map{it.id}.toSet();val selected=selectedIds.intersect(visibleIds)
    fun clear(){selecting=false;selectedIds=emptySet()}
    fun select(id:String){selecting=true;selectedIds=if(id in selectedIds)selectedIds-id else selectedIds+id}
    SectionBack(selecting||search!=null||historyOpen,priority=10){
        when{
            selecting->clear()
            search!=null->search=null
            else->historyOpen=false
        }
    }
    fun update(next:SharedShopping){access.work(refresh=false){it.update(s,s.title,encode(next))}}
    fun buy(p:Shopping){val h=Purchase(shoppingId=p.id,name=p.name,quantity=p.quantity,unit=p.unit,routine=p.routine,icon=p.icon,quantitySpecified=p.quantitySpecified,referenceUrl=p.referenceUrl,referenceTitle=p.referenceTitle);update(data.copy(items=data.items.map{if(it.id==p.id)it.copy(pending=false)else it},history=(data.history+h).takeLast(100)))}
    Column(Modifier.fillMaxSize().padding(horizontal=16.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            Text(roleLabel(s.role)+" · "+pending.size+" pendientes",Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
            if(s.role=="owner")IconButton(onClick=invite){Icon(Icons.Outlined.Share,"Compartir")}
            Box{IconButton(onClick={menu=true}){Icon(Icons.Outlined.MoreVert,"Acciones")};DropdownMenu(menu,{menu=false}){DropdownMenuItem(text={Text("Enviar copia")},onClick={menu=false;shareText(shareContext,s.title,shoppingCopy(s.title,pending))});DropdownMenuItem(text={Text("Buscar productos")},onClick={menu=false;search=""});if(write)DropdownMenuItem(text={Text("Pegar varios productos")},onClick={menu=false;paste=true});if(write)DropdownMenuItem(text={Text("Seleccionar productos")},onClick={menu=false;historyOpen=false;selecting=true});if(write)DropdownMenuItem(text={Text("Añadir con detalles")},onClick={menu=false;editing=Shopping(name="",unit="",quantitySpecified=false)});if(s.role=="owner")DropdownMenuItem(text={Text("Renombrar lista")},enabled=!access.busy,onClick={menu=false;renameList()});if(s.role=="owner")DropdownMenuItem(text={Text("Eliminar lista",color=MaterialTheme.colorScheme.error)},enabled=!access.busy,onClick={menu=false;removeList()})}}
        }
        search?.let{ShoppingSearch(it,{value->search=value},{search=null;clear()})}
        if(search==null&&write&&!selecting&&!historyOpen)ShoppingInput(quick,{quick=it.take(500)},{update(data.copy(items=data.items+ShoppingText.parse(quick)));quick=""},{scan=true},!access.busy)
        if(search==null&&write&&!selecting&&!historyOpen)ShoppingAiActions({recipes=true},{shoppingAi=true},!access.busy)
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){FilterChip(!historyOpen,{historyOpen=false;clear()},label={Text("Lista")});FilterChip(historyOpen,{historyOpen=true;clear()},label={Text("Historial")})}
        if(access.busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(access.error.isNotBlank())Text(access.error,color=MaterialTheme.colorScheme.error)
        if(selecting)ShoppingSelection(selected.size,filtered.size,{selectedIds=if(selected==visibleIds)emptySet()else visibleIds},::clear,{confirmDelete=true})
        androidx.compose.foundation.lazy.LazyColumn(Modifier.weight(1f),contentPadding=PaddingValues(vertical=8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
            if(historyOpen){
                if(data.history.isEmpty())item{Text("Todavía no hay compras.")}
                data.history.asReversed().filter{matchesShopping(it.name,search)}.forEach{p->item(key=p.id){
                    Row(Modifier.fillMaxWidth().padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically){ProductGlyph(p.name,Modifier.size(24.dp));Column(Modifier.weight(1f).padding(horizontal=10.dp)){Text(p.name);Text(sessionDate(p.boughtAt).toString()+(if(p.undone)" · Anulada" else ""),style=MaterialTheme.typography.bodySmall)};if(write&&!p.undone)TextButton(enabled=!access.busy,onClick={val old=data.items.find{it.id==p.shoppingId};val next=if(old!=null)data.items.map{if(it.id==old.id)it.copy(pending=true)else it}else data.items+Shopping(name=p.name,quantity=p.quantity,unit=p.unit,quantitySpecified=p.quantitySpecified,icon=p.icon,referenceUrl=p.referenceUrl,referenceTitle=p.referenceTitle);update(data.copy(items=next,history=data.history.map{if(it.id==p.id)it.copy(undone=true)else it}))}){Text("Deshacer")}}
                }}
            }else{
                if(filtered.isEmpty())item{Text(if(!search.isNullOrBlank())"Sin coincidencias" else "Todo al día",style=MaterialTheme.typography.titleMedium)}
                filtered.groupBy{productType(it.name)}.toSortedMap(compareBy{productLabel(it)}).forEach{(type,items)->
                    item{Text(productLabel(type),style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(top=12.dp,bottom=4.dp))}
                    items.sortedBy{it.name.lowercase()}.forEach{p->item(key=p.id){ShoppingRow(p,if(p.quantitySpecified)(amountText(p.quantity)+" "+p.unit).trim()else "",selecting,p.id in selected,write&&!access.busy,buy=if(write)({buy(p)})else null,select={select(p.id)},edit={editing=p},remove={selectedIds=setOf(p.id);selecting=true;confirmDelete=true})}}
                }
            }
        }
    }
    if(confirmDelete)Confirm("Eliminar "+selected.size+" productos","No se registrarán como compras.",{confirmDelete=false},{update(data.copy(items=data.items.filterNot{it.id in selected}));clear()})
    if(shoppingAi)ShoppingAssistant(Cloud.auth(ctx)?.currentUser?.uid?:"local",pending,"",{shoppingAi=false},{update(data.copy(items=data.items+it))})
    if(recipes)RecipeSuggestions(Cloud.auth(ctx)?.currentUser?.uid?:"local",pending,"",{recipes=false},{update(data.copy(items=data.items+it))})
    if(paste)ShoppingPaste("",{paste=false},{update(data.copy(items=data.items+it));paste=false})
    if(scan)ShoppingScan("",{scan=false},{update(data.copy(items=data.items+it));scan=false})
    editing?.let{p->ShoppingEditor(p,emptyList(),{editing=null},{next->update(data.copy(items=if(data.items.any{it.id==p.id})data.items.map{if(it.id==p.id)next.copy(itemId="")else it}else data.items+next.copy(itemId="")));editing=null})}
}

private data class HouseFurnitureEntry(val key:String,val furniture:Furniture,val shared:SharedSpace?,val items:List<Item>)
private data class HouseCard(val key:String,val title:String,val local:Home?,val cloud:SharedSpace?,val children:List<SharedSpace>,val owned:Boolean)
@Composable fun HomesScreen(uid:String,homes:List<Home>,furniture:List<Furniture>,inventory:List<Item>,model:PlanidroidModel,lists:List<ShoppingList> = emptyList()){
    val access=collectionAccess(uid);val online=LocalOnlineAccess.current;val shareContext=LocalContext.current
    val legacy=Home(id="legacy-home",name="Mi hogar")
    val own=homes+if(furniture.any{it.homeId.isBlank()} )listOf(legacy)else emptyList()
    val houses=access.spaces.filter{it.kind=="house"}
    val remoteFurniture=access.spaces.filter{it.kind=="furniture"}
    val groups=buildList<HouseCard>{
        own.forEach{h->val cloud=houses.find{it.role=="owner"&&it.sourceId==h.id};add(HouseCard("local:"+h.id,cloud?.title?:h.name,h,cloud,remoteFurniture.filter{it.parentId==cloud?.id},true))}
        houses.filter{h->none{it.cloud?.id==h.id}}.forEach{h->add(HouseCard("cloud:"+h.id,h.title,null,h,remoteFurniture.filter{it.parentId==h.id},h.role=="owner"))}
        remoteFurniture.groupBy{it.parentId}.filterKeys{parent->none{it.cloud?.id==parent}}.forEach{(parent,children)->add(HouseCard("cloud:"+parent,children.first().homeName.ifBlank{"Hogar compartido"},null,null,children,false))}
    }
    var selected by rememberSaveable(uid){mutableStateOf<String?>(null)}
    var localId by rememberSaveable(uid){mutableStateOf<String?>(null)}
    var remote by rememberSaveable(uid){mutableStateOf<String?>(null)}
    var create by remember{mutableStateOf(false)}
    var createFurniture by remember{mutableStateOf(false)}
    var createLocalFurniture by remember{mutableStateOf(false)}
    var query by rememberSaveable(uid,selected){mutableStateOf("")}
    var publishHome by remember{mutableStateOf(false)}
    var renameHome by remember(uid){mutableStateOf<HouseCard?>(null)}
    var removeHome by remember(uid){mutableStateOf<Home?>(null)}
    var removeShared by remember(uid){mutableStateOf<SharedSpace?>(null)}
    var publishFurniture by remember{mutableStateOf<Furniture?>(null)}
    var invite by remember{mutableStateOf<String?>(null)}
    val current=groups.find{it.key==selected}
    val currentFurniture=remoteFurniture.find{it.id==remote}
    val localFurniture=if(current?.local!=null)furniture.filter{it.homeId==(if(current.local.id==legacy.id)"" else current.local.id)&&current.children.none{c->c.role=="owner"&&c.sourceId==it.id}}else emptyList()
    val currentLocal=localFurniture.find{it.id==localId}
    SectionBack(selected!=null||remote!=null||localId!=null,
        currentFurniture?.title?:currentLocal?.name?:current?.title){
        when{remote!=null->remote=null;localId!=null->localId=null;else->selected=null}
    }
    val privateLists=lists.filter{l->access.spaces.none{it.kind=="shopping_list"&&it.role=="owner"&&it.sourceId==l.id}}.let{available->
        if(access.spaces.any{it.kind=="shopping_list"&&it.role=="owner"&&it.sourceId=="legacy-shopping"})available.ifEmpty{listOf(ShoppingList(id="inventory-restock-list",name="Reposición"))}else available+ShoppingList(id="",name="Mi compra")
    }
    if(currentFurniture!=null)SharedFurnitureDetail(currentFurniture,access,{invite=currentFurniture.id},uid,model,privateLists,{removeShared=currentFurniture})
    else if(current!=null&&currentLocal!=null&&current.local!=null){
        key(currentLocal.id){InventoryScreen(listOf(currentLocal),inventory.filter{it.furnitureId==currentLocal.id},model,if(current.local.id==legacy.id)""else current.local.id,current.title,{localId=null},{f->if(uid=="local")online("compartir este mueble")else publishFurniture=f},privateLists,directId=currentLocal.id,moveTargets=localFurniture)}
    }else{
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
            if(current==null){
                Row(verticalAlignment=Alignment.CenterVertically){Text("Casas",Modifier.weight(1f),style=MaterialTheme.typography.headlineMedium);FilledIconButton(onClick={create=true}){Icon(Icons.Outlined.Add,"Crear hogar")}}
                groups.filter{it.owned}.forEach{h->CollectionTile(h.title,"Hogar propio",false,{selected=h.key}){Icon(Icons.Outlined.Home,null)}}
                if(groups.none{it.owned})Text("Crea un hogar para organizar tus muebles.")
                OnlineCollections(access,uid)
                groups.filterNot{it.owned}.forEach{h->CollectionTile(h.title,h.children.size.toString()+" muebles disponibles",true,{selected=h.key}){Icon(Icons.Outlined.Home,null)}}
            }else{
                val household=localFurniture.map{f->f to inventory.filter{it.furnitureId==f.id}}+
                    current.children.mapNotNull{entry->runCatching{decode<SharedFurniture>(entry.body)}.getOrNull()?.let{it.furniture to it.items}}
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text("Muebles",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
                    IconButton(onClick={shareText(shareContext,current.title,inventoryCopy(current.title,household))}){
                        Icon(Icons.Outlined.Share,"Enviar copia del hogar")
                    }
                    if(current.owned){
                        var actions by remember(current.key){mutableStateOf(false)}
                        Box {
                            IconButton(onClick={actions=true}){Icon(Icons.Outlined.MoreVert,"Opciones de la casa")}
                            DropdownMenu(actions,{actions=false}){
                                if(current.cloud!=null||current.local?.id?.let{it!=legacy.id}==true){
                                    DropdownMenuItem(text={Text("Renombrar casa")},enabled=!access.busy,onClick={actions=false;renameHome=current})
                                }
                                DropdownMenuItem(text={Text("Compartir")},onClick={
                                    actions=false
                                    if(uid=="local")online("compartir este hogar")else if(current.local!=null)publishHome=true else current.cloud?.let{invite=it.id}
                                })
                                DropdownMenuItem(text={Text("Eliminar casa",color=MaterialTheme.colorScheme.error)},
                                    enabled=!access.busy,onClick={
                                        actions=false
                                        val cloud=current.cloud
                                        if(cloud!=null)removeShared=cloud else removeHome=current.local
                                    })

                            }
                        }
                    }
                }
                if(!current.owned){
                    val detail=current.cloud?.role?.let(::roleLabel)?:"Solo los muebles que te han compartido"
                    Text(detail,style=MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(query,{query=it.take(160)},Modifier.fillMaxWidth(),singleLine=true,placeholder={Text("Buscar muebles o contenido")},leadingIcon={Icon(Icons.Outlined.Search,null)},shape=RoundedCornerShape(16.dp))
                ActionFlow {
                    if(current.local!=null)FilledTonalButton(onClick={createLocalFurniture=true}){Icon(Icons.Outlined.Add,null);Text(" Añadir mueble")}
                    if(current.cloud?.role=="owner")OutlinedButton(onClick={createFurniture=true},enabled=!access.busy){Icon(Icons.Outlined.Add,null);Text(if(current.local!=null)" Compartido" else " Añadir mueble")}
                }
                val tiles=localFurniture.map{f->HouseFurnitureEntry("local:"+f.id,f,null,inventory.filter{it.furnitureId==f.id})}+current.children.mapNotNull{s->runCatching{decode<SharedFurniture>(s.body)}.getOrNull()?.let{HouseFurnitureEntry("remote:"+s.id,it.furniture,s,it.items)}}
                val visible=tiles.filter{entry->query.isBlank()||listOf(entry.furniture.name,entry.furniture.room,entry.furniture.type.label).any{it.contains(query,true)}||entry.items.any{it.name.contains(query,true)}}
                if(visible.isEmpty())Text(if(query.isBlank())"Todavía no hay muebles disponibles." else "No hay coincidencias.",color=MaterialTheme.colorScheme.onSurfaceVariant)
                visible.groupBy{InventoryConsumption.fold(it.furniture.room.ifBlank{"Sin estancia"})}.toSortedMap().forEach{(_,entries)->
                    val room=entries.first().furniture.room.trim().ifBlank{"Sin estancia"}
                    Row(verticalAlignment=Alignment.CenterVertically){Icon(Icons.Outlined.MeetingRoom,null,tint=MaterialTheme.colorScheme.primary);Spacer(Modifier.width(8.dp));Text(room,Modifier.weight(1f),style=MaterialTheme.typography.titleLarge);Text(entries.size.toString(),style=MaterialTheme.typography.labelMedium)}
                    entries.sortedBy{it.furniture.name.lowercase()}.forEach{entry->
                        val m=entry.furniture;val shared=entry.shared
                        Surface(Modifier.fillMaxWidth().clickable{if(shared==null)localId=m.id else remote=shared.id},shape=RoundedCornerShape(16.dp),color=MaterialTheme.colorScheme.surface){
                            Row(Modifier.padding(14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                                if(shared==null&&m.photo.isNotBlank())LocalPhoto(m.photo,Modifier.size(54.dp))else FurnitureGlyph(m.type,Modifier.size(52.dp))
                                Column(Modifier.weight(1f)){Text(shared?.title?:m.name,style=MaterialTheme.typography.titleMedium);Text(m.type.label+" · "+entry.items.count{it.amount>0}+" productos",style=MaterialTheme.typography.bodySmall);if(shared!=null)Text(if(shared.role=="owner")"Propio · compartido"else roleLabel(shared.role),style=MaterialTheme.typography.labelSmall)}
                                Icon(Icons.Outlined.ChevronRight,null)
                            }
                        }
                    }
                }
                if(access.busy)LinearProgressIndicator(Modifier.fillMaxWidth())
                if(access.error.isNotBlank())Text(access.error,color=MaterialTheme.colorScheme.error)
            }
        }
    }
    renameHome?.let { house ->
        CollectionNameDialog("Renombrar casa",{renameHome=null},{name->
            val cloud=house.cloud
            if(cloud!=null)access.work(refresh=false){it.update(cloud,name,cloud.body)}
            else house.local?.let{model.save(it.copy(name=name))}
        },house.title)
    }
    removeHome?.let { home ->
        Confirm("¿Eliminar ${home.name}?", "Se eliminarán sus muebles y su contenido privado. Las versiones compartidas se conservan.", { removeHome=null }) {
            model.delete(if(home.id==legacy.id)"" else home.id,Kind.HOME) { selected=null }
        }
    }
    removeShared?.let { entry ->
        val house=entry.kind=="house"
        val privateId=if(house)own.find{it.id==entry.sourceId}?.let{if(it.id==legacy.id)"" else it.id}
            else furniture.find{it.id==entry.sourceId}?.id
        val kind=if(house)Kind.HOME else Kind.FURNITURE
        val consequence=if(house)"La casa y sus muebles dejarán de estar disponibles para todos los participantes."
            else "El mueble y su contenido dejarán de estar disponibles para todos los participantes."
        Confirm("¿Eliminar ${entry.title}?", consequence+if(privateId!=null)" También se eliminará tu copia privada." else "", { removeShared=null }) {
            access.work(refresh=false,finished={failure->
                if(failure==null){
                    if(house)selected=null else remote=null
                    if(privateId!=null&&model.scope.value==uid)model.delete(privateId,kind)
                }
            }) { it.archive(entry) }
        }
    }
    if(create)CollectionNameDialog("Nuevo hogar",{create=false},{model.save(Home(name=it))})
    if(createLocalFurniture&&current?.local!=null)FurnitureEditor(Furniture(name="",type=FurnitureType.OTHER,homeId=if(current.local.id==legacy.id)""else current.local.id),{createLocalFurniture=false},{f->model.save(f);createLocalFurniture=false})
    if(createFurniture&&current?.cloud!=null)FurnitureEditor(Furniture(name="",type=FurnitureType.OTHER,homeId=current.cloud.sourceId),{createFurniture=false},{f->access.work{it.addFurniture(requireNotNull(current.cloud),f)};createFurniture=false})
    if(publishHome&&current?.local!=null){
        val home=current.local
        PublishCollection("Compartir hogar","La persona invitada podrá ver los muebles publicados de este hogar y su contenido. Las fotos privadas se quedan en este dispositivo.",
            access,{publishHome=false}){api->
            val belonging=furniture.filter{it.homeId==if(home.id==legacy.id)"" else home.id}
            val sharedHome=api.publishHome(home,belonging,inventory)
            invite=sharedHome.id
        }
    }
    publishFurniture?.let{value->
        current?.local?.let{home->
            PublishCollection("Compartir solo "+value.name,"Se comparte este mueble y su contenido. La persona invitada verá el nombre del hogar.",
                access,{publishFurniture=null}){api->
                val sharedFurniture=api.publishFurniture(home,value,inventory)
                localId=null;remote=sharedFurniture.id;invite=sharedFurniture.id
            }
        }
    }
    invite?.let{id->access.spaces.find{it.id==id}?.let{s->CollectionInvite(s,access){invite=null}}}
}
@Composable private fun SharedFurnitureDetail(s:SharedSpace,access:CollectionAccess,invite:()->Unit,uid:String,model:PlanidroidModel,lists:List<ShoppingList>,removeFurniture:()->Unit){
    val shareContext=LocalContext.current
    val data=remember(s.id,s.version,s.body){decode<SharedFurniture>(s.body)}
    var inspect by remember(s.id){mutableStateOf(false)}
    val f=data.furniture;val write=s.role in listOf("owner","editor","admin")
    var consume by remember(s.id){mutableStateOf<Item?>(null)};var restock by remember(s.id){mutableStateOf<Pair<Item,Boolean>?>(null)}
    var layout by remember(s.id){mutableStateOf(false)}
    var editFurniture by remember(s.id){mutableStateOf(false)}
    var removeProduct by remember(s.id){mutableStateOf<Item?>(null)}
    var edit by remember(s.id){mutableStateOf<Item?>(null)}
    fun update(next:SharedFurniture){access.work(refresh=false){it.update(s,next.furniture.name,encode(next.copy(furniture=next.furniture.copy(photo=""),items=next.items.map{i->i.copy(photo="")})))}}
    Column(Modifier.fillMaxSize()){
        if(write){val exhausted=data.items.filter(InventoryConsumption::pending);if(exhausted.isNotEmpty())Box(Modifier.padding(horizontal=16.dp,vertical=8.dp)){RestockBanner(exhausted,{i,recipe->restock=i to recipe},{old->if(!access.busy)update(data.copy(items=data.items.map{if(it.id==old.id&&InventoryConsumption.pending(it))it.copy(restockAmount=0.0)else it}))},!access.busy)}}
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(start=16.dp,end=16.dp,top=12.dp,bottom=28.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){FurnitureGlyph(f.type,Modifier.size(50.dp));Column(Modifier.weight(1f).padding(start=8.dp)){Text(roleLabel(s.role),style=MaterialTheme.typography.bodyMedium)};if(write){
            var actions by remember(s.id){mutableStateOf(false)}
            Box{
                IconButton(onClick={actions=true}){Icon(Icons.Outlined.MoreVert,"Opciones del mueble")}
                DropdownMenu(actions,{actions=false}){
                    DropdownMenuItem(text={Text("Editar mueble")},enabled=!access.busy,onClick={actions=false;editFurniture=true})
                    DropdownMenuItem(text={Text("Organizar compartimentos")},enabled=!access.busy,onClick={actions=false;layout=true})
                    if(s.role=="owner")DropdownMenuItem(text={Text("Compartir")},onClick={actions=false;invite()})
                    if(s.role=="owner")DropdownMenuItem(text={Text("Eliminar mueble",color=MaterialTheme.colorScheme.error)},enabled=!access.busy,onClick={actions=false;removeFurniture()})
                }
            }
        }}
        ActionFlow {
            TextButton(onClick={shareText(shareContext,s.title,inventoryCopy(s.title,listOf(f to data.items)))}){Text("Enviar copia")}
            if(data.items.any(::usablePantryItem))TextButton(onClick={inspect=true}){Text("Ideas con Gemini")}
            if(write)FilledTonalIconButton(enabled=!access.busy,onClick={edit=Item(furnitureId=f.id,name="",compartment=f.compartments.firstOrNull()?:UnassignedCompartment)}){
                Icon(Icons.Outlined.Add,"Añadir contenido")
            }
        }
        val sections=furnitureSections(LayoutGrid.zones(f),data.items)
        if(sections.isEmpty())Text("El mueble está vacío.",color=MaterialTheme.colorScheme.onSurfaceVariant)
        sections.forEach{section->
            val add:(()->Unit)?=if(write&&!access.busy)({
                edit=Item(furnitureId=f.id,name="",compartment=section.name.ifBlank{UnassignedCompartment})
            })else null
            key(section.name){
                FurnitureCompartment(section,add){product->
                    Row(Modifier.fillMaxWidth().padding(vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
                        ProductGlyph(product.name,Modifier.size(32.dp),product.icon)
                        Column(Modifier.weight(1f).padding(horizontal=8.dp)){
                            Text(product.name,style=MaterialTheme.typography.titleSmall)
                            Text((amountText(product.amount)+" "+product.unit).trim(),style=MaterialTheme.typography.bodySmall)
                        }
                        if(write){
                            if(product.amount>0)IconButton(enabled=!access.busy,onClick={consume=product}){
                                Icon(Icons.Outlined.RemoveCircleOutline,"Consumir "+product.name)
                            }
                            var actions by remember(product.id){mutableStateOf(false)}
                            Box{
                                IconButton(enabled=!access.busy,onClick={actions=true}){Icon(Icons.Outlined.MoreVert,"Opciones de "+product.name)}
                                DropdownMenu(actions,{actions=false}){
                                    DropdownMenuItem(text={Text("Editar")},onClick={actions=false;edit=product})
                                    DropdownMenuItem(text={Text("Eliminar",color=MaterialTheme.colorScheme.error)},onClick={actions=false;removeProduct=product})
                                }
                            }
                        }
                    }
                }
            }
        }
        if(access.busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(access.error.isNotBlank())Text(access.error,color=MaterialTheme.colorScheme.error)
    }}
    consume?.let{old->ConsumeDialog(old,{consume=null},{n,done->access.work(refresh=false,finished=done){api->val latest=access.spaces.find{it.id==s.id}?:error("Mueble no disponible");val d=decode<SharedFurniture>(latest.body);val current=d.items.find{it.id==old.id}?:error("Producto no disponible");require(current.amount==old.amount&&current.unit==old.unit){"Las existencias han cambiado"};val next=InventoryConsumption.consume(current,n);api.update(latest,d.furniture.name,encode(d.copy(items=d.items.map{if(it.id==next.id)next else it})))}})}
    restock?.let{(old,recipe)->InventoryRestockDialog(uid,old,lists,{restock=null},{products,listId,done->model.restockItem(old,products,listId,false){failure->if(failure!=null)done(failure)else access.work(refresh=false,finished=done){api->val latest=access.spaces.find{it.id==s.id}?:error("Mueble no disponible");val d=decode<SharedFurniture>(latest.body);val next=d.items.map{if(it.id==old.id&&InventoryConsumption.pending(it)&&it.restockAmount==old.restockAmount)it.copy(restockAmount=0.0)else it};api.update(latest,d.furniture.name,encode(d.copy(items=next)))}}},shared=true,initialRecipeMode=recipe)}
    if(editFurniture)FurnitureEditor(f,{editFurniture=false},{value->update(data.copy(furniture=value));editFurniture=false},allowPhoto=false)
    removeProduct?.let{item->Confirm("¿Eliminar "+item.name+"?","Se quitará del inventario compartido.",{removeProduct=null}){
        update(data.copy(items=data.items.filterNot{it.id==item.id}))
    }}
    if(inspect)InventoryIdeas(uid,s.title,data.items){inspect=false}
    if(layout)LayoutEditor(f,data.items,{layout=false}){change,done->
        access.work(refresh=false,finished=done){api->
            val latest=access.spaces.find{it.id==s.id}?:error("Mueble no disponible")
            val current=decode<SharedFurniture>(latest.body)
            val furniture=change.furniture(current.furniture)
            api.update(latest,furniture.name,encode(current.copy(furniture=furniture,items=current.items.map(change::item))))
        }
    }
    edit?.let{i->ItemEditor(i,f,{edit=null},{v->update(data.copy(items=if(data.items.any{it.id==v.id})data.items.map{if(it.id==v.id)v.copy(restockAmount=if(v.amount>0)0.0 else v.restockAmount) else it}else data.items+v));edit=null})}
}
