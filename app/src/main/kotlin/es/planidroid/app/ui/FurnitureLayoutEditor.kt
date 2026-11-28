package es.planidroid.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import es.planidroid.app.domain.*

private data class CompartmentForm(val existing:Zone?)

@Composable internal fun LayoutEditor(
    furniture:Furniture,items:List<Item>,close:()->Unit,save:(FurnitureLayout,(String?)->Unit)->Unit
){
    var layout by remember(furniture.id){mutableStateOf(FurnitureLayout(LayoutGrid.zones(furniture)))}
    var door by remember(furniture.id){mutableStateOf(false)}
    var preview by remember{mutableStateOf(false)}
    var editing by remember{mutableStateOf<CompartmentForm?>(null)}
    var removing by remember{mutableStateOf<Zone?>(null)}
    var busy by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf<String?>(null)}
    val displayItems=items.map(layout::item)
    val counts=displayItems.groupingBy{it.compartment}.eachCount()
    val visible=layout.zones.filter{it.door==door}.sortedWith(compareBy({it.y},{it.x}))
    val dirty=layout!=FurnitureLayout(layout.original)
    fun dismiss(){if(!busy)close()}

    ScreenDialog(::dismiss,dockEnabled=!busy){
        Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){
            Box(Modifier.fillMaxSize().screenInsets(),contentAlignment=Alignment.TopCenter){
                Column(Modifier.widthIn(max=760.dp).fillMaxSize()){
                    AppHeader("Organizar mueble",if(busy)null else ::dismiss)
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(start=20.dp,end=20.dp,top=12.dp,bottom=32.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                            FurnitureGlyph(furniture.type,Modifier.size(48.dp))
                            Text(furniture.name,style=MaterialTheme.typography.headlineSmall)
                        }
                        ActionFlow {
                            FilterChip(!door,{door=false},label={Text("Interior")})
                            FilterChip(door,{door=true},label={Text("Puerta")})
                            TextButton(onClick={preview=!preview}){Text(if(preview)"Ocultar plano" else "Ver plano")}
                        }
                        if(preview&&visible.isNotEmpty())ZoneBoard(visible,displayItems,null){zone->editing=CompartmentForm(zone)}
                        if(visible.isEmpty())Text(
                            if(door)"La puerta no tiene compartimentos." else "El interior no tiene compartimentos.",
                            color=MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        visible.forEach{zone->key(zone.name){
                            CompartmentRow(zone,counts[zone.name]?:0,!busy,
                                edit={editing=CompartmentForm(zone)},remove={removing=zone})
                        }}
                        FilledTonalButton(enabled=!busy,onClick={editing=CompartmentForm(null)}){
                            Icon(Icons.Default.Add,null);Spacer(Modifier.width(8.dp));Text("Añadir compartimento")
                        }
                        error?.let{Text(it,color=MaterialTheme.colorScheme.error)}
                        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
                        Button(enabled=dirty&&!busy,modifier=Modifier.fillMaxWidth(),onClick={
                            busy=true;error=null
                            save(layout){failure->busy=false;error=failure;if(failure==null)close()}
                        }){Text("Guardar distribución")}
                    }
                }
            }
        }
    }

    editing?.let{form->
        CompartmentEditor(form.existing,door,layout.zones,{editing=null}){zone->
            layout=layout.replace(form.existing,zone)
            door=zone.door;editing=null;error=null
        }
    }
    removing?.let{zone->
        val count=counts[zone.name]?:0
        val options=listOf(UnassignedCompartment)+layout.zones.filterNot{it==zone}
            .map{it.name}.filterNot{it==UnassignedCompartment}
        var destination by remember(zone){mutableStateOf(UnassignedCompartment)}
        AlertDialog(onDismissRequest={removing=null},title={Text("Eliminar "+zone.name)},
            text={
                Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){
                    Text(if(count==0)"El compartimento se eliminará al guardar."
                        else if(count==1)"El producto se conservará en el destino que elijas."
                        else "Los "+count+" productos se conservarán en el destino que elijas.")
                    if(count>0&&options.size>1)Choice("Mover contenido a",options,destination,{it}){destination=it}
                    if(count>0&&options.size==1)Text("Destino: "+UnassignedCompartment)
                }
            },
            confirmButton={TextButton(onClick={layout=layout.remove(zone,destination);removing=null;error=null}){
                Text("Eliminar",color=MaterialTheme.colorScheme.error)
            }},
            dismissButton={TextButton(onClick={removing=null}){Text("Cancelar")}})
    }
}

