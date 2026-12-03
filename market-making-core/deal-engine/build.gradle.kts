description = "deal engine: order intake, vetting lanes, circuit breakers, hold window, accept / reject"

dependencies {
    api(project(":market-making-core:quote-engine"))
    testImplementation(project(":common:conduit:conduit-inmem"))
}
