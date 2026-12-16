import com.mongodb.*
import com.mongodb.client.*
import org.bson.Document
import redis.clients.jedis.*
import redis.clients.jedis.params.ScanParams
import java.sql.*
import java.util.concurrent.TimeUnit
import java.util.Properties

class Database(val p:Profile, private val password:String="", private val sshSecret:String="", private val localPort:Int?=null) {
    private val host get()=if(localPort==null) p.host else "127.0.0.1"
    private val port get()=localPort ?: p.port.toInt()

    private fun <T> routed(block:(Database)->T):T {
        if(!p.tunnel.enabled) return block(this)
        p.validate()
        return p.tunnel.forward(p,sshSecret) { block(Database(p,password,localPort=it)) }
    }
    private fun jdbc():java.sql.Connection {
        p.validate()
        val props=Properties()
        if(p.user.isNotEmpty()) props.setProperty("user",p.user)
        val credential=if(p.container.isNotBlank()) localPostgresPassword(p) else password
        if(credential.isNotEmpty()) props.setProperty("password",credential)
        val addr="$host:$port/${p.db}"
        val url=when(p.engine) {
            Engine.PostgreSQL -> "jdbc:postgresql://$addr?connectTimeout=6&socketTimeout=35&sslmode="+if(p.tls)"verify-full" else "disable"
            Engine.MySQL -> "jdbc:mysql://$addr?connectTimeout=6000&socketTimeout=35000&allowLoadLocalInfile=false&sslMode="+if(p.tls)"VERIFY_IDENTITY" else "DISABLED"
            Engine.SQLite -> "jdbc:sqlite:${p.db}"
            else -> error("Pilote incompatible")
        }
        val c=DriverManager.getConnection(url,props)
        try {
            if(p.engine==Engine.SQLite) c.createStatement().use { it.execute("PRAGMA foreign_keys=ON") }
            return c
        } catch(e:Exception) { c.close(); throw e }
    }

    private fun <T> mongoClient(block:(MongoClient)->T):T {
        p.validate()
        val settings=MongoClientSettings.builder()
            .applyToClusterSettings {
                if(p.srv) it.srvHost(p.host) else it.hosts(listOf(ServerAddress(host,port)))
                if(localPort!=null) it.mode(com.mongodb.connection.ClusterConnectionMode.SINGLE)
                it.serverSelectionTimeout(7,TimeUnit.SECONDS)
            }.applyToSslSettings { it.enabled(p.tls || p.srv) }
            .applyToSocketSettings { it.readTimeout(35,TimeUnit.SECONDS) }
        if(p.user.isNotEmpty()) settings.credential(MongoCredential.createCredential(p.user,p.admin,password.toCharArray()))
        return MongoClients.create(settings.build()).use { block(it) }
    }

    private fun <T> mongo(block:(MongoDatabase)->T)=mongoClient { block(it.getDatabase(p.db)) }

    fun switchTo(name:String)=Database(p.copy(db=name),password,sshSecret)
    fun databases():List<String> {
        val seed=if(p.db.isNotBlank()) this else switchTo(when(p.engine) {
            Engine.MongoDB -> "admin"
            Engine.MySQL -> "information_schema"
            else -> "postgres"
        })
        return seed.routed { db ->
        val names=when(p.engine) {
            Engine.MongoDB -> db.mongoClient { it.listDatabaseNames().toList() }
            Engine.PostgreSQL,Engine.MySQL -> db.jdbc().use { conn ->
                val sql=if(p.engine==Engine.MySQL) "SHOW DATABASES" else
                    "SELECT datname FROM pg_database WHERE datallowconn AND NOT datistemplate AND has_database_privilege(datname,'CONNECT')"
                conn.createStatement().use { stmt ->
                    stmt.executeQuery(sql).use { rs -> buildList { while(rs.next()) add(rs.getString(1)) } }
                }
            }
            else -> emptyList()
        }
        names.distinct().sorted()
        }
    }

    private fun redis():Jedis {
        p.validate()
        val config=DefaultJedisClientConfig.builder().database(p.db.toInt()).timeoutMillis(6000).ssl(p.tls)
        if(p.tls) config.hostnameVerifier(javax.net.ssl.HttpsURLConnection.getDefaultHostnameVerifier())
        if(p.user.isNotEmpty()) config.user(p.user)
        if(password.isNotEmpty()) config.password(password)
        return Jedis(HostAndPort(host,port),config.build())
    }

    fun columns(item:Item):Grid = routed { db ->
        db.jdbc().use { c ->
            val md=c.metaData
            val catalog=if(p.engine==Engine.MySQL)p.db else null
            val primary=md.getPrimaryKeys(catalog,item.schema,item.name).use { rs ->
                buildSet { while(rs.next()) add(rs.getString("COLUMN_NAME")) }
            }
            val rows=md.getColumns(catalog,item.schema,item.name,null).use { rs ->
                buildList {
                    while(rs.next()) {
                        if(rs.getString("TABLE_NAME")!=item.name || (item.schema!=null && rs.getString("TABLE_SCHEM")!=item.schema)) continue
                        val name=rs.getString("COLUMN_NAME")
                        add(listOf(name,rs.getString("TYPE_NAME"),if(name in primary)"PK" else "",
                            if(rs.getInt("NULLABLE")==0)"Non" else "Oui",rs.getString("COLUMN_DEF")))
                    }
                }
            }
            Grid(listOf("Colonne","Type","Clé","Nullable","Défaut"),rows)
        }
    }

