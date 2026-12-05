pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
        maven("https://maven.fabricmc.net/") { name = "Fabric" }
        maven("https://maven.kikugie.dev/releases") { name = "KikuGie Releases" }
    }
}

plugins {
    // 한 소스에서 마인크래프트 버전별 jar 를 만든다 (https://stonecutter.kikugie.dev)
    id("dev.kikugie.stonecutter") version "0.10.1"
    // 컴파일용 JDK 21 이 없을 때 자동으로 받아 온다
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

stonecutter {
    create(rootProject) {
        // 노드 = 빌드 기준 버전. 각 jar 가 받는 범위는 stonecutter.properties.toml 의 mod.mc_compat
        versions("1.21.1", "1.21.3", "1.21.4", "1.21.5", "1.21.8", "1.21.10", "1.21.11")
        // 저장소에 커밋하는 소스의 기준 버전
        vcsVersion = "1.21.4"
    }
}

rootProject.name = "musiczone"
