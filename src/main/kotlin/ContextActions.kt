@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@file:Suppress("DEPRECATION")

import androidx.compose.foundation.layout.height
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.getSelectedText
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.unit.dp

private val macOS=System.getProperty("os.name").startsWith("Mac")
fun PointerEvent.isContextPress()=buttons.isSecondaryPressed ||
    (macOS && buttons.isPrimaryPressed && keyboardModifiers.isCtrlPressed)

class MenuActions(val close:()->Unit) {
    @Composable fun option(title:String,enabled:Boolean=true,run:()->Unit) {
        DropdownMenuItem({ close();run() },Modifier.height(27.dp),enabled=enabled) {
            label(title,if(enabled)ink else dim,12)
        }
    }

    @Composable fun copyName(d:Desk,value:String,title:String="Copier le nom") {
        val clipboard=LocalClipboardManager.current
        option(title) { d.copyToClipboard(clipboard,value,"Copié") }
    }
}

@Composable fun contextActions(enabled:Boolean=true,onOpen:()->Unit={},content:@Composable MenuActions.()->Unit):Modifier {
    var open by remember { mutableStateOf(false) }
    if(open && enabled) CursorDropdownMenu(true,{open=false}) {
        MenuActions { open=false }.content()
    }
    if(!enabled) return Modifier
    val openAction by rememberUpdatedState(onOpen)
    return Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while(true) {
                val event=awaitPointerEvent(PointerEventPass.Initial)
                if(event.type==PointerEventType.Press && event.isContextPress()) {
                    event.changes.forEach { it.consume() }
                    openAction()
                    open=true
                }
            }
        }
    }
}

@Composable fun relationActions(d:Desk,catalog:Catalog,obj:Item)=contextActions(!d.busy) {
    option("Afficher les données") { d.open(obj,catalog) }
    if(catalog.profile.sql) {
        option("Voir la structure") { d.showStructure(obj,catalog) }
        option("Ouvrir dans l’éditeur SQL") {
            d.overview(catalog)
            d.newSql(obj.query(catalog.profile))
        }
    }
    Divider(color=line)
    copyName(d,obj.name)
    if(obj.schema!=null) copyName(d,obj.toString(),"Copier le nom qualifié")
}

@Composable fun EditableText(text:String,secret:Boolean=false,readOnly:Boolean=false,
                             execute:(()->Unit)?=null,change:(String)->Unit,
                             content:@Composable (TextFieldValue,(TextFieldValue)->Unit,Modifier)->Unit) {
    var state by remember { mutableStateOf(TextFieldValue(text)) }
    val value=if(state.text==text) state else TextFieldValue(text)
    fun edit(next:TextFieldValue) {
        state=next
        if(next.text!=text) change(next.text)
    }
    val focus=remember { FocusRequester() }
    val clipboard=LocalClipboardManager.current
    var clipboardError by remember { mutableStateOf(false) }
    val menu=contextActions(onOpen={focus.requestFocus()}) {
        val selection=value.selection
        fun replace(input:String) {
            val insert=if(execute==null) input.replace(Regex("[\r\n]+")," ") else input
            edit(TextFieldValue(text.replaceRange(selection.min,selection.max,insert),
                TextRange(selection.min+insert.length)))
        }
        fun copySelection():Boolean=try {
            clipboard.setText(AnnotatedString(value.getSelectedText().text))
            true
        } catch(e:Exception) {
            clipboardError=true
            false
        }
        if(!secret) {
            option("Couper",!readOnly && !selection.collapsed) { if(copySelection()) replace("") }
            option("Copier",!selection.collapsed) { copySelection() }
        }
        option("Coller",!readOnly) {
            try { clipboard.getText()?.let { replace(it.text) } }
            catch(e:Exception) { clipboardError=true }
        }
        option("Tout sélectionner",text.isNotEmpty()) { edit(value.copy(selection=TextRange(0,text.length))) }
        if(execute!=null) {
            Divider(color=line)
            option("Exécuter",!readOnly && text.isNotBlank(),execute)
        }
    }
    content(value,::edit,menu.focusRequester(focus))
    if(clipboardError) AlertDialog(onDismissRequest={clipboardError=false},
        text={ Text("Presse-papiers indisponible. Réessayez dans un instant.") },
        confirmButton={ TextButton({clipboardError=false}) { Text("Fermer") } })
}
