import androidx.compose.material.icons.Icons
import androidx.compose.runtime.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

// Keep the full prefix, including its delimiter. "job:" must not match "jobs:".
class KeyFolder(val name:String="",val path:String="") {
    var count=0
        private set
    private val children=sortedMapOf<String,KeyFolder>()
    val folders get()=children.values
    fun accepts(key:String)=key.startsWith(path)

    companion object {
        fun build(keys:List<String>,separator:Char):KeyFolder {
            val root=KeyFolder()
            for(key in keys) {
                var node=root
                node.count++
                var offset=0
                // A long or malformed key must not generate an unbounded navigation tree.
                for(depth in 0 until 16) {
                    val end=key.indexOf(separator,offset)
                    if(end<0 || end>1024) break
                    val part=key.substring(offset,end)
                    node=node.children.getOrPut(part) { KeyFolder(part.ifEmpty { "(vide)" },key.take(end+1)) }
                    node.count++
                    offset=end+1
                }
            }
            fun compact(node:KeyFolder) {
                // Leave one-off suffixes (UUIDs, timestamps, etc.) as keys in the grid.
                if(node!==root) {
                    val many=node.children.size>24
                    node.children.values.removeAll {
                        it.count==1 && (many || it.name.length>28 || it.name.toLongOrNull()!=null || it.name=="(vide)")
                    }
                }
                node.folders.forEach(::compact)
            }
            compact(root)
            return root
        }
    }
}

data class RedisView(val grouped:Boolean=true,val separator:Char=':') {
    companion object {
        const val separators=":/.|-_"
        fun read(file:java.io.File):RedisView {
            val text=runCatching { file.readText() }.getOrNull() ?: return RedisView()
            return RedisView(!text.startsWith("list "),text.lastOrNull()?.takeIf { it in separators } ?: ':')
        }
    }
    fun write(file:java.io.File) {
        file.parentFile.mkdirs()
        file.writeText((if(grouped)"folders " else "list ")+separator)
    }
}

class RedisFolders(view:RedisView=RedisView()) {
    var separator by mutableStateOf(view.separator)
        private set
    var grouped by mutableStateOf(view.grouped)
    var root by mutableStateOf<KeyFolder?>(null)
        private set
    var trail by mutableStateOf<List<KeyFolder>>(emptyList())
        private set
    val current get()=trail.lastOrNull() ?: root
    val expanded=mutableStateMapOf<String,Boolean>()
    private var pattern=""
    private var keys=emptyList<String>()

    fun update(statement:String,grid:Grid) {
        val scan=statement.trim().startsWith("SCAN ",true)
        val keep=scan && statement==pattern
        pattern=statement
        keys=if(scan) grid.rows.mapNotNull { it.firstOrNull() } else emptyList()
        root=if(scan) KeyFolder.build(keys,separator) else null
        val old=trail
        trail=emptyList()
        if(!keep) expanded.clear()
        if(keep) for(part in old) {
            val found=current?.folders?.find { it.path==part.path } ?: break
            trail=trail+found
        }
    }

    fun delimiter(value:Char) {
        separator=value
        root=KeyFolder.build(keys,value)
        trail=emptyList()
        expanded.clear()
        grouped=true
    }

    fun choose(parts:List<KeyFolder>) {
        grouped=true
        trail=parts
        expanded[""]=true
        parts.forEach { expanded[it.path]=true }
    }
}

fun Sheet.changeFolder(parts:List<KeyFolder>,flat:Boolean=false) {
    if(flat) redis.grouped=false else redis.choose(parts)
    selected=null
    horizontal=ScrollState(0)
    vertical=LazyListState()
    scrollKey++
}

fun LazyListScope.redisBranches(d:Desk,sheet:Sheet,search:String) {
    val tree=sheet.redis
    val root=tree.root ?: return
    val finding=search.isNotBlank() && !"Clés".contains(search,true)
    fun visit(node:KeyFolder,trail:List<KeyFolder>) {
        if(finding && node!==root && !node.path.contains(search,true) &&
            sheet.grid.rows.none { it[0]?.let { k -> node.accepts(k) && k.contains(search,true) }==true }) return
        val open=tree.grouped && (finding || (tree.expanded[node.path] ?: (node===root)))
        item(key=sheet to node.path,contentType="redisFolder") {
            val icon=if(node===root)ic.Key else if(open)ic.FolderOpen else ic.Folder
            Branch(d,if(node===root)"Clés" else node.name,2+trail.size,icon,if(node===root)accent else folderColor,
                !d.busy,active=d.tab===sheet && (if(tree.grouped)node===tree.current else node===root),
                expanded=if(!tree.grouped || node.folders.isEmpty())null else open,
                detail=node.count.toString()+if(sheet.grid.cut)"+" else "",
                menu=contextActions(!d.busy) {
                    option("Afficher les clés") {
                        d.focus(sheet)
                        if(d.tab===sheet) d.redisView(trail,flat=!tree.grouped)
                    }
                    if(tree.grouped && node.folders.isNotEmpty())
                        option(if(open)"Replier" else "Déplier") { tree.expanded[node.path]=!open }
                    if(node!==root) copyName(d,node.path,"Copier le préfixe")
                },
                toggle={tree.expanded[node.path]=!open}) {
                d.focus(sheet)
                if(d.tab===sheet) d.redisView(trail,flat=!tree.grouped)
            }
        }
        if(open) node.folders.forEach { visit(it,trail+it) }
    }
    visit(root,emptyList())
}

@Composable fun ColumnScope.RedisBar(d:Desk) {
    val t=d.tab
    val tree=t.redis
    val folder=tree.current ?: return
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().height(32.dp).background(soft).padding(horizontal=10.dp),
        verticalAlignment=Alignment.CenterVertically) {
        action("Dossiers",ic.AccountTree,tree.grouped,!d.busy) { d.redisView(tree.trail) }
        gap(4)
        action("Liste",Icons.AutoMirrored.Filled.List,!tree.grouped,!d.busy) { d.redisView(emptyList(),flat=true) }
        gap(10)
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically) {
            if(tree.grouped) label("Toutes les clés",accent,12,bold,Modifier.clickable(!d.busy) { d.redisView(emptyList()) }.padding(4.dp))
            else label("Toutes les clés",muted,12)
            if(tree.grouped) tree.trail.forEachIndexed { index,part ->
                glyph(ic.ChevronRight,muted,15)
                label(part.name,if(part===folder)ink else accent,12,bold,
                    Modifier.clickable(!d.busy) { d.redisView(tree.trail.take(index+1)) }.padding(4.dp))
            }
        }
        if(tree.grouped) Box {
            action("Séparateur  ${tree.separator}",ic.ExpandMore,enabled=!d.busy) {menu=true}
            DropdownMenu(menu,{menu=false}) {
                RedisView.separators.forEach { sep ->
                    DropdownMenuItem({
                        menu=false
                        tree.delimiter(sep)
                        d.redisView(emptyList())
                    }) { label("Séparateur   $sep",if(tree.separator==sep)accent else ink) }
                }
            }
        }
    }
    Divider(color=line)
}
