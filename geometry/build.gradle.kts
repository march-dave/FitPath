plugins { kotlin("jvm") }

repositories { mavenCentral() }

kotlin {
    jvmToolchain(17)
    sourceSets.main {
        kotlin.srcDir("../src/main/kotlin")
        kotlin.include("fitpath/*.kt")
        kotlin.exclude("fitpath/Demo.kt")
    }
}
