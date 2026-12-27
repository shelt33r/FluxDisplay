plugins {
    `java-library`
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

sourceSets {
    val sdkShim by creating
    named("main") {
        compileClasspath += sdkShim.output
    }
}
