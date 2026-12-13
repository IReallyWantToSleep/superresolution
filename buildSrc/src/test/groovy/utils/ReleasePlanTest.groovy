package utils

import masecla.modrinth4j.model.version.ProjectVersion
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

import static org.junit.Assert.*

class ReleasePlanTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder()

    @Test
    void selectsOnlyRequestedProjectsInPublishOrder() {
        assertEquals([ReleaseMod.SR], ReleaseMod.select('sr'))
        assertEquals([ReleaseMod.WISTERIA], ReleaseMod.select('wisteria'))
        assertEquals([ReleaseMod.SR, ReleaseMod.WISTERIA], ReleaseMod.select('both'))
        assertThrows(IllegalArgumentException) { ReleaseMod.select('all') }
    }

    @Test
    void createsSeparateRequestsAndRequiresMatchingChangelogs() {
        File jars = temp.newFolder('jars')
        File configs = temp.newFolder('configs')
        File srLog = temp.newFolder('sr')
        File wisteriaLog = temp.newFolder('wisteria')
        new File(configs, '26.1.x.json').text = '''{"common": {
            "mod_artifact_minecraft_ver":"26.1", "minecraft_version":"26.1.2",
            "platforms":["neoforge"], "fabric":{"minecraft_version_range":["~26.1.2", "~26.1", "~26.1.1"]}
        }}'''
        new File(jars, 'super_resolution-neoforge-26.1-0.9.3-alpha.2+opengl.jar').text = 'sr'
        new File(jars, 'wisteria-neoforge-26.1-0.1.0-alpha.1+26.1.2.jar').text = 'wisteria'
        new File(srLog, '0.9.3-alpha.2.md').text = '# 0.9.3-alpha.2\n'
        def sr = ReleasePlan.create(ReleaseMod.SR, jars, configs, srLog)
        assertEquals(1, sr.artifacts.size())
        def request = ModrinthUploader.createRequest(sr, sr.artifacts.first())
        assertEquals('Hf3Qz2H3', request.projectId)
        assertEquals('26.1-0.9.3-alpha.2+gl-neo', request.versionNumber)
        assertEquals(['26.1','26.1.1','26.1.2'], request.gameVersions)
        assertTrue(request.dependencies.empty)
        assertEquals('# 0.9.3-alpha.2', request.changelog)
        assertThrows(IllegalArgumentException) { ReleasePlan.create(ReleaseMod.WISTERIA, jars, configs, wisteriaLog) }
        new File(wisteriaLog, '0.1.0-alpha.1.md').text = '# 0.1.0-alpha.1\n'
        def wisteria = ReleasePlan.create(ReleaseMod.WISTERIA, jars, configs, wisteriaLog)
        assertEquals(1, wisteria.artifacts.size())
        def artifact = wisteria.artifacts.first()
        def fg = ModrinthUploader.createRequest(wisteria, artifact)
        assertEquals('5XsC9NVt', fg.projectId)
        assertEquals('0.1.0-alpha.1+26.1.2-neo', fg.versionNumber)
        assertEquals('Wisteria 0.1.0-alpha.1+26.1.2 for NeoForge 26.1~26.1.2', fg.name)
        assertEquals(ProjectVersion.VersionType.ALPHA, fg.versionType)
        assertEquals(['neoforge'], fg.loaders)
        assertEquals([artifact.file.name], fg.fileNames)
        assertEquals(request.gameVersions, fg.gameVersions)
        assertEquals('Hf3Qz2H3', fg.dependencies.first().projectId)
        assertEquals(ProjectVersion.ProjectDependencyType.REQUIRED, fg.dependencies.first().dependencyType)
        assertEquals('# 0.1.0-alpha.1', fg.changelog)
        assertTrue(artifact.labels.empty)
        def cf = CurseForgeUploader.createMetadata(wisteria, artifact)
        assertEquals(['26.1','26.1.1','26.1.2','NeoForge','Client'], cf.gameVersionNames)
        assertEquals('super-resolution', cf.relations.projects.first().slug)
        assertEquals('beta', cf.releaseType)
    }

    @Test
    void rejectsSkippedConfigsWrongLoaderAndStaleMinecraftSuffix() {
        File configs = temp.newFolder('configs')
        File jars = temp.newFolder('jars')
        File notes = temp.newFolder('changelogs')
        new File(notes, '1.0.0.md').text = '# 1.0.0'
        new File(jars, 'wisteria-fabric-26.4-1.0.0+26.4.jar').text = 'payload'
        def config = new File(configs, '26.4.vk.json')
        def valid = '''{"skip_build":false,"common":{
            "minecraft_version":"26.4","mod_artifact_minecraft_ver":"26.4","platforms":["fabric"],
            "fabric":{"minecraft_version_range":["~26.4"]}}}'''
        [valid.replace('false','true'), valid.replace('["fabric"]','["forge"]'),
         valid.replace('"minecraft_version":"26.4"','"minecraft_version":"26.3"')].each { invalid ->
            config.text = invalid
            assertThrows(IllegalArgumentException) { ReleasePlan.create(ReleaseMod.WISTERIA, jars, configs, notes) }
        }
        config.text = valid
        def plan = ReleasePlan.create(ReleaseMod.WISTERIA, jars, configs, notes)
        assertEquals(['26.4'], ModrinthUploader.createRequest(plan, plan.artifacts.first()).gameVersions)
    }
}
