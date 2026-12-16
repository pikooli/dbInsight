import kotlin.test.*
import org.apache.sshd.server.SshServer
import org.apache.sshd.server.keyprovider.SimpleGeneratorHostKeyProvider
import org.apache.sshd.server.forward.AcceptAllForwardingFilter
import org.apache.sshd.common.config.keys.KeyUtils
import de.bwaldvogel.mongo.MongoServer
import de.bwaldvogel.mongo.backend.memory.MemoryBackend
import com.mongodb.client.MongoClients
import org.bson.Document
import java.nio.file.Files
import java.util.Properties
import com.jcraft.jsch.JSch
import com.jcraft.jsch.KeyPair

class FeatureTest {
    @Test fun copyRange() {
        val cols=listOf("id","nom","ville")
        val data=listOf(listOf("1","Luc","Paris"),listOf("2","Jeanne",null))
        assertEquals("Jeanne",Cells(Cell(1,1)).text(cols,data))
        assertEquals("nom\tville\nLuc\tParis\nJeanne\t",Cells(Cell(1,2),Cell(0,1)).text(cols,data,true))
        assertEquals("a\tb",Cells(Cell(0,0)).text(cols,listOf(listOf("a\tb"))))
    }

    @Test fun tunnel() {
        val ssh=SshServer.setUpDefaultServer()
        val keys=SimpleGeneratorHostKeyProvider()
        keys.algorithm="RSA"
        ssh.host="127.0.0.1"
        ssh.keyPairProvider=keys
        ssh.setPasswordAuthenticator { u,p,_ -> u=="test" && p=="secret" }
        ssh.setPublickeyAuthenticator { u,_,_ -> u=="test" }
        ssh.forwardingFilter=AcceptAllForwardingFilter.INSTANCE
        val mongo=MongoServer(MemoryBackend())
        val key=Files.createTempFile("dbinsight","key").toFile()
        try {
            ssh.start()
            val addr=mongo.bind()
            MongoClients.create("mongodb://127.0.0.1:${addr.port}").use {
                for(db in listOf("one","two")) it.getDatabase(db).getCollection("clients").insertOne(Document("base",db))
            }
            val pin=KeyUtils.getFingerPrint(keys.loadKeys(null).first().public)
            val t=Tunnel(true,"127.0.0.1",ssh.port.toString(),"test",false,fingerprint=pin)
            assertEquals(t,Tunnel.read(Properties().apply { putAll(t.properties()) }))
            assertFalse(Tunnel.read(Properties()).enabled)
            val profile=Profile(name="SSH",engine=Engine.MongoDB,host="127.0.0.1",port=addr.port.toString(),db="one",tunnel=t)
            val db=Database(profile,sshSecret="secret")
            assertEquals("clients",db.catalog().single().name)
            assertTrue(db.databases().containsAll(listOf("one","two")))
            assertTrue("two" in db.switchTo("two").query(Item("clients"),"{}").rows.single())
            val invalid=profile.copy(tunnel=t.copy(fingerprint="SHA256:invalid"))
            assertTrue(assertFails { Database(invalid,sshSecret="secret").catalog() }.message.orEmpty().contains("non reconnue"))
            assertFails { Database(profile,sshSecret="bad").catalog() }
            val pair=KeyPair.genKeyPair(JSch(),KeyPair.RSA,2048)
            pair.writePrivateKey(key.path)
            pair.dispose()
            val byKey=profile.copy(tunnel=t.copy(useKey=true,key=key.path))
            assertEquals("clients",Database(byKey).catalog().single().name)
        } finally {
            ssh.stop(true)
            mongo.shutdownNow()
            key.delete()
        }
    }
}
