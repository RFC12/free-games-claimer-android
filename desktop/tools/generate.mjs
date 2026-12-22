// One source of truth: the store scripts live in the Android ClaimEngine.kt and the texts in its strings.xml.
// This extracts both (plus the desktop-only texts and the flags) before running, testing or packaging.
import { readFileSync, writeFileSync, mkdirSync, copyFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
const here = dirname(fileURLToPath(import.meta.url)), root = join(here, '..'), android = join(root, '../app/src/main');

const kt = readFileSync(join(android, 'java/com/rfc12/freegames/claim/ClaimEngine.kt'), 'utf8');
const scripts = {};
for (const n of ['EPIC_SCRIPT', 'VISIBLE_CHALLENGE', 'STEAM_SCRIPT', 'GOG_SCRIPT', 'NAME_SCRIPT', 'AVATAR_SCRIPT', 'COUNTRY_SCRIPT', 'EPIC_FRAME_SCRIPT', 'OWNED_SCRIPT', 'BASE_SCRIPT']) {
  const m = new RegExp(`val ${n} = """([\\s\\S]*?)"""`).exec(kt);
  if (m) m[1] = m[1].replaceAll("${'$'}", '$'); // Kotlin's way of writing a dollar sign
  if (!m) throw new Error(`${n} not found in ClaimEngine.kt`);
  new Function('return ' + (n === 'VISIBLE_CHALLENGE' ? `(function(){${m[1]}})` : m[1].trim().replace(/;$/, ''))); // syntax check only, never run here
  scripts[n] = m[1].trim();
}
writeFileSync(join(root, 'src/scripts.json'), JSON.stringify(scripts));

const un = s => s.replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&amp;/g, '&').replace(/\\n/g, '\n').replace(/\\(['"@?\\])/g, '$1');
const extra = JSON.parse(readFileSync(join(root, 'tools/desktop-strings.json'), 'utf8'));
const out = {};
for (const [lang, dir] of Object.entries({ es: 'values-es', en: 'values', pt: 'values-pt', fr: 'values-fr', ja: 'values-ja' })) {
  const x = readFileSync(join(android, 'res', dir, 'strings.xml'), 'utf8'), t = {};
  for (const m of x.matchAll(/<string name="(\w+)"[^>]*>([\s\S]*?)<\/string>/g)) t[m[1]] = un(m[2]);
  for (const m of x.matchAll(/<plurals name="(\w+)">([\s\S]*?)<\/plurals>/g)) { t[m[1]] = {}; for (const i of m[2].matchAll(/quantity="(\w+)">([\s\S]*?)<\/item>/g)) t[m[1]][i[1]] = un(i[2]); }
  for (const [k, v] of Object.entries(extra)) t[k] = v[['es', 'en', 'pt', 'fr', 'ja'].indexOf(lang)];
  out[lang] = t;
}
writeFileSync(join(root, 'ui/strings.json'), JSON.stringify(out));
writeFileSync(join(root, 'ui/strings.demo.js'), 'window.TEXTS=' + JSON.stringify(out));

// The demo page is the real one plus invented data.
writeFileSync(join(root, 'ui/demo.html'), readFileSync(join(root, 'ui/index.html'), 'utf8').replace('<script src="app.js">', '<script src="strings.demo.js"></script><script src="demo.js"></script><script src="app.js">'));

// Windows has no flag emoji, so flags are pictures (flag-icons, MIT).
mkdirSync(join(root, 'ui/flags'), { recursive: true });
const { COUNTRIES, LANGS } = await import('../src/model.js').then(m => m.default ?? m);
for (const c of new Set([...COUNTRIES, ...LANGS.map(l => l.country)])) copyFileSync(join(root, 'node_modules/flag-icons/flags/4x3', c.toLowerCase() + '.svg'), join(root, 'ui/flags', c + '.svg'));
console.log('generated', Object.keys(scripts).length, 'scripts,', Object.keys(out.en).length, 'texts');
