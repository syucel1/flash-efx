description = "mock upstream: publishes tiered core ladders as the quant repo will"

dependencies {
    implementation(project(":common:domain"))
    implementation(project(":common:chrono"))
    testImplementation(project(":common:conduit:conduit-inmem"))
}
