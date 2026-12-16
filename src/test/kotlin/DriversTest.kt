import kotlin.test.*
import java.io.File
import java.sql.DriverManager
import de.bwaldvogel.mongo.MongoServer
import de.bwaldvogel.mongo.backend.memory.MemoryBackend
import org.bson.Document
import com.mongodb.client.MongoClients

class DriversTest {
    @Test fun sqlite() {
        val file=File.createTempFile("dbinsight",".db")
        try {
            DriverManager.getConnection("jdbc:sqlite:$file").use { seed(it) }
            val p=Profile(name="test",engine=Engine.SQLite,db=file.path)
            val db=Database(p)
            val item=Item("clients")
            assertTrue(item in db.catalog())
            val data=db.query(item,item.query(p))
            assertEquals(100,data.rows.size)
            assertEquals("Lou Martin",data.rows.first()[1])
            assertEquals(5,db.query(item,"select * from ventes").rows.size)
            assertTrue(db.query(item,"select * from clients a, clients b").cut)
            assertFails { db.query(item,"select nope from clients") }
        } finally { file.delete() }
    }

    @Test fun mongo() {
        val server=MongoServer(MemoryBackend())
        try {
            val addr=server.bind()
            MongoClients.create("mongodb://127.0.0.1:${addr.port}").use {
                it.getDatabase("test").getCollection("clients").insertOne(Document("nom","Alice"))
            }
            val db=Database(Profile(name="test",engine=Engine.MongoDB,host="127.0.0.1",port=addr.port.toString(),db="test"))
            val item=db.catalog().single()
            assertEquals("clients",item.name)
            assertTrue("Alice" in db.query(item,"""{"nom":"Alice"}""").rows.single())
            assertTrue(db.query(item,"""{"nom":"Bob"}""").rows.isEmpty())
        } finally { server.shutdownNow() }
    }

    @Test fun export() {
        val g=Grid(listOf("a","b"),listOf(listOf("=2","x\"y")))
        assertEquals("\"a\",\"b\"\r\n\"'=2\",\"x\"\"y\"",g.export(g.rows,false))
        assertEquals("=2",Document.parse(g.json(g.rows.first()))["a"])
    }

    @Test fun localServers() {
        org.junit.Assume.assumeTrue(System.getenv("DBINSIGHT_TEST")=="1")
        for((engine,port,user) in listOf(Triple(Engine.PostgreSQL,"46231","tester"),Triple(Engine.MySQL,"46232","root"))) {
            val p=Profile(name="test",engine=engine,host="127.0.0.1",port=port,user=user,db="shop")
            val db=Database(p)
            assertTrue("shop" in db.databases())
            if(engine==Engine.PostgreSQL) {
                assertTrue(db.catalog().containsAll(listOf(Item("events","other"),Item("totals","other",true))))
                assertTrue(db.switchTo("postgres").catalog().none { it.name=="clients" })
            }
            val item=db.catalog().first { it.name=="clients" }
            assertEquals("nom",db.columns(item).rows.single().first())
            assertEquals("Alice",db.query(item,item.query(p)).rows.single().single())
        }
        val redis=Database(Profile(name="test",engine=Engine.Redis,host="127.0.0.1",port="46233",db="0"))
        val item=redis.catalog().single()
        assertEquals("nom",redis.query(item,"SCAN *").rows.single().first())
        assertEquals("Alice",redis.query(item,"GET nom").rows.single().single())
        assertFails { redis.query(item,"DEL nom") }
    }
}
