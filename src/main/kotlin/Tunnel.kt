import com.jcraft.jsch.*
import java.io.File
import java.security.MessageDigest
import java.util.Base64
import java.util.Properties

data class Tunnel(
    val enabled:Boolean=false, val host:String="", val port:String="22", val user:String="",
    val useKey:Boolean=true, val key:String="", val fingerprint:String=""
) {
    fun properties()=mapOf("ssh" to enabled.toString(),"ssh.host" to host,"ssh.port" to port,
        "ssh.user" to user,"ssh.useKey" to useKey.toString(),"ssh.key" to key,"ssh.pin" to fingerprint)
    companion object {
        fun read(p:Properties)=Tunnel(p.getProperty("ssh").toBoolean(),p.getProperty("ssh.host",""),
            p.getProperty("ssh.port","22"),p.getProperty("ssh.user",""),
            p.getProperty("ssh.useKey","true").toBoolean(),p.getProperty("ssh.key",""),p.getProperty("ssh.pin",""))
    }

    fun <T> forward(target:Profile,secret:String,block:(Int)->T):T {
        require(target.engine!=Engine.SQLite && !target.srv) { "SSH nécessite un hôte et un port fixes. DNS SRV est incompatible." }
        require(host.matches(Regex("[a-zA-Z0-9._-]+")) && port.toIntOrNull() in 1..65535 && user.isNotBlank()) {
            "Vérifiez l’hôte, le port et l’utilisateur SSH."
        }
        val client=JSch()
        val known=File(System.getProperty("user.home"),".ssh/known_hosts")
        if(known.isFile) client.setKnownHosts(known.path)
        val repo=client.hostKeyRepository
        var refusal:String?=null
        client.hostKeyRepository=object:HostKeyRepository by repo {
            override fun check(name:String,bytes:ByteArray):Int {
                val hash=MessageDigest.getInstance("SHA-256").digest(bytes)
                val seen="SHA256:"+Base64.getEncoder().withoutPadding().encodeToString(hash)
                val ok=if(fingerprint.isBlank()) repo.check(name,bytes)==HostKeyRepository.OK else seen==fingerprint.trim()
                if(ok) return HostKeyRepository.OK
                refusal="Clé SSH non reconnue pour $name. Empreinte reçue : $seen\nVérifiez-la auprès de l’administrateur avant de la saisir."
                return HostKeyRepository.CHANGED
            }
        }
        val session=client.getSession(user,host,port.toInt())
        try {
            try {
                session.setConfig("StrictHostKeyChecking","yes")
                session.setConfig("PreferredAuthentications",if(useKey)"publickey" else "password")
                if(useKey) {
                    val path=if(key.startsWith("~/")) File(System.getProperty("user.home"),key.drop(2)) else File(key)
                    require(path.isFile) { "Sélectionnez une clé privée SSH." }
                    if(secret.isEmpty()) client.addIdentity(path.path) else client.addIdentity(path.path,secret)
                } else session.setPassword(secret)
                session.connect(10000)
            } catch(e:JSchException) { error(refusal ?: "SSH · ${e.message}") }
            val local=session.setPortForwardingL("127.0.0.1",0,target.host,target.port.toInt())
            return block(local)
        } finally {
            session.disconnect()
            client.removeAllIdentity()
        }
    }
}
