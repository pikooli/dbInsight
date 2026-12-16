import androidx.compose.runtime.*
import kotlinx.coroutines.*
import java.io.File

class Catalog(val db:Database, items:List<Item>,var redisView:RedisView=RedisView()) {
    val profile get()=db.p
    var items by mutableStateOf(items)
    var history by mutableStateOf(listOf<Pair<Item,String>>())
    var expanded by mutableStateOf(true)
    val collapsed=mutableStateMapOf<Pair<String?,String>,Boolean>()
    val metadata=mutableStateMapOf<Item,Grid>()
    val columnsOpen=mutableStateMapOf<Item,Boolean>()
    val title get()=when(profile.engine) {
        Engine.SQLite -> File(profile.db).name
        Engine.Redis -> "Index "+profile.db
        else -> profile.db
    }
}

class Server(val db:Database,names:List<String>) {
    var names by mutableStateOf(names)
    var expanded by mutableStateOf(true)
    val catalogs=mutableStateMapOf<String,Catalog>()
}

class Sheet(val catalog:Catalog,val item:Item=Item(""),val number:Int=0) {
    val overview get()=item.name.isBlank() && number==0
    val title get()=when {
        overview -> catalog.title
        number>0 -> "SQL "+number
        else -> item.name
    }
    val redis=RedisFolders(catalog.redisView)
    var structure by mutableStateOf(false)
    var editor by mutableStateOf(number>0)
    var query by mutableStateOf("")
    var executedQuery by mutableStateOf("")
    var grid by mutableStateOf(Grid(emptyList(),emptyList()))
    var time by mutableLongStateOf(0L)
    var filter by mutableStateOf("")
    var selected by mutableStateOf<List<String?>?>(null)
    var sort by mutableIntStateOf(-1)
    var descending by mutableStateOf(false)
    var page by mutableIntStateOf(0)
    var browsing by mutableStateOf(false)
    var next by mutableStateOf(false)
    var scrollKey by mutableIntStateOf(0)
    var horizontal=androidx.compose.foundation.ScrollState(0)
    var vertical=androidx.compose.foundation.lazy.LazyListState()
}

class Desk(private val scope:CoroutineScope,private val folder:File=home) {
    val servers=mutableStateMapOf<String,Server>()
    val tabs=mutableStateListOf<Sheet>()
    private val blank=Sheet(Catalog(Database(Profile()),emptyList()))
    var tab by mutableStateOf(blank)
        private set
    val active get()=tab!==blank
    val current get()=tab.catalog.profile
    val driver get()=tab.catalog.db
    val tables get()=tab.catalog.items
    val item get()=tab.item
    val history get()=tab.catalog.history
    var removing by mutableStateOf<Profile?>(null)
    var saved by mutableStateOf(profiles(folder))
    var busy by mutableStateOf(false)
    var error by mutableStateOf("")
    var form by mutableStateOf<Profile?>(null)
    var confirm by mutableStateOf(false)
    var past by mutableStateOf(false)
    var notice by mutableStateOf("")
    var navigator by mutableStateOf(true)
    var system by mutableStateOf(false)
    var search by mutableStateOf("")
    private var serial=0

    fun work(action:suspend ()->Unit) {
        if(busy) return
        busy=true
        error=""
        notice=""
        scope.launch {
            try { action() }
            catch(e:CancellationException) { throw e }
            catch(e:Exception) { error=e.message ?: e.javaClass.simpleName }
            finally { busy=false }
        }
    }

    private val backStack=mutableStateListOf<Sheet>()
    private val forwardStack=mutableStateListOf<Sheet>()
    val canBack get()=backStack.isNotEmpty()
    val canForward get()=forwardStack.isNotEmpty()

    private fun activate(sheet:Sheet) {
        if(tab===sheet) return
        if(tab in tabs) {
            backStack.remove(tab)
            backStack.add(tab)
        }
        forwardStack.clear()
        tab=sheet
    }

    fun navigate(back:Boolean) {
        val from=if(back)backStack else forwardStack
        val to=if(back)forwardStack else backStack
        if(busy || from.isEmpty()) return
        to.add(tab)
        tab=from.removeAt(from.lastIndex)
        error=""
        notice=""
    }

    fun cycle(previous:Boolean) {
        if(tabs.isNotEmpty()) focus(tabs[(tabs.indexOf(tab)+if(previous)-1 else 1).mod(tabs.size)])
    }

