package es.planidroid.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import es.planidroid.app.sync.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable fun PersonalGeminiDialog(uid:String,close:()->Unit){
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var configured by remember(uid){mutableStateOf(AiConfig.configured(context,uid))}
    var secret by remember(uid){mutableStateOf("")}
    var visible by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    var notice by remember{mutableStateOf("")}
    var failure by remember{mutableStateOf("")}
    var remove by remember{mutableStateOf(false)}
    var details by remember{mutableStateOf(false)}

    fun store(test:Boolean){
        val candidate=secret.trim()
        if(candidate.isBlank()||busy)return
        busy=true;notice="";failure=""
        scope.launch{
            try{
                if(test)AiConfig.checkKey(context,uid,candidate)
                PersonalGeminiKey.save(context,uid,candidate)
                if(test)ServiceHealth.mark(context,uid,"gemini",true)
                configured=true;secret="";visible=false
                notice=if(test)"Gemini respondió y la clave quedó guardada." else "Clave guardada. Puedes comprobarla cuando tengas conexión."
            }catch(e:CancellationException){throw e}
            catch(e:Exception){failure=e.localizedMessage?:"No se pudo guardar la clave."}
            finally{busy=false}
        }
    }

    AlertDialog(onDismissRequest={if(!busy)close()},icon={Icon(Icons.Default.AutoAwesome,null)},title={Text("Conectar Gemini")},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Text(if(configured)"Hay una clave guardada en este dispositivo." else "Introduce una clave de tu proyecto de Google AI Studio.")
            OutlinedTextField(secret,{secret=it.take(512);failure="";notice=""},label={Text(if(configured)"Nueva clave API" else "Clave API")},
                singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),
                visualTransformation=if(visible)VisualTransformation.None else PasswordVisualTransformation(),
                modifier=Modifier.fillMaxWidth(),enabled=!busy,trailingIcon={
                    IconButton(onClick={visible=!visible}){
                        Icon(if(visible)Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            if(visible)"Ocultar clave" else "Mostrar clave")
                    }
                })
            if(secret.isNotBlank())TextButton(enabled=!busy,onClick={store(false)}){Text("Guardar sin comprobar")}
            if(secret.isBlank()&&configured)ActionFlow{
                OutlinedButton(enabled=!busy,onClick={
                    busy=true;notice="";failure=""
                    scope.launch{
                        try{
                            AiConfig.provider(context,uid).answerWithUserContext("Responde OK.",emptyList())
                            notice="Gemini respondió correctamente."
                        }catch(e:CancellationException){throw e}
                        catch(e:Exception){failure=e.localizedMessage?:"No se pudo comprobar Gemini."}
                        finally{busy=false}
                    }
                }){Text("Comprobar clave guardada")}
                TextButton(enabled=!busy,onClick={remove=true}){Text("Eliminar clave")}
            }
            TextButton(onClick={
                runCatching{context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://aistudio.google.com/api-keys")))}
                    .onFailure{failure="Abre aistudio.google.com/api-keys en tu navegador."}
            }){Text("Obtener clave en AI Studio")}
            TextButton(onClick={details=!details}){Text(if(details)"Ocultar privacidad y cuota" else "Privacidad y cuota")}
            if(details){
                Text("La clave se cifra en este dispositivo. Tus consultas van directamente a Google y consumen la cuota de tu proyecto.",
                    style=MaterialTheme.typography.bodySmall)
                Text("Usa Gemini solo si cumples las condiciones de Google. En Europa, utiliza un proyecto elegible para servicios de pago.",
                    style=MaterialTheme.typography.bodySmall)
            }
            if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
            if(notice.isNotBlank())Text(notice,color=MaterialTheme.colorScheme.primary)
            if(failure.isNotBlank())Text(failure,color=MaterialTheme.colorScheme.error)
        }
    },confirmButton={
        if(secret.isNotBlank())Button(enabled=!busy,onClick={store(true)}){Text("Comprobar y guardar")}
        else TextButton(enabled=!busy,onClick=close){Text("Cerrar")}
    },dismissButton={
        if(secret.isNotBlank())TextButton(enabled=!busy,onClick=close){Text("Cancelar")}
    })
    if(remove)Confirm("Eliminar clave de Gemini","Podrás conectar otra clave desde Ajustes.",
        {remove=false},{
            runCatching{PersonalGeminiKey.remove(context,uid)}
                .onSuccess{configured=false;secret="";visible=false;notice="Clave eliminada.";failure=""}
                .onFailure{failure="No se pudo eliminar la clave."}
        })
}
