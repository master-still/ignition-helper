plugins {
    `java-library`
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(17))
    }
}

val ignitionSdk = "8.3.11"

dependencies {
    // Provided by the Designer at runtime: compile only, nothing is bundled into the .modl.
    compileOnly("com.inductiveautomation.ignitionsdk:designer-api:$ignitionSdk")
    compileOnly("com.inductiveautomation.ignitionsdk:client-api:$ignitionSdk")
    compileOnly("com.inductiveautomation.ignitionsdk:ignition-common:$ignitionSdk")
    compileOnly("com.fifesoft:rsyntaxtextarea:3.3.4")
    compileOnly("org.slf4j:slf4j-api:2.0.12")
    // The Script Library editor is JIDE's CodeEditor. JIDE is commercial and bundled with Ignition,
    // not on a public repository: compile against the copy the Designer Launcher cached
    // (override the folder with -PdesignerJars=<folder>).
    val designerJars = (findProperty("designerJars") as String?)
        ?: "${System.getProperty("user.home")}/.ignition/cache/resources/platform"
    compileOnly(fileTree(designerJars) { include("**/jide-editor-*.jar", "**/jide-common-*.jar") })
}

// Self-tests of the pure logic (indent guard, function parsing, fuzzy matching): a plain main,
// no test library. Runs with `gradlew check` / `gradlew build`.
val selfTest by tasks.registering(JavaExec::class) {
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("community.ignitionhelper.SelfTest")
    val sample = rootProject.file("../tests/indent-sample.py")
    if (sample.exists()) args(sample.absolutePath)
}
tasks.named("check") { dependsOn(selfTest) }
