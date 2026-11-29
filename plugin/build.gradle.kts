plugins {
    java
}

group = "net.bailanya"
version = "1.0.7"

// 编译期依赖全部 compileOnly：运行时由 CraftEngine 插件与 Paper 提供。
// paper-api 与 CE 版本对齐服务端（Leaves 26.3 / CraftEngine 26.9.2）。
repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.momirealms.net/releases/")
    maven("https://repo.momirealms.net/snapshots/")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:26.3.build.9-alpha")
    compileOnly("net.momirealms:craft-engine-core:26.9.2-SNAPSHOT")
    compileOnly("net.momirealms:craft-engine-bukkit:26.9.2-SNAPSHOT")
    compileOnly("net.momirealms:craft-engine-bukkit-proxy:26.9.2-SNAPSHOT")
    testImplementation(files(configurations.compileClasspath))
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.11.4")
}

tasks.test {
    useJUnitPlatform()
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.add("-Xlint:none")
}

// 语言文件从 pack 同步进插件，控制台与指令复用同一份。
tasks.processResources {
    val version = project.version.toString()
    inputs.property("version", version)
    from(file("../pack/configuration/langs")) {
        into("lang/pack")
    }
    filesMatching("plugin.yml") {
        expand("version" to version)
    }
}

tasks.jar {
    archiveFileName.set("CE-Botania-${version}.jar")
}

// 测试服探针独立打包，使用与生产插件相同的编译依赖。
val acceptance = sourceSets.create("acceptance") {
    java.setSrcDirs(listOf("../tools/acceptance/src"))
    compileClasspath += sourceSets.main.get().output + configurations.compileClasspath.get()
}
tasks.register<Jar>("acceptanceProbe") {
    from(acceptance.output)
    from("../tools/acceptance/fixtures") { into("fixtures") }
    from("../tools/acceptance/src/plugin.yml")
    archiveFileName.set("CeBotaniaAcceptance.jar")
    destinationDirectory.set(layout.buildDirectory.dir("acceptance"))
}

val craftEnginePack = tasks.register<Zip>("craftEnginePack") {
    from("../pack")
    archiveFileName.set("CE-Botania-pack.zip")
    destinationDirectory.set(layout.buildDirectory.dir("libs"))
    val releaseVersion = project.version.toString()
    inputs.property("releaseVersion", releaseVersion)
    val manifest = layout.projectDirectory.file("../pack/pack.yml")
    doFirst {
        check("version: '$releaseVersion'" in manifest.asFile.readLines()) {
            "The CraftEngine pack version must match the plugin version $releaseVersion"
        }
    }
}

tasks.register<Zip>("releaseZip") {
    group = "distribution"
    description = "Test and package the plugin and matching CraftEngine resources for GitHub Releases."
    dependsOn(tasks.build)
    from(tasks.jar.flatMap { it.archiveFile })
    from(craftEnginePack.flatMap { it.archiveFile })
    from("../docs/部署说明.txt")
    archiveFileName.set("CE-Botania-${project.version}.zip")
    destinationDirectory.set(layout.projectDirectory.dir("../dist/ce-botania-latest"))
}
