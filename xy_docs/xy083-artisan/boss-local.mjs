// Verify the site's untracked JavaScript. Restore only into missing paths, never over a modified script.
import { readFileSync, writeFileSync, lstatSync, mkdirSync } from 'node:fs';
import { join, dirname, resolve } from 'node:path';
import { parseArgs } from 'node:util';
import { fileURLToPath } from 'node:url';
import { createHash } from 'node:crypto';
import { gunzipSync } from 'node:zlib';

const { values } = parseArgs({ options: { root: { type: 'string' }, restore: { type: 'string' } } });
const scripts = resolve(values.root || fileURLToPath(new URL('../../gms-server/scripts-zh-CN/', import.meta.url)));
const manifest = JSON.parse(readFileSync(new URL('boss-local.json', import.meta.url), 'utf8'));
const hash = bytes => createHash('sha256').update(bytes).digest('hex');
let data;
if (values.restore) {
    const bundle = readFileSync(values.restore);
    if (hash(bundle) !== manifest.bundleSha256) throw Error('恢复包校验失败，未写入任何文件。');
    data = JSON.parse(gunzipSync(bundle, { maxOutputLength: 8 * 1024 * 1024 }));
}

const missing = [], changed = [];
const stat = path => lstatSync(path, { throwIfNoEntry: false });
for (const [path, expected] of Object.entries(manifest.files)) {
    if (!/^(event|npc|portal|quest|map\/onUserEnter)\/[A-Za-z0-9_]+\.js$/.test(path)) throw Error(path);
    const dest = join(scripts, path);
    for (let parent = dirname(dest); parent !== dirname(scripts); parent = dirname(parent)) {
        if (stat(parent)?.isSymbolicLink()) throw Error('拒绝写入符号链接目录 ' + parent);
    }
    const bytes = data && Buffer.from(data[path], 'base64');
    if (bytes && hash(bytes) !== expected) throw Error('脚本内容校验失败 ' + path);
    const current = stat(dest);
    if (!current) missing.push({ path, dest, bytes });
    else if (!current.isFile() || hash(readFileSync(dest)) !== expected) changed.push(path);
}

if (changed.length || (!data && missing.length)) {
    if (missing.length) console.error('缺失脚本', missing.map(item => item.path).join(', '));
    if (changed.length) console.error('本地版本不同，请保留并人工合并', changed.join(', '));
    process.exitCode = 1;
} else {
    for (const { path, dest, bytes } of missing) {
        mkdirSync(dirname(dest), { recursive: true });
        writeFileSync(dest, bytes, { flag: 'wx' });
        if (hash(readFileSync(dest)) !== manifest.files[path]) throw Error('落盘校验失败 ' + path);
    }
    console.log('S9 远征脚本校验通过，共', Object.keys(manifest.files).length, '份，补齐', missing.length, '份。');
}
