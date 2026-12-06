// Root project aggregator for Rinha for Android.
// Delegates standard Gradle lifecycle and module packaging tasks to :module.

tasks.register("clean") {
    dependsOn(":module:clean")
}

tasks.register("check") {
    dependsOn(":module:check")
}

tasks.register("test") {
    dependsOn(":module:testModuleLogic")
}

tasks.register("testModuleLogic") {
    dependsOn(":module:testModuleLogic")
}

tasks.register("moduleApk") {
    dependsOn(":module:moduleApk")
}

tasks.register("verifyModuleApk") {
    dependsOn(":module:verifyModuleApk")
}

tasks.register("assemble") {
    dependsOn(":module:moduleApk")
}

tasks.register("build") {
    dependsOn(":module:verifyModuleApk")
}
