package es.planidroid.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*

internal fun pushDestination(history:List<String>,destination:String):List<String>{
    val existing=history.indexOfLast{it==destination}
    return if(existing>=0)history.take(existing+1) else history+destination
}

internal fun dockDestination(home:String,destination:String):List<String> =
    if(destination==home)listOf(home) else listOf(home,destination)

internal fun popDestination(history:List<String>):List<String> =
    if(history.size>1)history.dropLast(1) else history

internal class SectionNavigation {
    private data class Entry(val priority:Int,val title:String?,val back:()->Unit)
    private val entries=mutableStateMapOf<Any,Entry>()
    val canGoBack:Boolean get()=entries.isNotEmpty()
    val title:String? get()=entries.values.filter{it.title!=null}.maxByOrNull{it.priority}?.title

    fun register(key:Any,priority:Int,title:String?,back:()->Unit){
        entries[key]=Entry(priority,title,back)
    }

    fun unregister(key:Any){entries.remove(key)}

    fun goBack():Boolean{
        val entry=entries.values.maxByOrNull{it.priority}?:return false
        entry.back()
        return true
    }
}

internal val LocalSectionNavigation=compositionLocalOf<SectionNavigation?>{null}

@Composable internal fun SectionBack(active:Boolean,title:String?=null,priority:Int=0,action:()->Unit){
    val sections=LocalSectionNavigation.current
    val key=remember{Any()}
    val latest by rememberUpdatedState(action)
    DisposableEffect(sections,key,active,title,priority){
        if(active)sections?.register(key,priority,title){latest()}
        onDispose{sections?.unregister(key)}
    }
    BackHandler(active&&sections==null){latest()}
}
