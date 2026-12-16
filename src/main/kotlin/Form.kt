import kotlinx.coroutines.*
import androidx.compose.runtime.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import androidx.compose.ui.platform.LocalClipboardManager
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

@Composable private fun Input(title:String,v:String,mod:Modifier=Modifier,secret:Boolean=false,change:(String)->Unit) {
    Column(mod) {
        label(title,muted,12,bold);gap(5)
        field(v,"",Modifier.fillMaxWidth(),secret=secret,change=change)
    }
}
@Composable fun ConnectionEngine(current:Engine,existing:Boolean,busy:Boolean,select:(Engine)->Unit) {
    if(existing) {
        label("Moteur · "+current.name,muted,13)
        return
    }
    Row(horizontalArrangement=Arrangement.spacedBy(5.dp)) {
        Engine.entries.forEach { engine ->
            val on=current==engine
            label(engine.name,if(on)accent else muted,12,bold,
                Modifier.clip(round).background(if(on)highlight else soft)
                    .clickable(!busy && !on) { select(engine) }
                    .padding(10.dp))
        }
    }
}

@Composable fun ConnectionForm(d:Desk,initial:Profile) {
    var p by remember { mutableStateOf(initial) }
    var pass by remember { mutableStateOf("") }
    var sshPage by remember { mutableStateOf(false) }
    var sshSecret by remember { mutableStateOf("") }
    val ssh=p.tunnel
    var tested by remember(p,pass,sshSecret) { mutableStateOf(false) }
    var available by remember(p,pass,sshSecret) { mutableStateOf<List<String>?>(null) }
    val existing=initial in d.saved
    fun close() { if(!d.busy) { d.form=null; d.error="" } }
    DialogWindow(onCloseRequest={close()},title="dbInsight",state=rememberDialogState(width=570.dp,height=690.dp)) {
        Column(Modifier.fillMaxSize().background(canvasColor).padding(24.dp)) {
            label(if(existing)"Modifier la connexion · ${initial.name}" else "Nouvelle connexion",ink,18,bold)
            gap(18)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                ConnectionEngine(p.engine,existing,d.busy) { engine ->
                    sshPage=false;sshSecret="";pass=""
                    p=Profile(id=p.id,name=p.name,engine=engine,db=when(engine) {
                        Engine.Redis -> "0"
                        Engine.PostgreSQL -> "postgres"
                        else -> ""
                    })
                }
                gap(if(existing)6 else 16)
                if(p.engine!=Engine.SQLite) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        TextButton({sshPage=false}) { label("Base de données",if(!sshPage)accent else muted,13,bold) }
                        TextButton({sshPage=true}) {
                            glyph(ic.Lock,if(sshPage)accent else muted);gap(5)
                            label(if(ssh.enabled)"Tunnel SSH  •  Activé" else "Tunnel SSH",if(sshPage)accent else muted,13,bold)
                        }
                    }
                    Divider(color=line);gap(10)
                }
                if(sshPage) {
                    fun update(t:Tunnel) { p=p.copy(tunnel=t) }
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Checkbox(ssh.enabled,{update(ssh.copy(enabled=it))},enabled=!p.srv,colors=CheckboxDefaults.colors(checkedColor=accent))
                        label("Utiliser un tunnel SSH",ink,13,bold)
                    }
                    Text(if(p.srv)"Désactivez DNS SRV pour utiliser une adresse fixe." else
                        "Destination depuis le serveur SSH  ·  ${p.host}:${p.port}",fontSize=12.sp,color=muted)
                    if(ssh.enabled) {
                        gap(10)
                        Row {
                            Input("Serveur SSH",ssh.host,Modifier.weight(3f)) { update(ssh.copy(host=it.trim())) }
                            gap()
                            Input("Port",ssh.port,Modifier.weight(1f)) { update(ssh.copy(port=it)) }
                        }
                        gap(10)
                        Input("Utilisateur SSH",ssh.user) { update(ssh.copy(user=it)) }
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            listOf(true,false).forEach { key ->
                                RadioButton(ssh.useKey==key,{sshSecret="";update(ssh.copy(useKey=key))},colors=RadioButtonDefaults.colors(selectedColor=accent))
                                label(if(key)"Clé privée" else "Mot de passe")
                            }
                        }
                        if(ssh.useKey) {
                            Row(verticalAlignment=Alignment.Bottom) {
                                Input("Clé privée  ·  chemin local",ssh.key,Modifier.weight(1f)) { update(ssh.copy(key=it)) }
                                gap()
                                action("Choisir",ic.FolderOpen) {
                                    chooseFile(title="Clé privée SSH")?.let { update(ssh.copy(key=it.absolutePath)) }
                                }
                            }
                            gap(10)
                        }
                        Input(if(ssh.useKey)"Phrase secrète (facultative)" else "Mot de passe SSH",sshSecret,secret=true) {sshSecret=it}
                        gap(10)
                        Input("Empreinte SHA256 du serveur  ·  vide pour utiliser ~/.ssh/known_hosts",ssh.fingerprint) {update(ssh.copy(fingerprint=it.trim()))}
                    }
                } else {
                Input("Nom de la connexion",p.name) { p=p.copy(name=it) }
                gap(12)
                if(p.engine==Engine.SQLite) {
                    action("Choisir un fichier SQLite",ic.FolderOpen) {
                        chooseFile()?.let { p=p.copy(db=it.absolutePath,name=p.name.ifBlank { it.nameWithoutExtension }) }
                    }
                    gap()
                    Text(p.db,fontSize=12.sp,color=muted)
                } else {
                    val mongo=p.engine==Engine.MongoDB
                    Row {
                        Input(if(ssh.enabled)"Hôte vu depuis le serveur SSH" else "Hôte",p.host,Modifier.weight(3f)) { p=p.copy(host=it) }
                        if(!p.srv) { gap(12);Input("Port",p.port,Modifier.weight(1f)) { p=p.copy(port=it) } }
                    }
                    gap(12)
                    Row {
                        Input(if(p.engine==Engine.Redis)"Index Redis" else "Base de données",p.db,Modifier.weight(1f)) { p=p.copy(db=it) }
                        if(p.engine!=Engine.Redis) {
                            gap(6)
                            Box(Modifier.align(Alignment.Bottom)) {
                                action("Lister",ic.ExpandMore,enabled=!d.busy) {
                                    val db=Database(p.copy(name=p.name.ifBlank { "Test" }),pass,sshSecret)
                                    d.work {
                                        val result=withContext(Dispatchers.IO) { db.databases() }
                                        require(result.isNotEmpty()) { "Aucune base visible avec ce compte." }
                                        available=result
                                    }
                                }
                                DropdownMenu(available!=null,{available=null},Modifier.heightIn(max=300.dp)) {
                                    available.orEmpty().forEach { name ->
                                        DropdownMenuItem({p=p.copy(db=name);available=null}) { Text(name) }
                                    }
                                }
                            }
                        }
                        if(mongo) { gap(12);Input("Base d’authentification",p.admin,Modifier.weight(1f)) { p=p.copy(admin=it) } }
                    }
                    gap(12)
                    Row {
                        Input("Utilisateur",p.user,Modifier.weight(1f)) { p=p.copy(user=it) }
                        gap(12)
                        if(p.container.isNotEmpty()) Input("Conteneur Docker local",p.container,Modifier.weight(1f)) { p=p.copy(container=it.trim()) }
                        else Input("Mot de passe",pass,Modifier.weight(1f),true) { pass=it }
                    }
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Checkbox(p.tls||p.srv,{ p=p.copy(tls=it) },enabled=!p.srv,colors=CheckboxDefaults.colors(checkedColor=accent))
                        label("TLS")
                        if(mongo) {
                            gap();Checkbox(p.srv,enabled=!ssh.enabled,onCheckedChange={p=p.copy(srv=it)},colors=CheckboxDefaults.colors(checkedColor=accent))
                            label("DNS SRV (Atlas)")
                        }
                    }
                    if(p.container.isNotEmpty()) label("Le mot de passe vient de Docker. Videz le nom du conteneur pour le saisir.",muted,12)
                    else label("Le mot de passe reste en mémoire pendant la connexion.",muted,12)
                    if(p.local && p.engine in listOf(Engine.PostgreSQL,Engine.Redis)) {
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Checkbox(p.quickOpen,{ p=p.copy(quickOpen=it,startup=it && p.startup) })
                            label("Ouvrir en un clic")
                            if(p.quickOpen) {
                                Checkbox(p.startup,{ p=p.copy(startup=it) })
                                label("À l’ouverture de dbInsight")
                            }
                        }
                    }
                }
                }
            }
            if(existing && initial.id in d.servers)
                label("Les deux options d’enregistrement ferment les onglets de cette connexion.",muted,12)
            if(d.error.isNotBlank()) ErrorBox(d)
            if(tested && d.error.isBlank()) label("Connexion réussie",Color(0xff63dbad),13,bold)
            if(d.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            ConnectionActions(existing,!d.busy,
                cancel=::close,
                test={
                    val db=Database(p.copy(name=p.name.ifBlank { "Test" }),pass,sshSecret)
                    d.work {
                        tested=false
                        withContext(Dispatchers.IO) { db.catalog() }
                        tested=true
                    }
                },
                save={ d.saveProfile(p) },
                connect={ d.connect(Database(p,pass,sshSecret),true) })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun ConnectionActions(existing:Boolean,enabled:Boolean,cancel:()->Unit,
                                  test:()->Unit,save:()->Unit,connect:()->Unit) {
    Column(Modifier.fillMaxWidth().padding(top=14.dp)) {
        Divider(color=line)
        FlowRow(Modifier.fillMaxWidth().padding(top=14.dp),
            horizontalArrangement=Arrangement.spacedBy(12.dp,Alignment.End),
            verticalArrangement=Arrangement.spacedBy(10.dp)) {
            FormButton("Annuler",enabled,click=cancel)
            FormButton("Tester",enabled,ic.NetworkCheck,click=test)
            if(existing) FormButton("Enregistrer",enabled,ic.Save,click=save)
            FormButton("Enregistrer et se connecter",enabled,ic.East,primary=true,click=connect)
        }
    }
}

@Composable private fun FormButton(title:String,enabled:Boolean,icon:ImageVector?=null,
                                   primary:Boolean=false,click:()->Unit) {
    Button(onClick=click,enabled=enabled,modifier=Modifier.height(34.dp),
        shape=RoundedCornerShape(6.dp),elevation=null,
        colors=ButtonDefaults.buttonColors(
            backgroundColor=if(primary)accent else soft,
            contentColor=if(primary)canvasColor else ink,
            disabledBackgroundColor=soft,disabledContentColor=dim),
        border=if(primary) null else BorderStroke(1.dp,line),
        contentPadding=PaddingValues(horizontal=10.dp)) {
        if(icon!=null) {
            glyph(icon,LocalContentColor.current,16)
            gap(6)
        }
        Text(title,fontSize=12.sp,fontWeight=bold,letterSpacing=0.sp,maxLines=1)
    }
}
