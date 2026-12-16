import java.io.File
import java.util.Properties
import java.util.UUID
import org.bson.Document

enum class Engine(val port: Int) { PostgreSQL(5432), MongoDB(27017), Redis(6379), MySQL(3306), SQLite(0) }

data class Profile(
    val id:String = UUID.randomUUID().toString(),
    val name:String = "", val engine:Engine = Engine.PostgreSQL,
    val host:String = "localhost", val port:String = engine.port.toString(),
    val db:String = "", val user:String = "", val tls:Boolean = false,
    val admin:String = "admin", val srv:Boolean = false, val tunnel:Tunnel=Tunnel(),
    val container:String="", val quickOpen:Boolean=false, val startup:Boolean=false
) {
    val sql get() = engine !in listOf(Engine.MongoDB, Engine.Redis)
    val local get()=host=="127.0.0.1" && !tunnel.enabled && !srv
    val direct get()=local && quickOpen && engine in listOf(Engine.PostgreSQL,Engine.Redis)
    fun validate() {
        require(name.isNotBlank()) { "Donnez un nom à la connexion." }
        if(container.isNotBlank()) {
            require(engine==Engine.PostgreSQL && local && container.matches(Regex("[a-zA-Z0-9][a-zA-Z0-9_.-]*"))) {
                "Docker local nécessite PostgreSQL sur 127.0.0.1 sans tunnel SSH."
            }
        }
        if(engine == Engine.SQLite) {
            require(File(db).isFile && '?' !in db) { "Sélectionnez un fichier SQLite existant." }
        } else {
            require(host.matches(Regex("[a-zA-Z0-9._-]+"))) { "Indiquez un hôte DNS ou IPv4 sans protocole." }
            require(port.toIntOrNull() in 1..65535) { "Port invalide" }
            require(db.matches(Regex("[a-zA-Z0-9_.-]+"))) { "Nom de base invalide" }
            if(engine == Engine.Redis) require((db.toIntOrNull() ?: -1) >= 0) { "Indiquez un index Redis." }
        }
    }
}

val home = File(System.getProperty("user.home"),".dbInsight")
fun Profile.file(folder:File=home) = File(folder,"$id.properties")
fun Profile.save(folder:File=home) {
    folder.mkdirs()
    val props = Properties()
    props.putAll(mapOf("name" to name,"engine" to engine.name,"host" to host,"port" to port,
        "db" to db,"user" to user,"tls" to tls.toString(),"admin" to admin,"srv" to srv.toString()))
    props.putAll(tunnel.properties())
    props.setProperty("container",container)
    props.setProperty("quickOpen",direct.toString())
    props.setProperty("startup",(direct && startup).toString())
    val tmp=File.createTempFile("profile-", ".tmp", folder)
    try {
        tmp.outputStream().use { props.store(it,null) }
        java.nio.file.Files.move(tmp.toPath(),file(folder).toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    } finally { tmp.delete() }
}
fun profiles(folder:File=home) = folder.listFiles().orEmpty().filter { it.extension=="properties" }.mapNotNull {
    runCatching {
        val p = Properties().apply { it.inputStream().use { input -> load(input) } }
        Profile(it.nameWithoutExtension,p.getProperty("name"),Engine.valueOf(p.getProperty("engine")),
            p.getProperty("host"),p.getProperty("port"),p.getProperty("db"),p.getProperty("user"),
            p.getProperty("tls").toBoolean(),p.getProperty("admin"),p.getProperty("srv").toBoolean(),Tunnel.read(p),
            p.getProperty("container",""),p.getProperty("quickOpen").toBoolean(),p.getProperty("startup").toBoolean())
    }.getOrNull()
}.sortedBy { it.name }

data class Item(val name:String, val schema:String?=null, val view:Boolean=false) {
    fun kind(engine:Engine)=when(engine) {
        Engine.MongoDB -> "Collections"
        Engine.Redis -> "Clés"
        else -> if(view) "Vues" else "Tables"
    }
    val system get()=schema=="information_schema" || schema?.startsWith("pg_")==true
    override fun toString() = listOfNotNull(schema,name).joinToString(".")
    fun query(p:Profile):String {
        val q = if(p.engine==Engine.MySQL) "\u0060" else "\""
        val table = listOfNotNull(schema,name).joinToString(".") { q+it.replace(q,q+q)+q }
        return when(p.engine) {
            Engine.MongoDB -> "{}"
            Engine.Redis -> "SCAN *"
            else -> "SELECT * FROM $table\nLIMIT 100"
        }
    }
}

const val MAX = 1000
data class Grid(val columns:List<String>, val rows:List<List<String?>>, val types:List<String> = emptyList(),
                val cut:Boolean=false, val note:String="") {
    fun json(row:List<String?>):String {
        val obj = Document()
        columns.forEachIndexed { i,k ->
            var key=k
            while(obj.containsKey(key)) key+="_"
            obj[key]=row[i]
        }
        return obj.toJson()
    }
    fun export(data:List<List<String?>>, json:Boolean):String {
        fun csv(row:List<String?>) = row.joinToString(",") {
            val value=it.orEmpty()
            val prefix=if(value.trimStart().firstOrNull() in listOf('=','+','-','@')) "'" else ""
            "\""+prefix+value.replace("\"","\"\"")+"\""
        }
        return if(json) data.joinToString(",\n","[\n","\n]") { json(it) }
        else (listOf(csv(columns))+data.map(::csv)).joinToString("\r\n")
    }
}

