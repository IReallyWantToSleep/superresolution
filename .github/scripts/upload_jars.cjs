const { DefaultArtifactClient } = require('@actions/artifact')
const fs = require('node:fs')
const path = require('node:path')

module.exports = async function uploadJars(core, directory) {
  const buildDir = path.join(process.env.GITHUB_WORKSPACE, directory)
  const jars = fs.existsSync(buildDir) ? fs.readdirSync(buildDir).filter(f => f.endsWith('.jar')) : []
  if (!jars.length) {
    core.warning(`No JARs found in ${directory}`)
    return
  }
  const client = new DefaultArtifactClient()
  for (const jar of jars) {
    core.info(`Uploading: ${jar}`)
    await client.uploadArtifact(path.basename(jar, '.jar'), [path.join(buildDir, jar)], buildDir, {
      compressionLevel: 0
    })
  }
}
