package utils

enum ReleaseMod {
    SR('super_resolution', 'Super Resolution', 'build_jars', 'changelogs', 'Hf3Qz2H3', '1461023'),
    WISTERIA('wisteria', 'Wisteria', 'build_jars_wisteria', 'modules/wisteria/changelogs', '5XsC9NVt', '1661853')

    final String modId
    final String displayName
    final String outputDir
    final String changelogsDir
    final String modrinthId
    final String curseForgeId

    ReleaseMod(String modId, String displayName, String outputDir, String changelogsDir,
               String modrinthId, String curseForgeId) {
        this.modId = modId
        this.displayName = displayName
        this.outputDir = outputDir
        this.changelogsDir = changelogsDir
        this.modrinthId = modrinthId
        this.curseForgeId = curseForgeId
    }

    static List<ReleaseMod> select(String target) {
        switch (target) {
            case 'sr': return [SR]
            case 'wisteria': return [WISTERIA]
            case 'both': return [SR, WISTERIA]
            default: throw new IllegalArgumentException("Invalid -Psr.mods=$target (expected sr, wisteria or both)")
        }
    }
}
