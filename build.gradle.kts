plugins {
    application
    id("io.freefair.lombok") version "9.8.3"
}

repositories {
    mavenCentral()
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

application {
    mainClass.set("org.example.Main")
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("org.assertj:assertj-core:3.27.7")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

val exampleSource = file("src/test/native/example.c")
val exampleLibrary = layout.buildDirectory.file("native/${System.mapLibraryName("example")}").get().asFile
val nativeAccess = "--enable-native-access=ALL-UNNAMED"

val buildExample = tasks.register<Exec>("buildExample") {
    group = "build"
    description = "Compile the example library with Clang"
    inputs.file(exampleSource)
    outputs.file(exampleLibrary)
    val shared = if (System.getProperty("os.name").startsWith("Mac")) "-dynamiclib" else "-shared"
    commandLine("clang", "-std=c11", shared, "-fPIC", exampleSource, "-o", exampleLibrary)
}

tasks.test {
    dependsOn(buildExample)
    inputs.file(exampleLibrary)
    systemProperty("example.library", exampleLibrary.absolutePath)
    jvmArgs(nativeAccess)
    useJUnitPlatform()
    testLogging {
        events("passed", "skipped", "failed")
    }
}

tasks.named<JavaExec>("run") {
    dependsOn(buildExample)
    systemProperty("example.library", exampleLibrary.absolutePath)
    jvmArgs(nativeAccess)
}
