// Counts real installer downloads from the GitHub API and writes one badge file per system (shields.io "endpoint" format).
// Update manifests (.yml), .blockmap and checksum files are ignored: apps read those by themselves.
// Counts of releases that no longer exist are kept from the previous run.
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
export const system = n => /\.apk$/.test(n) ? 'android' : /\.exe$/.test(n) ? 'windows' : /\.(AppImage|deb)$/.test(n) ? 'linux' : null;
export function count(releases, known = {}) {
  const seen = { ...known };
  for (const r of releases) for (const a of r.assets) { const s = system(a.name); if (s) seen[a.id] = [s, Math.max(a.download_count, seen[a.id]?.[1] ?? 0)]; }
  const live = new Set(releases.flatMap(r => r.assets.map(a => String(a.id)))), total = { android: 0, windows: 0, linux: 0 }, gone = { ...total };
  for (const [id, [s, n]] of Object.entries(seen)) { total[s] += n; if (!live.has(id)) gone[s] += n; }
  return { seen, total, gone, all: total.android + total.windows + total.linux };
}
if (process.argv[2]) {
  const dir = process.argv[2], repo = process.env.GITHUB_REPOSITORY, headers = { authorization: `Bearer ${process.env.GITHUB_TOKEN}` }, releases = [];
  for (let p = 1; ; p++) { const r = await fetch(`https://api.github.com/repos/${repo}/releases?per_page=100&page=${p}`, { headers }); if (!r.ok) throw new Error('GitHub ' + r.status); const j = await r.json(); releases.push(...j); if (j.length < 100) break; }
  let known = {}; try { known = JSON.parse(readFileSync(`${dir}/state.json`, 'utf8')).seen; } catch { /* first run */ }
  const c = count(releases.filter(r => !r.draft), known); mkdirSync(dir, { recursive: true });
  writeFileSync(`${dir}/state.json`, JSON.stringify(c));
  const badge = (f, label, n, color) => writeFileSync(`${dir}/${f}.json`, JSON.stringify({ schemaVersion: 1, label, message: new Intl.NumberFormat('es').format(n), color, labelColor: '141925' }));
  badge('total', 'descargas', c.all, '7cf29c'); badge('android', 'Android', c.total.android, '7cf29c'); badge('windows', 'Windows', c.total.windows, '5cc8ff'); badge('linux', 'Linux', c.total.linux, 'ffb547');
  console.log(c.all, c.total);
}
