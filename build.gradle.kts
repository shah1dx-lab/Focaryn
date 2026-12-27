plugins {
    id("com.android.application") version "8.5.2" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    // Compose compiler plugin: same version as Kotlin (Kotlin 2.0 and later ship it with the compiler).
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
}