@Composable private fun CompartmentRow(zone:Zone,count:Int,enabled:Boolean,edit:()->Unit,remove:()->Unit){
    val tint=when(zone.type){
        ZoneType.DRAWER->Lilac
        ZoneType.BASKET->Peach
        ZoneType.RACK->Mint
        else->Blue
    }
    val icon=when(zone.type){
        ZoneType.DRAWER->Icons.Default.Inbox
        ZoneType.BASKET->Icons.Default.ShoppingBasket
        ZoneType.RACK->Icons.Default.LocalDrink
        ZoneType.OPEN->Icons.Default.CropSquare
        ZoneType.SHELF->Icons.Default.ViewAgenda
    }
    Surface(shape=RoundedCornerShape(16.dp),modifier=Modifier.fillMaxWidth()){
        Row(Modifier.padding(start=12.dp,end=4.dp,top=6.dp,bottom=6.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Surface(shape=RoundedCornerShape(12.dp),color=soft(tint,.17f)){
                Icon(icon,null,Modifier.padding(9.dp).size(22.dp),tint=tint)
            }
            Column(Modifier.weight(1f)){
                Text(zone.name,style=MaterialTheme.typography.titleMedium)
                val contents=when(count){0->"Vacío";1->"1 producto";else->"$count productos"}
                Text(zone.type.label+" · "+contents,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(enabled=enabled,onClick=edit){Icon(Icons.Default.Edit,"Editar "+zone.name)}
            IconButton(enabled=enabled,onClick=remove){
                Icon(Icons.Default.DeleteOutline,"Eliminar "+zone.name,tint=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private enum class GridAction { MOVE, RESIZE }

@Composable private fun CompartmentEditor(existing:Zone?,initialDoor:Boolean,zones:List<Zone>,close:()->Unit,save:(Zone)->Unit){
    val peers=zones.filterNot{it==existing}
    var type by remember{mutableStateOf(existing?.type?:ZoneType.SHELF)}
    var name by remember{mutableStateOf(existing?.name.orEmpty())}
    var door by remember{mutableStateOf(existing?.door?:initialDoor)}
    var action by remember{mutableStateOf(GridAction.MOVE)}
    var placements by remember{mutableStateOf(emptyMap<Boolean,Zone>())}
    val label=name.trim().ifBlank{LayoutGrid.defaultName(type,peers)}
    val validName=peers.none{it.name.equals(label,true)}&&(label==existing?.name||!label.equals(UnassignedCompartment,true))
    val current=existing?.takeIf{it.door==door}?.copy(name=label,type=type)
    val automatic=if(current!=null&&LayoutGrid.fits(current,peers))current else{
        val preferredWidth=existing?.w?:if(type==ZoneType.BASKET)2 else LayoutGrid.WIDTH
        val preferredHeight=existing?.h?:if(type==ZoneType.DRAWER)2 else 1
        LayoutGrid.place(label,type,door,peers,preferredWidth,preferredHeight)
            ?:LayoutGrid.place(label,type,door,peers,1,1)
    }
    val candidate=placements[door]?.copy(name=label,type=type)?:automatic
    val fits=candidate!=null&&LayoutGrid.fits(candidate,peers)

    ScreenDialog(close){
        Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){
            Box(Modifier.fillMaxSize().screenInsets(),contentAlignment=Alignment.TopCenter){
                Column(Modifier.widthIn(max=680.dp).fillMaxSize()){
                    AppHeader(if(existing==null)"Nuevo compartimento" else "Editar compartimento",close)
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(start=20.dp,end=20.dp,top=12.dp,bottom=24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                        OutlinedTextField(name,{name=it.take(80)},Modifier.fillMaxWidth(),label={Text("Nombre")},
                            placeholder={Text(LayoutGrid.defaultName(type,peers))},singleLine=true,isError=!validName,
                            supportingText=if(validName)null else ({Text("Elige un nombre distinto.")}))
                        Choice("Tipo",ZoneType.entries,type,{it.label}){type=it}
                        ActionFlow{
                            FilterChip(!door,{door=false},label={Text("Interior")})
                            FilterChip(door,{door=true},label={Text("Puerta")})
                        }
                        Text("Posición y tamaño",style=MaterialTheme.typography.titleLarge)
                        ActionFlow{
                            FilterChip(action==GridAction.MOVE,{action=GridAction.MOVE},label={Text("Mover")})
                            FilterChip(action==GridAction.RESIZE,{action=GridAction.RESIZE},label={Text("Cambiar tamaño")})
                            if(door in placements)TextButton(onClick={placements=placements-door}){Text("Restablecer")}
                        }
                        Text(when{
                            candidate==null->"No queda espacio en esta zona."
                            action==GridAction.MOVE->"Toca dónde empieza el compartimento."
                            else->"Toca la esquina inferior derecha para ajustar el tamaño."
                        },color=if(candidate==null)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                        if(candidate!=null){
                            Text("Tamaño: "+candidate.w+" × "+candidate.h+" celdas",style=MaterialTheme.typography.labelMedium)
                        }
                        PlacementGrid(candidate,peers.filter{it.door==door},action){zone->placements=placements+(door to zone)}
                        Button(enabled=validName&&fits,modifier=Modifier.fillMaxWidth(),onClick={candidate?.let(save)}){
                            Text(if(existing==null)"Añadir compartimento" else "Aplicar")
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun PlacementGrid(active:Zone?,occupied:List<Zone>,action:GridAction,change:(Zone)->Unit){
    val scheme=MaterialTheme.colorScheme
    fun Zone.covers(x:Int,y:Int)=x in this.x until this.x+w&&y in this.y until this.y+h

    Surface(Modifier.fillMaxWidth(),shape=RoundedCornerShape(18.dp),color=scheme.surface,
        border=BorderStroke(1.dp,scheme.outlineVariant)){
        Column(Modifier.padding(8.dp),verticalArrangement=Arrangement.spacedBy(3.dp)){
            repeat(LayoutGrid.HEIGHT){y->
                Row(horizontalArrangement=Arrangement.spacedBy(3.dp)){
                    repeat(LayoutGrid.WIDTH){x->
                        val next=active?.let{
                            if(action==GridAction.MOVE)it.copy(x=x,y=y) else it.copy(w=x-it.x+1,h=y-it.y+1)
                        }
                        val available=next!=null&&LayoutGrid.fits(next,occupied)
                        val selected=active?.covers(x,y)==true
                        val currentCorner=active!=null&&when(action){
                            GridAction.MOVE->x==active.x&&y==active.y
                            GridAction.RESIZE->x==active.x+active.w-1&&y==active.y+active.h-1
                        }
                        val neighbour=occupied.firstOrNull{it.covers(x,y)}
                        val color=when{
                            selected->scheme.primaryContainer
                            neighbour!=null->scheme.surfaceVariant
                            else->scheme.surfaceContainerLow
                        }
                        val shape=RoundedCornerShape(6.dp)
                        Surface(Modifier.weight(1f).height(38.dp).clip(shape).selectable(
                            selected=currentCorner,enabled=available,role=Role.Button,
                            onClick={next?.let(change)}
                        ).semantics{
                            contentDescription=if(neighbour==null)"Fila "+(y+1)+", columna "+(x+1)
                                else "Fila "+(y+1)+", columna "+(x+1)+", ocupada por "+neighbour.name
                        },shape=shape,color=color,
                            border=BorderStroke(if(currentCorner)2.dp else 1.dp,
                                if(currentCorner)scheme.primary else scheme.outlineVariant)){
                            Box(Modifier.padding(horizontal=4.dp),contentAlignment=Alignment.Center){
                                if(currentCorner)Icon(
                                    if(action==GridAction.MOVE)Icons.Default.OpenWith else Icons.Default.CropFree,
                                    null,Modifier.size(19.dp),tint=scheme.onPrimaryContainer
                                )
                                else if(neighbour!=null&&neighbour.x==x&&neighbour.y==y){
                                    Text(neighbour.name,maxLines=1,overflow=TextOverflow.Ellipsis,
                                        style=MaterialTheme.typography.labelSmall,color=scheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
