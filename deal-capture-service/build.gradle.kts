description = "trade booker: captures accepted deals, builds the deal document (XML), hands it to settlement"

dependencies {
    implementation(project(":common:domain"))
    implementation(project(":common:chrono"))
    testImplementation(project(":common:conduit:conduit-inmem"))
}
