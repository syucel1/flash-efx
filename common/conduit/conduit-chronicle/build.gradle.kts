description = "conduit: Chronicle Queue binding, the phase 1 transport"

dependencies {
    api(project(":common:conduit:conduit-api"))
    implementation(libs.chronicle.queue)
    implementation(libs.slf4j.api)
    testRuntimeOnly(libs.slf4j.simple)
}
