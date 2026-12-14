group = "com.ecom"
version = "0.0.1-SNAPSHOT"
description = "provision"

plugins {
    id("java-library")
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

dependencies {
    // api: services that use this library also compile against the core event contracts and Kafka types.
    api(project(":core"))
    implementation("org.flywaydb:flyway-core:12.6.1")
    runtimeOnly("org.flywaydb:flyway-database-postgresql:12.6.1")
    compileOnly("org.projectlombok:lombok:1.18.46")
    annotationProcessor("org.projectlombok:lombok:1.18.46")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
}

tasks.withType<Test> {
    useJUnitPlatform()
}
