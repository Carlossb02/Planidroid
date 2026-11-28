package es.planidroid.app.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import es.planidroid.app.domain.*
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val CalendarMime="text/calendar"

internal suspend fun calendarShareIntent(context:Context,event:CalendarDraft):Intent{
    val uri=withContext(Dispatchers.IO){
        val directory=File(context.cacheDir,"calendar-sharing")
        check(directory.isDirectory||directory.mkdirs()){"No se pudo preparar el archivo."}
        val cutoff=System.currentTimeMillis()-24*60*60*1000
        directory.listFiles()?.filter{it.isFile&&it.lastModified()<cutoff}?.forEach{it.delete()}
        val file=File.createTempFile("Evento-", ".ics",directory)
        file.writeBytes(CalendarExport.write(event))
        FileProvider.getUriForFile(context,context.packageName+".files",file)
    }
    return Intent(Intent.ACTION_SEND).apply{
        type=CalendarMime
        putExtra(Intent.EXTRA_STREAM,uri)
        clipData=ClipData.newUri(context.contentResolver,"Evento de calendario",uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}

internal suspend fun shareCalendarEvent(context:Context,event:CalendarDraft){
    context.startActivity(Intent.createChooser(calendarShareIntent(context,event),"Compartir evento"))
}

internal fun shareText(context:Context,title:String,body:String){
    val invite=Intent(Intent.ACTION_SEND).apply{
        type="text/plain"
        putExtra(Intent.EXTRA_SUBJECT,title)
        putExtra(Intent.EXTRA_TEXT,body)
    }
    context.startActivity(Intent.createChooser(invite,title))
}

internal fun shoppingCopy(title:String,items:List<Shopping>):String=buildString{
    appendLine(title)
    items.forEach{item->
        val quantity=if(item.quantitySpecified)(amountText(item.quantity)+" "+item.unit).trim() else ""
        appendLine("• "+item.name+if(quantity.isNotBlank())" · $quantity" else "")
    }
}

internal fun inventoryCopy(title:String,contents:List<Pair<Furniture,List<Item>>>):String=buildString{
    appendLine(title)
    contents.forEach{(furniture,items)->
        if(furniture.name!=title)appendLine(furniture.name)
        items.filter{it.amount>0}.groupBy{it.compartment}.forEach{(area,products)->
            appendLine(area.ifBlank{UnassignedCompartment})
            products.forEach{product->
                appendLine("• "+product.name+" · "+(amountText(product.amount)+" "+product.unit).trim())
            }
        }
    }
}
