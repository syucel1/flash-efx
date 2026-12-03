description = "quote engine: band graph, distribution graph, safety gate, stream subscriptions, quote cache, dispatch"

dependencies {
    api(project(":common:domain"))
    api(project(":common:refdata-client"))
    api(project(":common:chrono"))
    testImplementation(project(":common:conduit:conduit-inmem"))
}
