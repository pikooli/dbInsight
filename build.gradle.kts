import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
plugins {
    kotlin("jvm") version "2.1.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.21"
    id("org.jetbrains.compose") version "1.8.2"
}
providers.gradleProperty("buildFolder").orNull?.let { layout.buildDirectory.set(file(it)) }
repositories { mavenCentral(); google() }
dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.materialIconsExtended)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
    implementation("org.postgresql:postgresql:42.7.10")
    implementation("com.mysql:mysql-connector-j:9.6.0")
    implementation("org.xerial:sqlite-jdbc:3.51.1.0")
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
            packageVersion = "1.3.7"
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
