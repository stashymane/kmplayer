// Serves the module's test resources at /base/test-resources/ by copying them into the karma
// basePath (karma only serves matched files under basePath via /base/).
const fs = require('fs');
const path = require('path');

let root = config.basePath;
while (root !== path.dirname(root) && !fs.existsSync(path.join(root, 'settings.gradle.kts'))) {
    root = path.dirname(root);
}
const resourcesDirs = [
    path.join(root, 'modules', 'audio-player', 'src', 'jsTest', 'resources'),
    path.join(root, 'modules', 'audio-player', 'build', 'testResources'),
].filter((dir) => fs.existsSync(dir));

if (resourcesDirs.length > 0) {
    const dest = path.join(config.basePath, 'test-resources');
    fs.rmSync(dest, { recursive: true, force: true });
    fs.mkdirSync(dest, { recursive: true });
    for (const resourcesDir of resourcesDirs) {
        fs.cpSync(resourcesDir, dest, { recursive: true });
    }
    config.files.push({ pattern: 'test-resources/**/*', included: false, served: true });
}