    fun focus(sheet:Sheet) {
        if(busy || sheet !in tabs) return
        activate(sheet)
        error=""
        notice=""
    }

    fun close(sheet:Sheet) {
        if(busy) return
        val index=tabs.indexOf(sheet)
        if(index<0) return
        tabs.removeAt(index)
        backStack.remove(sheet)
        forwardStack.remove(sheet)
        if(tab===sheet) {
            tab=backStack.removeLastOrNull() ?: tabs.getOrNull(index) ?: tabs.lastOrNull() ?: blank
            error=""
            notice=""
        }
    }

    fun disconnect(id:String) {
        if(!busy) detach(id)
    }

    private fun detach(id:String) {
        servers.remove(id)
        tabs.removeAll { it.catalog.profile.id==id }
        backStack.removeAll { it.catalog.profile.id==id }
        forwardStack.removeAll { it.catalog.profile.id==id }
        if(current.id==id) tab=tabs.lastOrNull() ?: blank
        past=false
    }

    fun saveProfile(profile:Profile)=work {
        require(saved.any { it.id==profile.id })
        withContext(Dispatchers.IO) {
            profile.validate()
            profile.save(folder)
        }
        saved=profiles(folder)
        form=null
        detach(profile.id)
        notice="Connexion enregistrée"
    }

    fun removeProfile(profile:Profile)=work {
        removing=null
        require(profile in saved)
        check(profile.file(folder).delete()) { "Impossible de retirer cette connexion." }
        redisPreferences(profile).delete()
        saved=profiles(folder)
        detach(profile.id)
        notice="Connexion retirée"
    }

    fun start() {
        saved.firstOrNull { it.direct && it.startup }?.let { connect(Database(it)) }
    }

    private suspend fun names(db:Database):List<String> {
        val p=db.p
        if(p.engine==Engine.SQLite || p.engine==Engine.Redis) return listOf(p.db)
        val others=try { db.databases() } catch(e:Exception) {
            notice="Liste des bases indisponible · "+e.message
            emptyList()
        }
        return (listOf(p.db)+others).distinct()
    }

    fun connect(db:Database,save:Boolean=false) = work {
        val catalog=withContext(Dispatchers.IO) {
            val result=Catalog(db,db.catalog())
            if(db.p.engine==Engine.Redis) result.redisView=RedisView.read(redisPreferences(db.p))
            if(save) db.p.save(folder)
            result
        }
        val server=Server(db,withContext(Dispatchers.IO) { names(db) })
        if(save) saved=profiles(folder)
        detach(db.p.id)
        server.catalogs[db.p.db]=catalog
        servers[db.p.id]=server
        form=null
        if(db.p.engine==Engine.Redis) {
            display(catalog,catalog.items.single())
            fetch(0)
        } else display(catalog)
    }

    fun expand(server:Server,name:String)=work {
        val catalog=server.catalogs[name] ?: withContext(Dispatchers.IO) {
            val db=server.db.switchTo(name)
            Catalog(db,db.catalog())
        }.also { server.catalogs[name]=it }
        catalog.expanded=true
        display(catalog)
    }

    fun refresh(catalog:Catalog=tab.catalog)=work {
        if(catalog.profile.engine==Engine.Redis) {
            display(catalog,catalog.items.single())
            if(queryIsScan()) execute(false) else fetch(0)
            return@work
        }
        val server=servers.getValue(catalog.profile.id)
        val items=withContext(Dispatchers.IO) { catalog.db.catalog() }
        server.names=withContext(Dispatchers.IO) { names(server.db) }
        catalog.items=items
        catalog.metadata.clear()
        catalog.columnsOpen.clear()
        tabs.filter { it.catalog===catalog }.forEach { it.structure=false }
    }

    fun describe(catalog:Catalog,target:Item,tree:Boolean=false,refresh:Boolean=false)=work {
        if(refresh || target !in catalog.metadata) {
            catalog.metadata[target]=withContext(Dispatchers.IO) { catalog.db.columns(target) }
        }
        if(tree) catalog.columnsOpen[target]=true else tab.structure=true
    }

    private fun display(catalog:Catalog,target:Item=Item("")):Boolean {
        val existing=tabs.firstOrNull { it.catalog===catalog && it.item==target && it.number==0 }
        activate(existing ?: Sheet(catalog,target).also { tabs.add(it) })
        return existing==null
    }

