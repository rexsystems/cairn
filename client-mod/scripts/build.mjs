import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import { execFileSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const cache = path.join(root, '.cache');
const output = path.resolve(root, '../src-tauri/client-mods');
fs.mkdirSync(cache, { recursive: true });
fs.mkdirSync(output, { recursive: true });
const target = process.argv[2] ?? 'all';
if (!['all', 'forge', 'mapped', 'modern', 'test'].includes(target)) throw new Error('Use all, forge, mapped, modern or test.');
const executable = (name, javaHome = process.env.CAIRN_MODERN_JAVA_HOME) => javaHome ? path.join(javaHome, 'bin', name + (process.platform === 'win32' ? '.exe' : '')) : name;
function run(command, args, options = {}) { execFileSync(command, args, { stdio: 'inherit', ...options }); }
function sources(dir) {
    return fs.readdirSync(dir, { withFileTypes: true }).flatMap(entry => entry.isDirectory() ? sources(path.join(dir, entry.name)) : entry.name.endsWith('.java') ? [path.join(dir, entry.name)] : []);
}
function download(url, destination, expected, algorithm = 'sha1') {
    if (fs.existsSync(destination) && (!expected || crypto.createHash(algorithm).update(fs.readFileSync(destination)).digest('hex') === expected)) return destination;
    fs.mkdirSync(path.dirname(destination), { recursive: true });
    const temporary = destination + '.download';
    run('curl', ['--fail', '--location', '--silent', '--show-error', '--retry', '2', url, '-o', temporary]);
    if (expected && crypto.createHash(algorithm).update(fs.readFileSync(temporary)).digest('hex') !== expected) { fs.rmSync(temporary); throw new Error(`Checksum mismatch for ${url}`); }
    fs.renameSync(temporary, destination);
    return destination;
}
const common = sources(path.join(root, 'common/src/main/java'));
if (target === 'all' || target === 'forge') {
    const env = { ...process.env };
    if (process.env.CAIRN_LEGACY_JAVA_HOME) env.JAVA_HOME = process.env.CAIRN_LEGACY_JAVA_HOME;
    for (const version of (process.env.CAIRN_FORGE_VERSIONS ?? '1.8,1.8.8,1.8.9').split(',')) {
        const args = ['-p', path.join(root, 'forge'), `-PminecraftVersion=${version}`, 'build', '--console=plain'];
        if (process.env.CAIRN_JAVA_INSTALLATIONS) args.push(`-Porg.gradle.java.installations.paths=${process.env.CAIRN_JAVA_INSTALLATIONS}`);
        run(process.env.CAIRN_GRADLE ?? 'gradle', args, { env });
        fs.copyFileSync(path.join(root, `forge/build/libs/cairn-client-forge-${version}-0.1.0.jar`), path.join(output, `cairn-client-forge-${version}.jar`));
    }
}
if (target === 'all' || target === 'mapped') {
    const env = { ...process.env };
    if (process.env.CAIRN_LEGACY_JAVA_HOME) env.JAVA_HOME = process.env.CAIRN_LEGACY_JAVA_HOME;
    for (const version of (process.env.CAIRN_MAPPED_VERSIONS ?? '1.16.5,1.20.1,1.20.4,1.21,1.21.1,1.21.11').split(',')) {
        const args = ['-p', path.join(root, 'fabric-mapped'), `-PminecraftVersion=${version}`, 'build', '--console=plain'];
        if (process.env.CAIRN_JAVA_INSTALLATIONS) args.push(`-Porg.gradle.java.installations.paths=${process.env.CAIRN_JAVA_INSTALLATIONS}`);
        run(process.env.CAIRN_GRADLE ?? 'gradle', args, { env });
        fs.copyFileSync(path.join(root, `fabric-mapped/build/libs/cairn-client-fabric-${version}-0.1.0.jar`), path.join(output, `cairn-client-fabric-${version}.jar`));
    }
}
// Minecraft 26.x ships unobfuscated, so the modern adapter compiles straight against each game jar.
// Versions whose game API differs get a src/<version>/java overlay in modern/.
const MODERN_FAMILY = { '26.2': 'v26_2', '26.4': 'v26_4', '26.4.1': 'v26_4' };
// Mods shipped inside a family's jar (Fabric jar-in-jar). RexWorldMap needs Fabric API.
const MODERN_BUNDLES = {
    v26_4: [
        { file: 'rexworldmap-0.1.0.jar', local: 'modern/bundled/rexworldmap-0.1.0.jar' },
        { file: 'fabric-api-0.170.0+26.4.1.jar', url: 'https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/0.170.0+26.4.1/fabric-api-0.170.0+26.4.1.jar', sha256: '649df19056da119fea75615b92ec2d33998c3cec23c519c0c7c7feb1a30b9af1' }
    ]
};
const MODERN = (process.env.CAIRN_MODERN_VERSIONS ?? '26.2,26.3,26.4,26.4.1').split(',');
if (target === 'all' || target === 'modern') {
    const manifest = JSON.parse(fs.readFileSync(download('https://piston-meta.mojang.com/mc/game/version_manifest_v2.json', path.join(cache, 'version_manifest_v2.json'))));
    const loader = download('https://maven.fabricmc.net/net/fabricmc/fabric-loader/0.20.1/fabric-loader-0.20.1.jar', path.join(cache, 'fabric-loader.jar'), 'd0c5a082e07410aaff9de7ab196aa6b4236002870f9ba3ad5c1260fcce5110ad', 'sha256');
    const mixin = download('https://maven.fabricmc.net/net/fabricmc/sponge-mixin/0.17.5+mixin.0.8.7/sponge-mixin-0.17.5+mixin.0.8.7.jar', path.join(cache, 'mixin.jar'), '03f0065023bfc3045d71bfb99872451d9ad5a0800a5a0dac34ab8c7d5c134f5d', 'sha256');
    for (const version of MODERN) {
        const entry = manifest.versions.find(v => v.id === version);
        if (!entry) throw new Error(`Minecraft ${version} is not in Mojang's version manifest.`);
        const meta = JSON.parse(fs.readFileSync(download(entry.url, path.join(cache, `${version}.json`), entry.sha1)));
        const mc = download(meta.downloads.client.url, path.join(cache, `minecraft-${version}.jar`), meta.downloads.client.sha1);
        const libs = [loader, mixin, path.join(root, 'modern/bundled/rexworldmap-0.1.0.jar')];
        for (const lib of meta.libraries) {
            if (lib.name.includes('natives-') || !lib.downloads?.artifact) continue;
            const artifact = lib.downloads.artifact;
            libs.push(download(artifact.url, path.join(cache, 'libs', artifact.path), artifact.sha1));
        }
        const work = path.join(root, 'modern/build', version);
        const classes = path.join(work, 'classes');
        const resources = path.join(work, 'resources');
        fs.rmSync(work, { recursive: true, force: true });
        fs.mkdirSync(classes, { recursive: true });
        fs.cpSync(path.join(root, 'modern/src/main/resources'), resources, { recursive: true });
        const modJson = path.join(resources, 'fabric.mod.json');
        const descriptor = JSON.parse(fs.readFileSync(modJson, 'utf8').replaceAll('${minecraftVersion}', version));
        const bundles = MODERN_BUNDLES[MODERN_FAMILY[version]] ?? [];
        if (bundles.length) {
            const jars = path.join(resources, 'META-INF/jars');
            fs.mkdirSync(jars, { recursive: true });
            for (const bundle of bundles) {
                const source = bundle.local ? path.join(root, bundle.local) : download(bundle.url, path.join(cache, 'bundled', bundle.file), bundle.sha256, 'sha256');
                fs.copyFileSync(source, path.join(jars, bundle.file));
            }
            descriptor.jars = bundles.map(bundle => ({ file: `META-INF/jars/${bundle.file}` }));
        }
        fs.writeFileSync(modJson, JSON.stringify(descriptor, null, 2) + '\n');
        const overlay = path.join(root, 'modern/src', MODERN_FAMILY[version] ?? version, 'java');
        const own = sources(path.join(root, 'modern/src/main/java'));
        const extra = fs.existsSync(overlay) ? sources(overlay) : [];
        const replaced = new Set(extra.map(f => path.relative(overlay, f)));
        const files = [...common, ...own.filter(f => !replaced.has(path.relative(path.join(root, 'modern/src/main/java'), f))), ...extra];
        run(executable('javac'), ['--release', '25', '-proc:none', '-nowarn', '-cp', [mc, ...libs].join(path.delimiter), '-d', classes, ...files]);
        const nested = path.join(root, 'modern/nested', version);
        const jarArgs = ['--create', '--date=2026-01-01T00:00:00Z', '--file', path.join(output, `cairn-client-fabric-${version}.jar`), '-C', classes, '.', '-C', resources, '.', '-C', path.join(root, 'common/src/main/resources'), '.'];
        if (fs.existsSync(nested)) jarArgs.push('-C', nested, '.');
        run(executable('jar'), jarArgs);
    }
}
if (target === 'all' || target === 'test') {
    const classes = path.join(root, 'common/build/test-classes');
    fs.mkdirSync(classes, { recursive: true });
    run(executable('javac'), ['--release', '8', '-d', classes, ...common, ...sources(path.join(root, 'tests'))]);
    run(executable('java'), ['-cp', classes, 'ClientCoreTest']);
    run(executable('java'), ['-cp', classes, 'app.cairn.client.ClientInteractionTest']);
    run(executable('java'), ['-cp', [classes, path.join(root, 'common/src/main/resources')].join(path.delimiter), '-Djava.awt.headless=true', 'app.cairn.client.CosmeticsTest']);
    run(executable('java'), ['-cp', classes, '-Djava.awt.headless=true', 'app.cairn.client.FriendsTest']);
}
console.log(`Cairn Client ${target}: complete.`);
