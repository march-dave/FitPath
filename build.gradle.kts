plugins {
    kotlin("jvm") version "2.3.21"
    id("com.android.application") version "9.2.1" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.21" apply false
    application
}

repositories { mavenCentral() }

dependencies { testImplementation("junit:junit:4.13.2") }

kotlin { jvmToolchain(17) }

application { mainClass.set("fitpath.DemoKt") }

tasks.register<JavaExec>("studio") {
    group = "application"
    description = "Launch the interactive FitPath desktop simulator"
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("fitpath.desktop.DesktopKt")
    if (System.getProperty("os.name").startsWith("Mac")) jvmArgs("-Xdock:name=FitPath")
}

tasks.test {
    systemProperty("java.awt.headless", "true")
}

tasks.register<Exec>("macApp") {
    group = "distribution"
    description = "Package a macOS app with local Vision hand tracking"
    dependsOn("installDist")
    val input = layout.buildDirectory.dir("install/FitPath/lib")
    val destination = layout.buildDirectory.dir("mac")
    val icon = layout.projectDirectory.file("packaging/macos/FitPath.icns")
    inputs.dir(input)
    inputs.file(icon)
    inputs.file("packaging/macos/HandVision.mm")
    inputs.file("packaging/macos/package-hands.sh")
    outputs.dir(destination.map { it.dir("FitPath Hands.app") })
    val jdk = javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(17)) }
    doFirst {
        check(System.getProperty("os.name").startsWith("Mac")) { "macApp requires macOS" }
        val folder = destination.get().asFile
        val generated = folder.resolve("FitPath Hands.app")
        if (generated.exists()) check(generated.deleteRecursively()) { "Cannot replace $generated" }
        commandLine("/bin/bash", "packaging/macos/package-hands.sh",
            jdk.get().metadata.installationPath.asFile, folder, input.get().asFile, icon.asFile)
    }
}
