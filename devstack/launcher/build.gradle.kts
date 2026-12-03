description = "launcher: runs a turing-efx node (core stack + FIX gateway) on Chronicle Queue or in memory"

plugins {
    application
}

dependencies {
    implementation(project(":devstack:wiring"))
    implementation(project(":fix-client-gateway"))
    implementation(project(":common:conduit:conduit-chronicle"))
    implementation(project(":common:conduit:conduit-inmem"))
    implementation(libs.slf4j.api)
    runtimeOnly(libs.slf4j.simple)
    testImplementation(project(":simulators:fix-test-client"))
}

application {
    mainClass.set("com.turing.efx.launcher.EfxNodeMain")
    applicationDefaultJvmArgs = rootProject.extra["chronicleJvmArgs"] as List<String>
}