    fun catalog():List<Item> = routed { it.listItems() }
    private fun listItems():List<Item> = when(p.engine) {
        Engine.MongoDB -> mongo { db -> db.listCollectionNames().map { Item(it) }.toList().sortedBy { it.name } }
        Engine.Redis -> redis().use { it.ping(); listOf(Item("Clés")) }
        else -> jdbc().use { c ->
            if(p.engine==Engine.PostgreSQL) return@use c.createStatement().use { stmt ->
                stmt.executeQuery("""
                    SELECT n.nspname, c.relname, c.relkind IN ('v','m') FROM pg_catalog.pg_class c
                    JOIN pg_catalog.pg_namespace n ON n.oid=c.relnamespace
                    WHERE c.relkind IN ('r','p','v','m','f')
                    AND NOT pg_is_other_temp_schema(n.oid)
                    ORDER BY n.nspname, c.relname
                """).use { rs ->
                    buildList { while(rs.next()) add(Item(rs.getString(2),rs.getString(1),rs.getBoolean(3))) }
                }
            }
            c.metaData.getTables(if(p.engine==Engine.MySQL)p.db else null,null,"%",arrayOf("TABLE","VIEW","MATERIALIZED VIEW")).use { rs ->
                buildList {
                    while(rs.next()) {
                        val schema=rs.getString("TABLE_SCHEM")
                        val name=rs.getString("TABLE_NAME")
                        if(p.engine==Engine.SQLite && name.startsWith("sqlite_")) continue
                        add(Item(name,schema,rs.getString("TABLE_TYPE").contains("VIEW")))
                    }
                }.sortedBy { it.toString() }
            }
        }
    }

    fun query(item:Item, text:String, skip:Int=0, limit:Int=MAX+1):Grid = routed { it.execute(item,text,skip,limit) }
    private fun execute(item:Item,text:String,skip:Int,limit:Int):Grid = when(p.engine) {
        Engine.Redis -> redis().use { redisQuery(it,text.trim()) }
        Engine.MongoDB -> mongo { db ->
            val docs=db.getCollection(item.name).find(Document.parse(text)).maxTime(30,TimeUnit.SECONDS).skip(skip).limit(limit).toList()
            val keys=docs.take(MAX).flatMap { it.keys }.distinct()
            Grid(keys,docs.take(MAX).map { doc -> keys.map { key ->
                when(val v=doc[key]) {
                    is Document -> v.toJson()
                    is List<*> -> Document("a",v).toJson().substringAfter(": ").dropLast(1)
                    else -> v?.toString()
                }
            } },cut=docs.size>MAX)
        }
        else -> jdbc().use { c ->
            c.createStatement().use { s ->
                s.maxRows=MAX+1
                s.queryTimeout=30
                if(!s.execute(text)) Grid(emptyList(),emptyList(),note="${s.updateCount.coerceAtLeast(0)} ligne(s) modifiée(s)")
                else s.resultSet.use { rs ->
                    val md=rs.metaData
                    val range=1..md.columnCount
                    val rows=buildList {
                        while(size<=MAX && rs.next()) add(range.map { i ->
                            when(val v=rs.getObject(i)) {
                                is ByteArray -> "<${v.size} octets>"
                                else -> v?.toString()
                            }
                        })
                    }
                    Grid(range.map(md::getColumnLabel),rows.take(MAX),range.map(md::getColumnTypeName),rows.size>MAX)
                }
            }
        }
    }

    private fun redisQuery(j:Jedis,text:String):Grid {
        val key=text.substringAfter(" ","")
        val cmd=text.substringBefore(" ").uppercase()
        require(key.isNotBlank()) { "Exemple : SCAN *" }
        fun values(data:List<String?>)=Grid(listOf("valeur"),data.take(MAX).map { listOf(it) },cut=data.size>MAX)
        return when(cmd) {
            "SCAN" -> {
                val keys=linkedSetOf<String>()
                var cursor="0"
                var count=0
                do {
                    val result=j.scan(cursor,ScanParams().match(key).count(200))
                    keys.addAll(result.result)
                    cursor=result.cursor
                } while(cursor!="0" && keys.size<=MAX && ++count<50)
                val page=keys.take(MAX)
                j.pipelined().use { pipe ->
                    val info=page.map { pipe.type(it) to pipe.ttl(it) }
                    pipe.sync()
                    Grid(listOf("clé","type","TTL (s)"),page.mapIndexed { i,k ->
                        listOf(k,info[i].first.get(),info[i].second.get().toString())
                    },cut=keys.size>MAX || cursor!="0")
                }
            }
            "GET" -> values(listOf(j.get(key)))
            "TTL" -> values(listOf(j.ttl(key).toString()))
            "TYPE" -> values(listOf(j.type(key)))
            "LRANGE" -> values(j.lrange(key,0,MAX.toLong()))
            "ZRANGE" -> values(j.zrange(key,0,MAX.toLong()).toList())
            "HSCAN" -> {
                val r=j.hscan(key,"0",ScanParams().count(MAX))
                Grid(listOf("champ","valeur"),r.result.take(MAX).map { listOf(it.key,it.value) },cut=r.cursor!="0"||r.result.size>MAX)
            }
            "SSCAN" -> {
                val r=j.sscan(key,"0",ScanParams().count(MAX))
                val g=values(r.result)
                g.copy(cut=g.cut||r.cursor!="0")
            }
            else -> error("Utilisez SCAN motif ou GET, TYPE, TTL, HSCAN, SSCAN, LRANGE, ZRANGE suivis d’une clé.")
        }
    }
}