    fun overview(catalog:Catalog) {
        if(busy) return
        error=""
        notice=""
        display(catalog)
    }

    fun showStructure(target:Item,catalog:Catalog) {
        if(busy) return
        val existing=tabs.firstOrNull { it.catalog===catalog && it.item==target }
        if(existing==null) {
            val sheet=Sheet(catalog,target)
            sheet.query=target.query(catalog.profile)
            tabs.add(sheet)
            activate(sheet)
        } else focus(existing)
        describe(catalog,target)
    }

    fun newSql(text:String="") {
        if(!active || busy || !current.sql) return
        val sheet=Sheet(tab.catalog,number=++serial)
        sheet.query=text
        tabs.add(sheet)
        focus(sheet)
    }

    fun openHistory(t:Item,q:String) {
        if(busy || !active) return
        if(current.sql) newSql(q)
        else {
            display(tab.catalog,t)
            tab.query=q
            tab.browsing=false
            tab.editor=true
        }
    }

    private fun redisPreferences(p:Profile)=File(folder,p.id+".redis-view")

    fun redisView(parts:List<KeyFolder>,flat:Boolean=false) {
        if(busy || current.engine!=Engine.Redis) return
        tab.changeFolder(parts,flat)
        notice=""
        val view=RedisView(tab.redis.grouped,tab.redis.separator)
        if(tab.catalog.redisView!=view) {
            tab.catalog.redisView=view
            runCatching { view.write(redisPreferences(current)) }
                .onFailure { error="Impossible de mémoriser l’affichage Redis." }
        }
    }

    private fun queryIsScan()=tab.query.trim().startsWith("SCAN ",true)

    fun open(target:Item,catalog:Catalog=tab.catalog)=work {
        if(display(catalog,target) || (current.engine==Engine.Redis && tab.redis.root==null)) fetch(0)
        else if(current.engine==Engine.Redis && tab.redis.grouped) tab.changeFolder(emptyList())
    }

    fun reload()=work {
        tab.structure=false
        fetch(0)
    }

    private fun reset() = with(tab) {
        horizontal=androidx.compose.foundation.ScrollState(0)
        vertical=androidx.compose.foundation.lazy.LazyListState()
        page=0
        browsing=false
        executedQuery=""
        next=false
        grid=Grid(emptyList(),emptyList())
        filter=""
        sort=-1
        selected=null
        time=0
        scrollKey++
        Unit
    }
    fun move(offset:Int)=work { fetch((tab.page+offset).coerceAtLeast(0)) }
    private suspend fun fetch(index:Int):Unit = with(tab) {
        val base=item.query(current)
        query=if(current.sql && index>0) "$base OFFSET ${index*100}" else base
        if(current.engine==Engine.Redis) { execute(false);return }
        val start=System.nanoTime()
        val g=withContext(Dispatchers.IO) {
            if(current.sql) driver.query(item,base.removeSuffix("100")+"101 OFFSET ${index*100}")
            else driver.query(item,base,index*100,101)
        }
        reset()
        grid=g.copy(rows=g.rows.take(100),cut=false)
        next=g.rows.size>100
        browsing=true
        page=index
        time=(System.nanoTime()-start)/1000000
    }

    fun run():Unit=with(tab) {
        if(busy || query.isBlank()) return
        if(browsing) { move(0);return }
        if(current.sql && query!=item.query(current)) confirm=true
        else submit()
    }
    fun submit()=work { execute(true) }
    private suspend fun execute(manual:Boolean):Unit=with(tab) {
        val statement=query
        reset()
        val start=System.nanoTime()
        grid=try {
            withContext(Dispatchers.IO) { driver.query(item,statement) }
        } catch(e:Exception) {
            if(current.engine==Engine.Redis) redis.update("",grid)
            throw e
        }
        time=(System.nanoTime()-start)/1000000
        executedQuery=statement
        if(current.engine==Engine.Redis) redis.update(statement,grid)
        if(manual) catalog.history=(listOf(item to statement)+history).distinct().take(40)
    }

    fun export(file:File,data:List<List<String?>>,json:Boolean)=work {
        val content=tab.grid
        withContext(Dispatchers.IO) { file.writeText(content.export(data,json)) }
        notice="Export terminé · ${file.name}"
    }
}
