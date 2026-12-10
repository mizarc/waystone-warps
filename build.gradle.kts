import java.math.BigDecimal
import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm") version "2.3.0"
    id("com.gradleup.shadow") version "9.3.1"
    kotlin("plugin.serialization") version "2.3.0"
    // Only added to get compile-time access to net.minecraft.* internals for
    // FixedAnvilInventoryImpl (see dev.mizarc.waystonewarps.compat.anvil). If IF ships an
    // upstream fix for its 26.1+ anvil GUI bug, this plugin and the dev bundle dependency below
    // can be removed again.
    id("io.papermc.paperweight.userdev") version "2.0.0-beta.21"
    // Test coverage (report on every test run; the minimum is -PcovMin, default 0 = never fails).
    jacoco
    // Mutation testing: only applied with -PwithPit (see the end of this file). UNVERIFIED version.
    id("info.solidsoft.pitest") version "1.19.0-rc.1" apply false
}

group = providers.gradleProperty("projectGroup").get()
version = providers.gradleProperty("projectVersion").get()

val localPropertiesProvider = providers.fileContents(layout.projectDirectory.file("local.properties"))
    .asText
    .map { content ->
        Properties().apply { load(content.reader()) }
    }

fun getProperty(key: String): String {
    return localPropertiesProvider
        .map { it.getProperty(key) }
        .orElse(providers.gradleProperty(key))
        .getOrElse("")
}

repositories {
    mavenLocal()
    mavenCentral()
    maven {
        name = "papermc"
        url = uri("https://repo.papermc.io/repository/maven-public/")
    }
    maven {
        url = uri("https://repo.aikar.co/content/groups/aikar/")
    }
    maven {
        name = "Multiverse"
        url = uri("https://repo.onarandombox.com/public")
    }
    maven {
        url = uri("https://jitpack.io")
    }
    maven {
        name = "bluecolored"
        url = uri("https://repo.bluecolored.de/releases")
    }
    maven {
        name = "dynmap"
        url = uri("https://repo.mikeprimm.com")
        content {
            includeGroup("us.dynmap")
        }
    }
    // Pl3xMap is published on Modrinth's Maven, which only serves the maven.modrinth group
    exclusiveContent {
        forRepository {
            maven {
                name = "modrinth"
                url = uri("https://api.modrinth.com/maven")
            }
        }
        filter {
            includeGroup("maven.modrinth")
        }
    }
    maven {
        name = "opencollab"
        url = uri("https://repo.opencollab.dev/main/")
    }
    maven {
        name = "enginehub"
        url = uri("https://maven.enginehub.org/repo/")
        content {
            includeGroup("com.sk89q.worldguard")
            includeGroup("com.sk89q.worldedit")
            includeGroupByRegex("org\\.enginehub.*")
        }
    }
    maven {
        name = "placeholderapi"
        url = uri("https://repo.extendedclip.com/releases/")
        content {
            includeGroup("me.clip")
        }
    }
}

// Puts Paper/Bukkit (compileOnly) on the test classpath for the tests in src/test/.../bukkitcp/.
// If this breaks the test build, delete this block and the bukkitcp/ test folders.
configurations.testImplementation { extendsFrom(configurations.compileOnly.get()) }

