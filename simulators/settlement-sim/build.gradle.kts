description = "mock settlement: reads deal documents off the durable hand-off queue, plus the end of day style reconciler"

dependencies {
    implementation(project(":common:domain"))
    testImplementation(project(":common:conduit:conduit-inmem"))
}
