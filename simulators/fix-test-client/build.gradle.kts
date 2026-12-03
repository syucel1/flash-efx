description = "FIX test client: logs on, subscribes to a stream, hits prices, prints executions"

plugins {
    application
}

dependencies {
    implementation(project(":fix-client-gateway"))
    implementation(libs.slf4j.api)
    runtimeOnly(libs.slf4j.simple)
}

application {
    mainClass.set("com.turing.efx.sim.fixclient.FixTestClientMain")
}