dependencies {
    testImplementation("org.xerial:sqlite-jdbc:3.47.1.0")
    testImplementation("com.zaxxer:HikariCP:7.0.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    testImplementation(kotlin("test"))
    // Only used by the tests that run against a real server (see RealMySqlTests.kt); skipped without WW_TEST_MYSQL_HOST
    testRuntimeOnly("com.mysql:mysql-connector-j:9.1.0")
    testRuntimeOnly("org.mariadb.jdbc:mariadb-java-client:3.5.1")
    compileOnly("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    paperweight.paperDevBundle("26.2.build.+")
    compileOnly("org.jetbrains.kotlin:kotlin-stdlib:2.3.0")
    compileOnly("io.insert-koin:koin-core-jvm:4.1.1")
    implementation("co.aikar:idb-core:1.0.0-SNAPSHOT")
    implementation("co.aikar:acf-paper:0.5.1-SNAPSHOT")
    compileOnly("com.zaxxer:HikariCP:7.0.2")
    implementation("com.github.stefvanschie.inventoryframework:IF:0.12.0")
    compileOnly("com.github.MilkBowl:VaultAPI:1.7.1")
    compileOnly("me.xdrop:fuzzywuzzy:1.4.0")
    compileOnly("org.mvplugins.multiverse.inventories:multiverse-inventories:5.3.5")
    compileOnly("com.github.TownyAdvanced:Towny:0.102.0.13")
    compileOnly("de.bluecolored:bluemap-api:2.7.6")
    compileOnly("us.dynmap:DynmapCoreAPI:3.7-beta-6")
    compileOnly("xyz.jpenilla:squaremap-api:1.4.4")
    compileOnly("maven.modrinth:pl3xmap:26.2-556")
    compileOnly("org.geysermc.floodgate:api:2.2.2-SNAPSHOT")
    compileOnly("org.geysermc.geyser:api:2.11.2-SNAPSHOT")
    implementation("org.bstats:bstats-bukkit:3.2.1")
    compileOnly("com.sk89q.worldguard:worldguard-bukkit:7.0.17")
    compileOnly("com.sk89q.worldedit:worldedit-bukkit:7.4.1")
    compileOnly("me.clip:placeholderapi:2.11.6")
    // Plan extension API (Jitpack repo above). If this does not resolve, try instead:
    // compileOnly("maven.modrinth:plan:5.7+build.3306")
    compileOnly("com.github.plan-player-analytics:Plan:5.7.3306")
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

kotlin {
    jvmToolchain(25)
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_25)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(25)
}

tasks.test {
    useJUnitPlatform()
    // Silences the JVM's restricted-method warning from jline, which the Paper test classpath loads.
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    // Loop multiplier read by the stress tests (nightly passes -PwwRepeat=50).
    systemProperty("ww.repeat", providers.gradleProperty("wwRepeat").getOrElse("1"))
    finalizedBy(tasks.jacocoTestReport)
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showCauses = true
        showStackTraces = true
    }
}

tasks.shadowJar {
    archiveClassifier = null
    relocate("com.github.stefvanschie.inventoryframework", "dev.mizarc.waystonewarps.inventoryframework")
    relocate("org.bstats", "dev.mizarc.waystonewarps.libs.bstats")
    manifest {
        attributes("paperweight-mappings-namespace" to "mojang")
    }
}

tasks.processResources {
    val realName = rootProject.name
    val realVersion = project.version.toString()

    // Ensure Gradle re-runs this task if the version changes
    inputs.property("name", realName)
    inputs.property("version", realVersion)

    filesMatching("plugin.yml") {
        filter { line ->
            when {
                line.trim().startsWith("name:") -> "name: $realName"
                line.trim().startsWith("version:") -> "version: $realVersion"
                else -> line
            }
        }
    }
}

tasks.register<Copy>("deploy") {
    dependsOn(tasks.shadowJar)
    from(layout.buildDirectory.dir("libs"))
    into(getProperty("plugin.server.path"))
    rename { fileName -> "${rootProject.name}-${version}.jar" }
    duplicatesStrategy = DuplicatesStrategy.INCLUDE
    doFirst {
        logger.lifecycle("Target deployment path: ${getProperty("plugin.server.path")}")
    }
}

tasks.build {
    dependsOn(tasks.shadowJar)
}

paperweight {
    javaLauncher = javaToolchains.launcherFor {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

// ---------- CI harness plugin (H7) ----------
// A second, CI-only plugin (src/ciHarness) that drives real-server scenarios. It is NOT part of the release: it builds to
// build/ci/WaystonesCiHarness.jar, never build/libs, and is never shaded (ci/jar_sanity.sh checks the release jar has no harness class).
val ciHarness = sourceSets.create("ciHarness") {
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
}
configurations.named(ciHarness.compileOnlyConfigurationName) {
    extendsFrom(configurations.compileOnly.get(), configurations.implementation.get())
}

tasks.register<Jar>("ciHarnessJar") {
    group = "verification"
    description = "Builds the CI-only harness plugin (build/ci/WaystonesCiHarness.jar)."
    from(ciHarness.output)   // only the harness' own classes and plugin.yml, not the main output
    archiveFileName.set("WaystonesCiHarness.jar")
    destinationDirectory.set(layout.buildDirectory.dir("ci"))
    manifest {
        attributes("paperweight-mappings-namespace" to "mojang")
    }
}

// ---------- Coverage (JaCoCo) ----------
jacoco {
    toolVersion = "0.8.14" // first version that reads Java 25 class files
}

// Only the pure layers count: domain and application.
val coveredClasses = listOf("dev/mizarc/waystonewarps/domain/**", "dev/mizarc/waystonewarps/application/**")

tasks.jacocoTestReport {
    dependsOn(tasks.test)
    reports {
        xml.required.set(true)
        html.required.set(true)
    }
}

// Minimum line coverage in percent from -PcovMin=NN (default 0, so nothing fails until the owner sets it).
// Run on purpose: ./gradlew jacocoTestCoverageVerification -PcovMin=70
tasks.jacocoTestCoverageVerification {
    dependsOn(tasks.test)
    classDirectories.setFrom(files(classDirectories.files.map { dir -> fileTree(dir) { include(coveredClasses) } }))
    violationRules {
        rule {
            limit {
                counter = "LINE"
                value = "COVEREDRATIO"
                minimum = providers.gradleProperty("covMin").map { BigDecimal(it).divide(BigDecimal(100)) }
                    .getOrElse(BigDecimal.ZERO)
            }
        }
    }
}

// ---------- Mutation testing (PIT), only with -PwithPit ----------
if (providers.gradleProperty("withPit").isPresent) {
    apply(plugin = "info.solidsoft.pitest")
    extensions.configure<info.solidsoft.gradle.pitest.PitestPluginExtension>("pitest") {
        // PIT before 1.20.5 cannot read Java 25 class files (ASM: "Unsupported class file major version 69"); 1.20.5 has ASM 9.9, 1.20.6 fixes a slowdown
        pitestVersion.set("1.20.6")
        junit5PluginVersion.set("1.2.1")
        targetClasses.set(listOf(
            "dev.mizarc.waystonewarps.domain.*",
            "dev.mizarc.waystonewarps.application.actions.cost.*",
            "dev.mizarc.waystonewarps.infrastructure.services.PermissionNodes",
            "dev.mizarc.waystonewarps.infrastructure.services.PermissionWarp*"
        ))
        threads.set(2)
        outputFormats.set(listOf("HTML", "XML"))
        timestampedReports.set(false)
    }
}
