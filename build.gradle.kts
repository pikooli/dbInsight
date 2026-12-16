import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
plugins {
    kotlin("jvm") version "2.1.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.21"
    id("org.jetbrains.compose") version "1.8.2"
}
providers.gradleProperty("buildFolder").orNull?.let { layout.buildDirectory.set(file(it)) }
repositories { mavenCentral(); google() }
// Use the full libraries at compile time, but ship only the desktop assets in use.
fun compileArchive(prefix:String)=configurations.compileClasspath.get().elements.map { files ->
    zipTree(files.single { it.asFile.name.startsWith(prefix) }.asFile)
}

val desktopIcons by tasks.registering(Jar::class) {
    archiveBaseName.set("dbinsight-icons")
    // Read actual JVM references, including automatically mirrored variants.
    val classes=tasks.compileKotlin.flatMap { it.destinationDirectory }
    val references=classes.map { dir ->
        val icon=Regex("androidx/compose/material/icons/[a-zA-Z0-9_/]+Kt")
        dir.asFileTree.matching { include("**/*.class") }.flatMap { file ->
            icon.findAll(file.readText(Charsets.ISO_8859_1)).map { it.value+".class" }.toList()
        }.toSet()
    }
    val included by lazy { references.get() }
    inputs.property("usedIcons",references)
    from(compileArchive("material-icons-extended-desktop-")) {
        includeEmptyDirs=false
        include { it.isDirectory || it.path in included }
    }
}

val desktopSqlite by tasks.registering(Jar::class) {
    archiveBaseName.set("sqlite-jdbc-desktop")
    manifest.attributes("Multi-Release" to "true")
    // Keep both desktop architectures and the local platform for Linux tests.
    val linux=System.getProperty("os.name").startsWith("Linux")
    val targets=if(linux) listOf("Mac","Windows","Linux") else listOf("Mac","Windows")
    val nativeFiles=targets.flatMap { os ->
        listOf("x86_64","aarch64").map { arch -> "org/sqlite/native/$os/$arch/" }
    }
    inputs.property("nativeFiles",nativeFiles)
    from(compileArchive("sqlite-jdbc-")) {
        exclude("META-INF/MANIFEST.MF")
        includeEmptyDirs=false
        exclude { entry ->
            !entry.isDirectory && entry.path.startsWith("org/sqlite/native/") &&
                nativeFiles.none { entry.path.startsWith(it) }
        }
    }
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation("org.jetbrains.compose.material:material-icons-core:1.7.3")
    compileOnly(compose.materialIconsExtended)
    runtimeOnly(files(desktopIcons,desktopSqlite))
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
    implementation("org.postgresql:postgresql:42.7.10")
    implementation("com.mysql:mysql-connector-j:9.6.0")
    compileOnly("org.xerial:sqlite-jdbc:3.51.1.0")
    implementation("org.mongodb:mongodb-driver-sync:5.6.2")
    implementation("redis.clients:jedis:5.2.0")
    implementation("com.github.mwiede:jsch:2.27.7")
    testImplementation("org.apache.sshd:sshd-core:2.16.0")
    implementation("org.slf4j:slf4j-nop:2.0.17")
    testImplementation("de.bwaldvogel:mongo-java-server:1.47.0")
    testImplementation(compose.desktop.uiTestJUnit4)
    testImplementation(kotlin("test"))
}
kotlin { jvmToolchain(17) }
compose.desktop {
    application {
        mainClass = "MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi)
            packageName = "dbInsight"
            packageVersion = "1.3.10"
            modules("java.sql","java.naming","java.management","jdk.crypto.ec","java.security.jgss","jdk.unsupported","java.instrument","java.net.http","jdk.security.auth")
            macOS { iconFile.set(project.file("packaging/dbInsight.icns")); bundleID = "dev.dbinsight.desktop" }
            windows { iconFile.set(project.file("packaging/dbInsight.ico")); menuGroup = "dbInsight"; shortcut = true; upgradeUuid = "d89c001a-9779-4019-af67-99ce0ffe327f" }
        }
    }
}

val windowsRuntime by configurations.creating {
    extendsFrom(configurations.runtimeClasspath.get())
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
        attribute(KotlinPlatformType.attribute, KotlinPlatformType.jvm)
    }
}
dependencies { add(windowsRuntime.name, compose.desktop.windows_x64) }
tasks.register<Zip>("windowsZip") {
    archiveFileName.set("dbInsight-windows-x64.zip")
    into("dbInsight") {
        from("packaging/dbInsight.bat")
        into("lib") {
            from(tasks.jar)
            from(windowsRuntime)
            exclude("skiko-awt-runtime-macos-*", "skiko-awt-runtime-linux-*")
        }
    }
}
