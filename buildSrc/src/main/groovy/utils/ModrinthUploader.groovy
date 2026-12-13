package utils

import masecla.modrinth4j.client.agent.UserAgent
import masecla.modrinth4j.endpoints.version.CreateVersion.CreateVersionRequest
import masecla.modrinth4j.main.ModrinthAPI
import masecla.modrinth4j.model.version.ProjectVersion
import utils.ReleasePlan.ArtifactInfo

class ModrinthUploader {
    private final ModrinthAPI api

    ModrinthUploader(String token) {
        api = ModrinthAPI.rateLimited(UserAgent.builder().build(), token)
    }

    static CreateVersionRequest createRequest(ReleasePlan plan, ArtifactInfo artifact) {
        String version = artifact.fullVersion
        String type = artifact.modVersion.toLowerCase(Locale.ROOT)
        def versionType = type.contains('alpha') ? ProjectVersion.VersionType.ALPHA :
                type.contains('beta') ? ProjectVersion.VersionType.BETA : ProjectVersion.VersionType.RELEASE
        List<String> versions = artifact.gameVersions
        String range = versions.size() == 1 ? versions.first() : "${versions.first()}~${versions.last()}"
        // Wisteria already includes the exact Minecraft version after '+'.
        String number = plan.mod == ReleaseMod.WISTERIA ? "${version}-${artifact.loader}" :
                "${versions.first()}-${version}-${artifact.loader}"
        List<ProjectVersion.ProjectDependency> dependencies = []
        if (plan.mod == ReleaseMod.WISTERIA) {
            dependencies.add(new ProjectVersion.ProjectDependency(
                    null, ReleaseMod.SR.modrinthId, null, ProjectVersion.ProjectDependencyType.REQUIRED))
        }
        // Open the stream only for the actual upload, never during preflight.
        return CreateVersionRequest.builder()
                .projectId(plan.mod.modrinthId)
                .fileNames([artifact.file.name])
                .fileStreams([])
                .dependencies(dependencies)
                .featured(false)
                .gameVersions(versions)
                .loaders([artifact.loader])
                .versionType(versionType)
                .versionNumber(number.replace('opengl', 'gl').replace('vulkan', 'vk').replace('neoforge', 'neo'))
                .name("${plan.mod.displayName} $version for ${artifact.loaderName} $range")
                .changelog(plan.changelog)
                .build()
    }

    void uploadFile(ReleasePlan plan, ArtifactInfo artifact) {
        def request = createRequest(plan, artifact)
        artifact.file.withInputStream { stream ->
            request.fileStreams = [stream]
            api.versions().createProjectVersion(request).get()
        }
    }
}
