plugins {
    id("com.android.application") version "8.9.2" apply false
    id("org.jetbrains.kotlin.android") version "2.1.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.20" apply false
}

val externalBuildRoot = providers.gradleProperty("kyeq.buildRoot").orElse("D:/kyEQ-build/output")
allprojects {
    layout.buildDirectory.set(file("${externalBuildRoot.get()}/${if (path == ":") "root" else name}"))
}
