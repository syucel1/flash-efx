description = "fix-client-gateway: direct FIX 4.4 sessions with clients, streaming prices and orders"

dependencies {
    api(project(":common:domain"))
    api(project(":common:refdata-client"))
    implementation(project(":common:chrono"))
    api(libs.quickfixj.core)
    api(libs.quickfixj.fix44)
    implementation(libs.slf4j.api)
    testImplementation(project(":common:conduit:conduit-inmem"))
    testRuntimeOnly(libs.slf4j.simple)
}
