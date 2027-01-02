import groovy.json.JsonSlurper

plugins {
    java
}

group = "net.bailanya"
version = "1.0.9-r2"

// 编译期依赖全部 compileOnly：运行时由 CraftEngine 插件与 Paper 提供。
val craftEngineVersion = "26.12.1"
repositories {
    mavenCentral()
    maven("https://repo.momirealms.net/releases/") { content { includeGroup("net.momirealms") } }
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:26.3.build.9-alpha")
    compileOnly("net.momirealms:craft-engine-core:$craftEngineVersion")
    compileOnly("net.momirealms:craft-engine-bukkit:$craftEngineVersion")
    compileOnly("net.momirealms:craft-engine-bukkit-proxy:$craftEngineVersion")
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

// Only method/field signatures for the 26.3 native spawner bridge. Neither JAR ships these stubs.
val spawnerApi = sourceSets.create("spawnerApi")
sourceSets.main.get().compileClasspath += spawnerApi.output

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
    from("src/main/resources/data/retired_blocks.json") { into("fixtures") }
    from("../tools/acceptance/src/plugin.yml")
    archiveFileName.set("CeBotaniaAcceptance.jar")
    destinationDirectory.set(layout.buildDirectory.dir("acceptance"))
}

val craftEnginePack = tasks.register<Zip>("craftEnginePack") {
    val migrationFile = file("src/main/resources/data/retired_blocks.json")
    inputs.file(migrationFile)
    val groups = JsonSlurper().parse(migrationFile) as Map<*, *>
    val retired = groups.values.flatMap { it as List<*> }.toSet()
    // Keep upstream generation inputs in the checkout. Ship only active block families.
    val assets = "resourcepack/assets/botania/"
    val blockAssets = setOf("blockstates", "models/block", "models/item", "textures/block", "textures/item")
    from("../pack") {
        includeEmptyDirs = false
        exclude(
            "configuration/blocks/_core_overrides.txt", "configuration/blocks/_flower_ids.txt",
            // The lexicon bakes island previews into its atlases. Vanilla cannot load the mod's flower loader.
            "${assets}models/block/islands/**", "${assets}models/block/shapes/miniisland.json",
            "${assets}textures/block/island_top.png", "${assets}textures/block/island_side.png",
            "${assets}items/gaia_shadow.json", // CE generates this selector from generated_items.yml.
            "${assets}textures/working_files/**",
            "${assets}textures/gui/entries/azulejos_*.png",
            "${assets}textures/gui/entries/metamorphic_stones_*.png",
            "${assets}textures/gui/entries/elven_garde*.png",
            "${assets}textures/gui/toff.png", "${assets}textures/gui/paper.png",
            "${assets}textures/gui/paper_left.png", "${assets}textures/gui/lexicon.png",
            "${assets}textures/misc/babylon.png"
        )
        eachFile {
            val folder = path.removePrefix(assets).substringBeforeLast('/')
            if (folder in blockAssets) {
                val stem = name.substringBefore('.')
                if ("floating_" in stem || stem in retired || stem == "corporea_double_slab" ||
                    stem.indices.any { stem[it] == '_' && stem.substring(0, it) in retired }) {
                    exclude()
                }
            }
        }
    }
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

// The normal JAR never contains the server pack. AutoPack embeds the exact distribution ZIP.
val autoPackJar = tasks.register<Jar>("autoPackJar") {
    group = "build"
    from(sourceSets.main.get().output)
    from(craftEnginePack.flatMap { it.archiveFile }) { into("cebotania") }
    archiveFileName.set("CE-Botania-${project.version}-AutoPack.jar")
}
tasks.assemble { dependsOn(autoPackJar) }

val floatingFile = layout.buildDirectory.file("libs/CE-Botania-floating-furniture.zip")
val floatingPack = tasks.register<Exec>("floatingPack") {
    group = "distribution"
    inputs.files(fileTree("../tools") { include("*.py") }, "../pack/pack.yml",
        "../pack/resourcepack/assets/botania/lang", "../pack/resourcepack/assets/botania/models/block",
        "../pack/resourcepack/assets/botania/textures/block", "src/main/resources/data/tags.json")
    outputs.file(floatingFile)
    commandLine("python3", "-B", "../tools/gen_floating_furniture.py")
}

fun Zip.distribution(suffix: String) {
    group = "distribution"
    dependsOn(tasks.build, floatingPack)
    from(floatingFile)
    from("../部署说明.txt")
    archiveFileName.set("CE-Botania-${project.version}$suffix.zip")
    destinationDirectory.set(layout.projectDirectory.dir("../dist/ce-botania-latest"))
}

val autoPackReleaseZip = tasks.register<Zip>("autoPackReleaseZip") {
    distribution("-AutoPack")
    from(autoPackJar.flatMap { it.archiveFile })
}
tasks.register<Zip>("releaseZip") {
    description = "Build the manual and self-extracting CraftEngine distributions."
    distribution("")
    dependsOn(autoPackReleaseZip)
    from(tasks.jar.flatMap { it.archiveFile })
    from(craftEnginePack.flatMap { it.archiveFile })
}
