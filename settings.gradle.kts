pluginManagement {
    repositories {
        google()
        // 插件及其传递依赖使用镜像，避免插件门户重定向到受限的 Central 地址。
        maven {
            name = "AliyunCentral"
            url = uri("https://maven.aliyun.com/repository/central")
        }
        maven {
            name = "AliyunGradlePlugin"
            url = uri("https://maven.aliyun.com/repository/gradle-plugin")
        }
        // 兜底：阿里云 gradle-plugin 镜像缺 kotlin-kapt 2.2.21 等较新插件，
        // 没有插件门户时 CI（无本地缓存）会在配置阶段直接失败。
        gradlePluginPortal()
        mavenCentral()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven {
            name = "AliyunCentral"
            url = uri("https://maven.aliyun.com/repository/central")
        }
        maven { url = uri("https://jitpack.io") }
        maven { url = uri("https://dl.bintray.com/rikkaw/Shizuku") }
        maven { url = uri("https://api.xposed.info/") }
        maven { url = uri("https://oss.sonatype.org/content/repositories/snapshots") }
    }
}

rootProject.name = "Operit"
include(":app")
include(":terminal")
project(":terminal").projectDir = file("modules/terminal")
include(":mnn")
project(":mnn").projectDir = file("modules/llm/mnn")
include(":llama")
project(":llama").projectDir = file("modules/llm/llama")
include(":showerclient")
project(":showerclient").projectDir = file("modules/showerclient")
include(":quickjs")
project(":quickjs").projectDir = file("modules/quickjs")
include(":a2ui-compat")
project(":a2ui-compat").projectDir = file("modules/a2ui-compat")
include(":material-icons-subset")
project(":material-icons-subset").projectDir = file("modules/material-icons-subset")
