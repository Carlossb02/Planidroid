package es.planidroid.app.sync

import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

internal enum class GeminiRecovery { NONE, RETRY, ALTERNATE, DISCOVER, MORE_TOKENS, COMPATIBILITY, FORMAT }

internal data class GeminiHttpFailure(
    val message:String,
    val recovery:GeminiRecovery=GeminiRecovery.NONE,
    val waitMillis:Long?=null
)

internal fun geminiRetryDelay(retryAfter:String?,serverDelay:String?,now:Instant=Instant.now()):Long?{
    val header=retryAfter?.trim()
    val seconds=header?.toDoubleOrNull()?.takeIf{it.isFinite()&&it>=0}
        ?:header?.let{runCatching{ZonedDateTime.parse(it,DateTimeFormatter.RFC_1123_DATE_TIME).toInstant()}.getOrNull()}
            ?.let{((it.toEpochMilli()-now.toEpochMilli()).coerceAtLeast(0))/1000.0}
        ?:serverDelay?.takeIf{it.endsWith("s")}?.dropLast(1)?.toDoubleOrNull()?.takeIf{it.isFinite()&&it>=0}
    return seconds?.times(1000)?.toLong()
}

internal fun geminiHttpFailure(
    code:Int,retryAfter:String?,serverDelay:String?=null,errorReason:String?=null,now:Instant=Instant.now()
):GeminiHttpFailure {
    val wait=geminiRetryDelay(retryAfter,serverDelay,now)
    val shortWait=wait?.takeIf{it<=4_000}
    if(code in listOf(401,403)||errorReason in setOf("API_KEY_INVALID","API_KEY_SERVICE_BLOCKED",
            "API_KEY_HTTP_REFERRER_BLOCKED","API_KEY_IP_ADDRESS_BLOCKED","API_KEY_ANDROID_APP_BLOCKED")){
        return GeminiHttpFailure("Gemini denegó el acceso. Revisa la clave y los permisos en AI Studio.")
    }
    return when(code){
        400 -> GeminiHttpFailure("Gemini rechazó el formato de la solicitud. Prueba una petición más breve.",GeminiRecovery.COMPATIBILITY)
        404 -> GeminiHttpFailure("El modelo de Gemini no está disponible para tu proyecto.",GeminiRecovery.DISCOVER)
        429 -> GeminiHttpFailure("Gemini alcanzó el límite de tu proyecto. Comprueba la cuota en AI Studio o inténtalo más tarde.",
            if(shortWait==null)GeminiRecovery.NONE else GeminiRecovery.RETRY,shortWait)
        503 -> GeminiHttpFailure("Gemini está temporalmente saturado. Vuelve a intentarlo en unos minutos.",if(wait!=null&&shortWait==null)GeminiRecovery.NONE else GeminiRecovery.ALTERNATE,shortWait)
        408,500,502,504 -> GeminiHttpFailure("Gemini no respondió a tiempo. Vuelve a intentarlo en unos minutos.",
            if(wait!=null&&shortWait==null)GeminiRecovery.NONE else GeminiRecovery.RETRY,shortWait)
        else -> GeminiHttpFailure("Gemini no está disponible (HTTP "+code+").")
    }
}

/** Remembers a working alternative briefly, so each query does not retry a model that just failed. */
internal class GeminiModelPreference(private val clock:()->Long=android.os.SystemClock::elapsedRealtime){
    private val lock=Any()
    private var recent:Pair<String,Long>?=null
    fun preferred():String?=synchronized(lock){recent?.takeIf{clock()<it.second}?.first}
    fun success(model:String){synchronized(lock){recent=model to (clock()+10*60_000L)}}
    fun invalidate(){synchronized(lock){recent=null}}
}

internal fun geminiFlashModel(models:Iterable<String>,excluded:Set<String>):String?{
    val stable=Regex("""gemini-(\d+)\.(\d+)-flash(?:-lite)?""")
    return models.mapNotNull{name->
        val id=name.removePrefix("models/")
        val match=stable.matchEntire(id)
        if(match==null||id in excluded)null else Triple(id,match.groupValues[1].toIntOrNull()?:0,match.groupValues[2].toIntOrNull()?:0)
    }.sortedWith(compareByDescending<Triple<String,Int,Int>>{it.second}.thenByDescending{it.third}
        .thenByDescending{it.first.endsWith("-lite")}).firstOrNull()?.first
}
