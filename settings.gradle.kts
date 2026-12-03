rootProject.name = "turing-efx"

include(
    "common:conduit:conduit-api",
    "common:conduit:conduit-inmem",
    "common:conduit:conduit-chronicle",
    "common:chrono",
    "common:domain",
    "common:refdata-client",
    "simulators:upstream-sim",
    "simulators:settlement-sim",
    "simulators:fix-test-client",
    "market-making-core:quote-engine",
    "market-making-core:deal-engine",
    "deal-capture-service",
    "fix-client-gateway",
    "devstack:wiring",
    "devstack:launcher",
)
