import java.io.File
import java.util.concurrent.TimeUnit

/** Only accept the credential for the container publishing this loopback port. */
internal fun localPostgresPassword(profile:Profile):String {
    profile.validate()
    require(profile.container.isNotBlank())
    val windows=System.getProperty("os.name").startsWith("Windows")
    val cli=if(windows) File(System.getenv("ProgramFiles"),"Docker/Docker/resources/bin/docker.exe")
        else listOf("/usr/local/bin/docker","/opt/homebrew/bin/docker","/usr/bin/docker").map(::File).firstOrNull { it.canExecute() }
    require(cli!=null && cli.isFile) { "Docker est introuvable. Modifiez la connexion pour saisir le mot de passe." }
    val endpoint=if(windows) "npipe:////./pipe/docker_engine" else "unix:///var/run/docker.sock"
    val template="""{{range (index .NetworkSettings.Ports "5432/tcp")}}{{println .HostIp .HostPort}}{{end}}{{range .Config.Env}}{{if eq (index (split . "=") 0) "POSTGRES_PASSWORD"}}{{println .}}{{end}}{{end}}"""
    val command=ProcessBuilder(cli.path,"--host",endpoint,"inspect","--type","container","--format",template,profile.container)
        .redirectError(ProcessBuilder.Redirect.DISCARD)
    command.environment().keys.removeAll(setOf("DOCKER_CONTEXT","DOCKER_HOST","DOCKER_TLS_VERIFY","DOCKER_CERT_PATH"))
    val process=command.start()
    try {
        check(process.waitFor(6,TimeUnit.SECONDS) && process.exitValue()==0) {
            "Conteneur PostgreSQL local indisponible. Vérifiez Docker et le nom du conteneur."
        }
        val lines=process.inputStream.bufferedReader().use { it.readLines() }
        check(lines.any { it=="0.0.0.0 ${profile.port}" || it=="127.0.0.1 ${profile.port}" }) {
            "Ce conteneur ne publie pas PostgreSQL sur le port local choisi."
        }
        return lines.singleOrNull { it.startsWith("POSTGRES_PASSWORD=") }?.substringAfter("=")
            ?: error("Aucun mot de passe PostgreSQL dans le conteneur. Utilisez la saisie manuelle.")
    } finally {
        if(process.isAlive) process.destroyForcibly()
    }
}
