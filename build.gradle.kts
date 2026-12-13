/*
 * Super Resolution
 * Copyright (c) 2025. 187J3X1-114514
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

import groovy.json.JsonSlurper
import net.neoforged.nfrtgradle.CreateMinecraftArtifacts
import utils.CurseForgeUploader
import utils.ModrinthUploader
import utils.ReleaseMod
import utils.ReleasePlan
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader

private val consoleReader = BufferedReader(InputStreamReader(System.`in`))

plugins {
    id("net.neoforged.moddev") version "2.0.150" apply false
    id("net.fabricmc.fabric-loom") version "1.20.1" apply false
    id("net.fabricmc.fabric-loom-remap") version "1.20.1" apply false
    id("multiversion")
    id("multiversion-neoform")
}

// Loader plugins can write their final JAR directly to build/libs (e.g. Forge reobfJar).
// Isolate the whole nested build from the archives in use by a development client.
val nestedOutput = "build/multiversion"
allprojects {
    group = rootProject.group
    if (providers.gradleProperty("sr.nestedBuild").orNull == "true" && this != rootProject && name != "native") {
        layout.buildDirectory.set(layout.projectDirectory.dir(nestedOutput))
    }

    val gradleExtra = gradle.extensions.extraProperties
    val isDev = (gradleExtra.properties["isDev"] as? Boolean) == true
    val isVulkan = (gradleExtra.properties["isVulkan"] as? Boolean) == true

    if (isDev) {
        val gitCommitHash = providers.exec {
            commandLine("git", "rev-parse", "--short", "HEAD")
        }.standardOutput.asText.get().trim()
        version = "${rootProject.property("mod_version")}+dev.${gitCommitHash}.${if (isVulkan) "vulkan" else "opengl"}"
    } else {
        version = "${rootProject.property("mod_version")}+${if (isVulkan) "vulkan" else "opengl"}"
    }

    repositories {
        // Loom publishes remapped mods to a local Maven repository. Never probe remote
        // repositories for these synthetic coordinates, including in Wisteria builds.
        withType<MavenArtifactRepository>().configureEach {
            if (url.scheme == "https" || url.scheme == "http") {
                val host = url.host
                content {
                    excludeGroupByRegex("remapped[.].*")
                    when (host) {
                        "maven.parchmentmc.org" -> includeGroup("org.parchmentmc.data")
                        "libraries.minecraft.net" -> {
                            excludeGroupByRegex("net[.]fabricmc([.].*)?")
                            excludeGroup("commons-io")
                        }
                    }
                }
            }
        }
        mavenCentral()
        maven(url = "https://maven.neoforged.net/releases")
        maven(url = "https://maven.architectury.dev/")
        maven(url = "https://maven.nucleoid.xyz/")
        maven(url = "https://maven.shedaniel.me/")
        maven(url = "https://maven.neoforged.net/releases")
        maven(url = "https://libraries.minecraft.net")
        maven(url = "https://maven.fabricmc.net/")
        maven(url = "https://maven.parchmentmc.org/")
        maven(url = "https://maven.blamejared.com")
    }

    if (project.name != "native") {
        // On Linux, NeoForm's decompile step spawns Vineflower with only -Xmx4G, which
        // OOMs on modern Minecraft. Route the tool JVM through a wrapper that raises the
        // heap. MDG sets `toolsJavaExecutable` from its tools toolchain in the task's
        // registration action, so we override it with a `named(...).configure` action,
        // which runs after the registration action and thus wins the last-write.
        if (System.getProperty("os.name").contains("linux", ignoreCase = true)) {
            val toolWrapper = rootProject.file("script/java_tool_wrapper.sh")
            plugins.withId("net.neoforged.moddev") {
                afterEvaluate {
                    // Configure after registration (create$8 already ran during MDG's
                    // afterEvaluate) so this set wins the last-write over MDG's toolchain.
                    tasks.withType(CreateMinecraftArtifacts::class.java).forEach {
                        it.toolsJavaExecutable.set(toolWrapper.absolutePath)
                    }
                }
            }
        }

        tasks.withType(JavaCompile::class.java).configureEach {
            inputs.file(rootProject.layout.projectDirectory.file("build.properties"))
                .withPropertyName("manifoldDefines").withPathSensitivity(PathSensitivity.RELATIVE)
            options.release.set((rootProject.extra["versionConfig"] as multiversion.VersionConfig).common.javaVersion)
            options.compilerArgs.add("-Xplugin:Manifold")
            options.encoding = "UTF-8"
            options.isFork = true
            // One forked javac per concurrent compile task, so this multiplies by
            // org.gradle.workers.max. Keep the product well under physical RAM.
            options.forkOptions.memoryMaximumSize = "2g"
        }

        dependencies {
            configurations.configureEach {
                // Mojang 修订版沿用 Minecraft 元数据，保留 FreeType 等模块各自的版本。
                if ((rootProject.extra["versionConfig"] as multiversion.VersionConfig).common.lwjglVersion.endsWith("-mojang")) {
                    return@configureEach
                }
                resolutionStrategy {
                    force("org.lwjgl:lwjgl:${(rootProject.extra["versionConfig"] as multiversion.VersionConfig).common.lwjglVersion}")
                    force("org.lwjgl:lwjgl-glfw:${(rootProject.extra["versionConfig"] as multiversion.VersionConfig).common.lwjglVersion}")
                    force("org.lwjgl:lwjgl-opengl:${(rootProject.extra["versionConfig"] as multiversion.VersionConfig).common.lwjglVersion}")
                    force("org.lwjgl:lwjgl-vulkan:${(rootProject.extra["versionConfig"] as multiversion.VersionConfig).common.lwjglVersion}")
                    force("org.lwjgl:lwjgl-openal:${(rootProject.extra["versionConfig"] as multiversion.VersionConfig).common.lwjglVersion}")
                    force("org.lwjgl:lwjgl-stb:${(rootProject.extra["versionConfig"] as multiversion.VersionConfig).common.lwjglStbVersion}")
                    force("org.lwjgl:lwjgl-jemalloc:${(rootProject.extra["versionConfig"] as multiversion.VersionConfig).common.lwjglVersion}")
                    force("org.lwjgl:lwjgl-tinyfd:${(rootProject.extra["versionConfig"] as multiversion.VersionConfig).common.lwjglVersion}")
                    force("org.lwjgl:lwjgl-freetype:${(rootProject.extra["versionConfig"] as multiversion.VersionConfig).common.lwjglVersion}")
                }
            }
        }

        afterEvaluate {
            dependencies {
                annotationProcessor("systems.manifold:manifold-preprocessor:${rootProject.property("manifold_version")}")
            }
        }
    }
}

val srConfigsDir = file("$rootDir/configs")
val selectedMods = ReleaseMod.select(providers.gradleProperty("sr.mods").getOrElse("sr"))
val buildsSr = ReleaseMod.SR in selectedMods
val buildsWisteria = ReleaseMod.WISTERIA in selectedMods
if (buildsWisteria && findProject(":wisteria-common") == null) {
    throw GradleException("Initialize Wisteria with `git submodule update --init -- modules/wisteria`.")
}
val nativeBuildTaskPath = ":native:buildNative"
val cleanBuildJars = tasks.register<Delete>("cleanBuildJars") {
    group = "build"
    description = "Clear the selected mods' output directories"
    delete(selectedMods.map { file(it.outputDir) })
}

fun loadVersionConfig(configFile: File): Map<*, *> {
    return JsonSlurper().parse(configFile) as Map<*, *>
}

fun normalizeTaskSuffix(versionName: String): String {
    return versionName.replace(Regex("[^A-Za-z0-9_]"), "_")
}

fun normalizePlatforms(config: Map<*, *>): List<String> {
    val common = config["common"] as? Map<*, *> ?: return emptyList()
    val platforms = common["platforms"] as? List<*> ?: emptyList<Any?>()
    return platforms.mapNotNull { it?.toString()?.trim() }.filter { it.isNotBlank() }
}

val collectTaskByVersion = linkedMapOf<String, String>()

if (srConfigsDir.exists()) {
    val configFiles =
        srConfigsDir.listFiles()?.filter { it.name.endsWith(".json") }?.sortedBy { it.name } ?: emptyList()

    configFiles.forEach { configFile ->
        val versionName = configFile.name.substringBeforeLast('.')
        val config = loadVersionConfig(configFile)
        val skipBuild = (config["skip_build"] as? Boolean) ?: false
        if (skipBuild) {
            return@forEach
        }

        val platforms = normalizePlatforms(config)
        val artifactMc = requireNotNull((config["common"] as Map<*, *>)["mod_artifact_minecraft_ver"])
        val suffix = normalizeTaskSuffix(versionName)
        val previousCollections = collectTaskByVersion.values.toList()
        val modules = listOf("common") + platforms
        val cleanVersionArchivesTaskName = "cleanVersionArchives_$suffix"
        val cleanVersionArchivesTask = tasks.register<Delete>(cleanVersionArchivesTaskName) {
            group = "build"
            description = "Clean compiler and archive outputs for Minecraft $versionName"
            mustRunAfter(cleanBuildJars, nativeBuildTaskPath)
            mustRunAfter(previousCollections)
            // Preserve cached NeoForm artifacts between versions.
            // Wisteria compiles against SR outputs, even when no SR JAR is requested.
            val outputDirs = modules.flatMap { module ->
                val dirs = listOf("classes", "resources", "libs", "test-results", "reports")
                val loaderDirs = if (module == "common") emptyList() else listOf(
                    "generated/jarJar", "mixin", "sourcesSets", "devlibs", "processIncludeJars",
                )
                val roots = if (buildsWisteria) listOf("modules", "modules/wisteria") else listOf("modules")
                roots.flatMap { root -> (dirs + loaderDirs).map { File(rootDir, "$root/$module/$nestedOutput/$it") } }
            }
            delete(outputDirs)
        }
        val nestedBuildTaskName = "buildVersion_$suffix"
        val collectTaskName = "collectVersion_$suffix"

        tasks.register<GradleBuild>(nestedBuildTaskName) {
            group = "build"
            description = "Build version $versionName"
            buildName = "superresolution_$suffix"
            dir = rootDir
            dependsOn(cleanVersionArchivesTask)
            setTasks(buildList {
                if (buildsSr) addAll(modules.map { ":$it:build" })
                if (buildsWisteria) addAll(modules.map { ":wisteria-$it:build" })
            })
            startParameter.projectProperties["sr.nestedBuild"] = "true"
            startParameter.projectProperties["minecraft_version_config"] = versionName
            startParameter.projectProperties["is_vulkan"] = versionName.endsWith(".vk").toString()
            startParameter.excludedTaskNames.add(":native:build")
            startParameter.isContinueOnFailure = true
            startParameter.consoleOutput = ConsoleOutput.Plain
        }

        tasks.register(collectTaskName) {
            group = "build"
            description = "Collect build artifacts for version $versionName"
            dependsOn(nestedBuildTaskName)
            doLast {
                selectedMods.forEach { mod ->
                    val base = if (mod == ReleaseMod.SR) "modules" else "modules/wisteria"
                    val jars = platforms.map { platform ->
                        val libsDir = file("$base/$platform/$nestedOutput/libs")
                        val prefix = "${mod.modId}-$platform-$artifactMc-"
                        val candidates = fileTree(libsDir) {
                            include("$prefix*.jar")
                            exclude("*-dev-shadow.jar", "*-dev.jar", "*-sources.jar", "*-javadoc.jar")
                        }.files
                        candidates.singleOrNull() ?: throw GradleException(
                            "Expected one $prefix*.jar in $libsDir, found $candidates"
                        )
                    }
                    copy {
                        from(jars)
                        into(file(mod.outputDir))
                    }
                }
            }
        }

        collectTaskByVersion[versionName] = collectTaskName
    }
}

tasks.register<GradleBuild>("publishApiToShnexus") {
    group = "publishing"
    description = "Publish the Super Resolution API to shnexus with the Minecraft 1.20.1 (Java 17) configuration"
    buildName = "superresolution_api_1_20_1"
    dir = rootDir
    setTasks(listOf(":common:publishApiPublicationToShnexusRepository"))
    startParameter.projectProperties["minecraft_version_config"] = "1.20.1"
    startParameter.projectProperties["is_dev"] = "true"
    listOf("shnexusUsername", "shnexusPassword").forEach { property ->
        providers.gradleProperty(property).orNull?.let { value ->
            startParameter.projectProperties[property] = value
        }
    }
    startParameter.consoleOutput = ConsoleOutput.Plain

    doFirst {
        val missing = listOf("shnexusUsername", "shnexusPassword").filterNot { providers.gradleProperty(it).isPresent }
        if (missing.isNotEmpty()) {
            throw GradleException("Missing remote publishing credentials: ${missing.joinToString()}")
        }
    }
}

tasks.register("buildOneVersion") {
    group = "build"
    description = "Build a specified version and collect artifacts; use -Psr.version=<configName>"
    dependsOn(cleanBuildJars)

    val requestedVersion = project.findProperty("sr.version")?.toString()
    if (!requestedVersion.isNullOrBlank() && collectTaskByVersion.containsKey(requestedVersion)) {
        dependsOn(collectTaskByVersion.getValue(requestedVersion))
    }

    doFirst {
        val versionName = project.findProperty("sr.version")?.toString()
        if (versionName.isNullOrBlank()) {
            throw GradleException("Specify a version with -Psr.version=<configName>, for example -Psr.version=1.20.6")
        }
        if (!collectTaskByVersion.containsKey(versionName)) {
            throw GradleException("No buildable version found: $versionName")
        }
    }
}

tasks.register("buildAllVersions") {
    group = "build"
    description = "Build all enabled versions for -Psr.mods=sr|wisteria|both"
    dependsOn(cleanBuildJars)
    dependsOn(collectTaskByVersion.values)

    doFirst {
        if (!srConfigsDir.exists()) {
            throw GradleException("The configs directory does not exist: $srConfigsDir")
        }
        if (collectTaskByVersion.isEmpty()) {
            throw GradleException("No buildable versions found (all may have skip_build=true)")
        }
    }

    doLast {
        println("Build complete. Outputs: ${selectedMods.map { it.outputDir }}")
    }
}

tasks.register("buildAll") {
    group = "build"
    description = "Run buildAllVersions, building native code first if SR is selected"
    if (buildsSr) dependsOn(nativeBuildTaskPath)
    dependsOn("buildAllVersions")
}

tasks.named("buildAllVersions") {
    mustRunAfter(nativeBuildTaskPath)
}

fun registerModUpload(platform: String, tokenName: String) {
    val key = platform.lowercase()
    val isModrinth = platform == "Modrinth"
    tasks.register("uploadTo$platform") {
        group = "publishing"
        description = "Validate and upload -Psr.mods=sr|wisteria|both to $platform"
        doLast {
            val dryRun = providers.gradleProperty("$key.dryRun").orNull.toBoolean()
            val autoConfirm = providers.gradleProperty("$key.autoConfirm").orNull.toBoolean()
            val plans = selectedMods.map { mod ->
                val jarsDir = providers.gradleProperty("$key.jarsDir").orNull ?: mod.outputDir
                val plan = ReleasePlan.create(mod, file(jarsDir), srConfigsDir, file(mod.changelogsDir))
                val projectId = if (isModrinth) mod.modrinthId else mod.curseForgeId
                println("$platform / ${mod.displayName} ($projectId) / ${plan.modVersion} / ${plan.changelogFile}")
                plan.artifacts.forEach { artifact ->
                    val metadata = if (isModrinth) {
                        val request = ModrinthUploader.createRequest(plan, artifact)
                        "${request.versionNumber} / ${request.versionType}"
                    } else {
                        CurseForgeUploader.createMetadata(plan, artifact)["releaseType"]
                    }
                    println("  ${artifact.file.name} | ${artifact.gameVersions} | $metadata")
                }
                plan
            }
            if (dryRun) {
                println("dryRun=true; preflight completed without connecting to $platform.")
                return@doLast
            }
            val token = System.getenv(tokenName)
            if (token.isNullOrBlank()) throw GradleException("Missing $tokenName environment variable")
            if (!autoConfirm) {
                plans.forEach { println(it.changelog) }
                if (!getConsoleInput("Upload the listed files to $platform? (Y/N): ").trim().startsWith("y", true)) {
                    println("Upload cancelled")
                    return@doLast
                }
            }
            val modrinth = if (isModrinth) ModrinthUploader(token) else null
            plans.forEach { plan ->
                plan.artifacts.forEach { artifact ->
                    println("Uploading ${artifact.file.name} to $platform")
                    if (modrinth != null) {
                        modrinth.uploadFile(plan, artifact)
                    } else {
                        val fileId = CurseForgeUploader.uploadFile(plan, artifact, token)
                        println("CurseForge file ID: $fileId")
                    }
                }
            }
        }
    }
}

registerModUpload("Modrinth", "MODRINTH_TOKEN")
registerModUpload("CurseForge", "CURSEFORGE_API_TOKEN")

fun getConsoleInput(prompt: String): String {
    try {
        print(prompt)
        println()
        return consoleReader.readLine() ?: ""
    } catch (e: IOException) {
        throw GradleException("Unable to read user input", e)
    }
}
