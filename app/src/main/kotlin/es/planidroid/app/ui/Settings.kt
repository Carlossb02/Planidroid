package es.planidroid.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.planidroid.app.sync.*

@Composable private fun SettingsGroup(title:String,icon:ImageVector,content:@Composable ColumnScope.()->Unit){
    Surface(Modifier.fillMaxWidth(),shape=RoundedCornerShape(22.dp),color=MaterialTheme.colorScheme.surface){
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(9.dp)){
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)){
                Icon(icon,null,tint=MaterialTheme.colorScheme.primary,modifier=Modifier.size(20.dp))
                Text(title,style=MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
}

@Composable private fun SettingsAction(name:String,detail:String,icon:ImageVector,click:()->Unit){
    Row(Modifier.fillMaxWidth().heightIn(min=48.dp).clickable(onClick=click).padding(vertical=6.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
        Icon(icon,null,Modifier.size(21.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f)){
            Text(name,style=MaterialTheme.typography.titleSmall)
            if(detail.isNotBlank())Text(detail,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Default.ChevronRight,null,Modifier.size(20.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable private fun SettingSwitch(label:String,value:Boolean,change:(Boolean)->Unit){
    Row(Modifier.fillMaxWidth().heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(10.dp)){
        Text(label,Modifier.weight(1f))
        Switch(checked=value,onCheckedChange=change,modifier=Modifier.semantics{
            contentDescription=label
        })
    }
}

@Composable fun SettingsScreen(model:PlanidroidModel,uid:String,shared:()->Unit={},tools:()->Unit={}){
    val context=LocalContext.current
    val online=LocalOnlineAccess.current
    val busy by model.busy.collectAsStateWithLifecycle()
    val approval by model.approval.collectAsStateWithLifecycle()
    val gemini by remember(uid){ServiceHealth.observe(context,uid,"gemini")}.collectAsStateWithLifecycle(initialValue=false)
    val health by remember(uid){ServiceHealth.observe(context,uid,"firestore")}.collectAsStateWithLifecycle(initialValue=false)
    val sync by model.syncState.collectAsStateWithLifecycle()
    val pending by model.pendingCount.collectAsStateWithLifecycle()
    val theme by model.theme.collectAsStateWithLifecycle()
    val glass by model.glass.collectAsStateWithLifecycle()
    val preferences=LocalViewPreferences.current
    var logout by remember(uid){mutableStateOf(false)}
    var geminiOpen by remember(uid){mutableStateOf(false)}
    var keyConfigured by remember(uid){mutableStateOf(AiConfig.configured(context,uid))}
    var syncOpen by remember(uid){mutableStateOf(false)}
    var notificationsOpen by remember(uid){mutableStateOf(false)}

    Box(Modifier.fillMaxSize(),contentAlignment=Alignment.TopCenter){
        Column(Modifier.widthIn(max=760.dp).fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal=ScreenGutter,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
            SettingsGroup("Cuenta",Icons.Default.PersonOutline){
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                    ProfileAvatar(uid,onClick={})
                    Column(Modifier.weight(1f)){
                        Text(if(uid=="local")"Sin cuenta" else model.email(),style=MaterialTheme.typography.titleSmall)
                        if(uid!="local")Text(when(approval){true->"Conectada";false->"Pendiente de autorización";null->"Disponible sin conexión"},
                            color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
                    }
                }
                if(uid=="local")Button(enabled=!busy,onClick={online("conectar tu cuenta")}){Text("Iniciar sesión con Google")}
                else TextButton(onClick={logout=true}){Text("Cerrar sesión")}
            }
            SettingsGroup("Conexiones",Icons.Default.CloudQueue){
                SettingsAction("Gemini",when{gemini&&keyConfigured->"Última consulta correcta";keyConfigured->"Clave guardada";else->"Conectar clave personal"},
                    Icons.Default.AutoAwesome){geminiOpen=true}
                HorizontalDivider()
                SettingsAction("Sincronización",when{
                    pending>0->"$pending cambios pendientes"
                    approval==null->"Disponible sin conexión"
                    health->"Al día"
                    else->"Ver estado"
                },Icons.Default.Sync){if(uid=="local")online("sincronizar")else syncOpen=true}
            }
            SettingsGroup("Apariencia",Icons.Default.Palette){
                Choice("Tema",listOf("Sistema","Claro","Oscuro"),theme,{it}){model.setting(it,glass)}
                SettingSwitch("Tarjetas con más color",glass){model.setting(theme,it)}
                if(android.os.Build.VERSION.SDK_INT>=31)SettingSwitch("Colores del dispositivo",preferences.systemColors){
                    model.viewSetting(booleanPreferencesKey("system_colors"),it)
                }
            }
            SettingsGroup("Agenda y hogar",Icons.Default.EventAvailable){
                Choice("Vista inicial del calendario",listOf("Día","Semana","Mes","Agenda"),preferences.calendar,{it}){
                    model.viewSetting(stringPreferencesKey("calendar_view"),it)
                }
                SettingSwitch("Planificar de lunes a viernes",preferences.workdaysOnly){
                    model.viewSetting(booleanPreferencesKey("agenda_workdays_only"),it)
                }
                SettingSwitch("Reservar descansos por defecto",preferences.reserveBreaks){
                    model.viewSetting(booleanPreferencesKey("agenda_reserve_breaks"),it)
                }
                Choice("Aviso de caducidades",listOf(3,7,14,30),preferences.expiryDays,{"Próximos "+it+" días"}){
                    model.viewSetting(intPreferencesKey("inventory_expiry_days"),it)
                }
                SettingsAction("Avisos de Android","Recordatorios de tareas y sesiones",Icons.Default.NotificationsNone){notificationsOpen=true}
            }
            SettingsGroup("Datos y colaboración",Icons.Default.FolderOpen){
                SettingsAction("Compartido","Invitaciones y acceso",Icons.Default.PeopleOutline,click=shared)
                HorizontalDivider()
                SettingsAction("Herramientas","Copias, importaciones y recuperación",Icons.Default.Build,click=tools)
            }
            Spacer(Modifier.height(12.dp))
        }
    }
    if(notificationsOpen)AlertDialog(onDismissRequest={notificationsOpen=false},title={Text("Avisos")},text={
        Column(Modifier.verticalScroll(rememberScrollState())){NotificationSettings(model,uid)}
    },confirmButton={TextButton(onClick={notificationsOpen=false}){Text("Cerrar")}})
    if(geminiOpen)PersonalGeminiDialog(uid,{geminiOpen=false;keyConfigured=AiConfig.configured(context,uid)})
    if(syncOpen)AlertDialog(onDismissRequest={syncOpen=false},title={Text("Sincronización")},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text(sync)
            Button(enabled=!busy,onClick={model.sync()}){Text("Sincronizar ahora")}
            Text("Los cambios se envían al recuperar la conexión.",style=MaterialTheme.typography.bodySmall)
        }
    },confirmButton={TextButton(onClick={syncOpen=false}){Text("Cerrar")}})
    if(logout)Confirm("Cerrar sesión","Tus datos locales se conservan. La clave personal de Gemini se elimina de este dispositivo.",
        {logout=false},{model.logout()})
}
