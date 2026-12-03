description = "wires the core stack together on any conduit binding, used by the launcher and end to end tests"

dependencies {
    api(project(":market-making-core:deal-engine"))
    api(project(":deal-capture-service"))
    api(project(":simulators:upstream-sim"))
    api(project(":simulators:settlement-sim"))
    testImplementation(project(":common:conduit:conduit-inmem"))
}
