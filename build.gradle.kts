plugins {
    id("fabric-loom") version "1.17-SNAPSHOT"
}

// 이 스크립트는 노드(versions/<마인크래프트 버전>)마다 한 번씩 실행된다. sc = 그 노드의 Stonecutter.
val mcVersion: String = sc.current.version
val modVersion = property("mod_version") as String
val baseName = property("archives_base_name") as String
val lavaplayerVersion = property("lavaplayer_version") as String
val youtubeSourceVersion = property("youtube_source_version") as String

// MC 가 jackson / httpclient 를 동봉하지 않는 버전에서는 jar 에 직접 넣는다
val bundleJackson = sc.current.parsed < "1.21.2" || sc.current.parsed >= "1.21.11"
val bundleHttpClient = sc.current.parsed >= "1.21.11"

version = "$modVersion+mc$mcVersion"
base.archivesName = baseName

loom {
    splitEnvironmentSourceSets()

    mods {
        register("musiczone") {
            sourceSet(sourceSets["main"])
            sourceSet(sourceSets["client"])
        }
    }

    runConfigs.all {
        // 1.21.4 는 예전부터 쓰던 run/ 을 그대로, 다른 버전은 versions/<버전>/run (월드·설정이 섞이지 않게)
        if (mcVersion == "1.21.4") runDirectory = rootProject.file("run")
    }
}

repositories {
    mavenCentral()
    maven("https://maven.lavalink.dev/releases")
    maven("https://maven.lavalink.dev/snapshots")
    maven("https://maven.terraformersmc.com/releases")
}

// lavaplayer-natives(27MB)에서 배포 대상 플랫폼만 남긴 jar를 만들어 jar-in-jar로 넣는다.
// 유지: win-x86-64, darwin(유니버설: Intel+Apple Silicon), linux-x86-64, linux-aarch64
val lavaNativesCfg = configurations.detachedConfiguration(
    dependencies.create("dev.arbjerg:lavaplayer-natives:$lavaplayerVersion")
).apply { isTransitive = false }

val trimLavaNatives = tasks.register<Zip>("trimLavaNatives") {
    archiveFileName = "lavaplayer-natives-trimmed-$lavaplayerVersion.jar"
    destinationDirectory = layout.buildDirectory.dir("trimmed-natives")
    from(provider { zipTree(lavaNativesCfg.singleFile) }) {
        include("natives/win-x86-64/**")
        include("natives/darwin/**")
        include("natives/linux-x86-64/**")
        include("natives/linux-aarch64/**")
        include("META-INF/MANIFEST.MF")
    }
    from(rootProject.file("gradle/lavaplayer-natives.fabric.mod.json")) {
        rename { "fabric.mod.json" }
        expand("version" to lavaplayerVersion)
    }
}

dependencies {
    minecraft("com.mojang:minecraft:$mcVersion")
    mappings("net.fabricmc:yarn:${sc.properties["deps.yarn"]}:v2")
    modImplementation("net.fabricmc:fabric-loader:${property("loader_version")}")

    modImplementation("net.fabricmc.fabric-api:fabric-api:${sc.properties["deps.fabric_api"]}")

    // ModMenu: 선택 의존성. 설치돼 있으면 모드 목록의 설정 버튼으로 화면을 연다.
    modImplementation("com.terraformersmc:modmenu:${sc.properties["deps.modmenu"]}")

    // 오디오: lavaplayer + youtube-source (jar-in-jar로 번들, 아래 include 목록은 전이 의존성까지 수동 나열)
    implementation("dev.arbjerg:lavaplayer:$lavaplayerVersion")
    implementation("dev.lavalink.youtube:v2:$youtubeSourceVersion")

    // jar-in-jar. MC 가 이미 제공하는 jackson 2.13 / httpclient / httpcore / commons-* / slf4j 는 넣지 않는다
    // (MC 가 동봉하지 않는 버전만 아래 bundle* 로 추가).
    include("dev.arbjerg:lavaplayer:$lavaplayerVersion")
    include("dev.arbjerg:lava-common:$lavaplayerVersion")
    // lavaplayer-natives 는 아래 jar 블록에서 축소본을 META-INF/jars 에 직접 넣고 fabric.mod.json 의 jars 에 등록한다
    include("dev.lavalink.youtube:v2:$youtubeSourceVersion")
    include("dev.lavalink.youtube:common:$youtubeSourceVersion")
    include("com.grack:nanojson:1.7")
    include("org.mozilla:rhino:1.7.15")
    include("org.mozilla:rhino-engine:1.7.15")
    include("org.jsoup:jsoup:1.16.1")
    include("org.json:json:20240303")
    include("org.jetbrains:annotations:24.0.0")

    if (bundleJackson) {
        include("com.fasterxml.jackson.core:jackson-core:2.13.4")
        include("com.fasterxml.jackson.core:jackson-annotations:2.13.4")
        include("com.fasterxml.jackson.core:jackson-databind:2.13.4.2")
    }
    if (bundleHttpClient) {
        include("org.apache.httpcomponents:httpclient:4.5.14")
        include("org.apache.httpcomponents:httpcore:4.4.16")
        include("commons-logging:commons-logging:1.2")
    }

    // tryClient(아래) 가 배포 jar 와 함께 mods 로 넣는 것
    "productionRuntimeMods"("net.fabricmc.fabric-api:fabric-api:${sc.properties["deps.fabric_api"]}")
}

// 개발 실행도 프로덕션과 같은 jackson 2.13 을 쓰도록 고정 — 호환 문제를 개발 중에 발견하기 위함
configurations.all {
    resolutionStrategy {
        force("com.fasterxml.jackson.core:jackson-core:2.13.4")
        force("com.fasterxml.jackson.core:jackson-annotations:2.13.4")
        force("com.fasterxml.jackson.core:jackson-databind:2.13.4.2")
    }
}

java {
    withSourcesJar()
    // 툴체인은 지정하지 않는다: Gradle 을 돌리는 JDK(Stonecutter 가 25 이상을 요구)로 컴파일(release 21)·개발 실행한다.
}

tasks {
    withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.release = 21
    }

    processResources {
        val props = mapOf(
            "version" to modVersion,
            "minecraft" to sc.properties["mod.mc_compat"],
            "loader_min" to sc.properties["mod.loader_min"],
            "lavaplayer_version" to lavaplayerVersion,
        )
        inputs.properties(props)
        filteringCharset = "UTF-8"
        filesMatching("fabric.mod.json") { expand(props) }
    }

    jar {
        from(rootProject.file("LICENSE.txt")) {
            rename { "LICENSE_$baseName.txt" }
        }
        from(rootProject.file("THIRD_PARTY_NOTICES.md"))
        from(trimLavaNatives) {
            into("META-INF/jars")
        }
    }

    // 배포 jar 를 실제(난독화된) 게임에 끼워 띄운다. 개발 실행(runClient)과 달리 런처에서 돌리는 것과 같은 조건.
    // 실행 폴더는 build/try/<게임 버전>/ (일회용, 지워도 됨).
    register<net.fabricmc.loom.task.prod.ClientProductionRunTask>("tryClient") {
        group = "fabric"
        description = "배포 jar + Fabric API 만 넣은 일회용 클라이언트 실행"
        runDir = rootProject.layout.buildDirectory.dir("try/$mcVersion")
    }

    register<Copy>("buildAndCollect") {
        group = "build"
        description = "모드 jar 를 빌드해 build/libs/<모드 버전>/ 에 모은다"
        from(remapJar.flatMap { it.archiveFile })
        into(rootProject.layout.buildDirectory.dir("libs/$modVersion"))
    }
}
