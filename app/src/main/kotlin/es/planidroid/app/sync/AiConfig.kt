package es.planidroid.app.sync
import android.content.Context
import es.planidroid.app.domain.*
object AiConfig {
    private var modelOwner=""
    private var preference=GeminiModelPreference()

    @Synchronized private fun modelsFor(uid:String):GeminiModelPreference{
        if(modelOwner!=uid){modelOwner=uid;preference=GeminiModelPreference()}
        return preference
    }

    @Synchronized internal fun resetModels(uid:String){
        if(modelOwner==uid)preference=GeminiModelPreference()
    }

    internal suspend fun checkKey(ctx:Context,uid:String,secret:String){
        require(Cloud.auth(ctx)?.currentUser?.uid==uid){"Inicia sesión con Google."}
        require(secret.length in 20..512&&secret.none{it.isWhitespace()||it.isISOControl()}){"Clave API no válida."}
        GeminiGateway({Cloud.requireApproval(ctx,uid);secret}).answerWithUserContext("Responde OK.",emptyList())
    }
    fun configured(ctx:Context,uid:String)=PersonalGeminiKey.configured(ctx,uid)
    fun provider(ctx:Context,uid:String):GeminiGateway {
        require(uid!="local"&&Cloud.auth(ctx)?.currentUser?.uid==uid){"Inicia sesión con Google"}
        check(configured(ctx,uid)){"Conecta tu clave personal de Gemini en Ajustes. Puedes seguir sin IA."}
        return GeminiGateway({
            check(Cloud.auth(ctx)?.currentUser?.uid==uid){"La cuenta ha cambiado"}
            Cloud.requireApproval(ctx,uid)
            PersonalGeminiKey.load(ctx,uid)
        },{ok->ServiceHealth.mark(ctx,uid,"gemini",ok)},modelsFor(uid))
    }
}
