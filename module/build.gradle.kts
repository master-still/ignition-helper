// Master Ignition Helper: Designer-only module, built with Inductive Automation's module-tools
// plugin. `gradlew build` makes a .modl under build/ (see README.md for signing and installing).
plugins {
    id("io.ia.sdk.modl") version "0.5.0"
}

allprojects {
    version = "1.0.22"
    group = "community.ignitionhelper"
}

ignitionModule {
    fileName.set("master-ignition-helper")
    name.set("Master Ignition Helper")
    id.set("community.master-ignition-helper")
    moduleVersion.set("${project.version}")
    moduleDescription.set(
        "Keyboard shortcuts for the Designer: switch editor tabs, quick-open any resource by name, " +
        "go to function, and a tabs/spaces check before saving."
    )
    requiredIgnitionVersion.set("8.3.0")
    requiredFrameworkVersion.set("8")
    freeModule.set(true)
    // Shown by the gateway on install (the license agreement step after the certificate):
    // a plain summary of what the module does, and the terms.
    license.set("license.html")

    projectScopes.putAll(mapOf(":designer" to "D"))
    hooks.putAll(mapOf("community.ignitionhelper.DesignerHook" to "D"))

    // Signed when the module-tools signing properties are set (put them in your user-level
    // ~/.gradle/gradle.properties, never in this project): ignition.signing.keystoreFile,
    // ignition.signing.keystorePassword, ignition.signing.certFile (a .p7b chain),
    // ignition.signing.certAlias, ignition.signing.certPassword. Without them the .modl is
    // unsigned. (The local build, build-local.ps1, signs with signing\ instead.)
    skipModlSigning.set(!project.hasProperty("ignition.signing.keystoreFile"))
}
