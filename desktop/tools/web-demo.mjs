// Copies the interface with its invented demo data to docs/demo, where the web page shows it live.
import { copyFileSync, mkdirSync, readFileSync, writeFileSync, readdirSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
const ui = join(dirname(fileURLToPath(import.meta.url)), '../ui'), out = join(ui, '../../docs/demo');
mkdirSync(join(out, 'flags'), { recursive: true });
for (const f of ['app.css', 'app.js', 'demo.js', 'strings.demo.js', 'icon.png']) copyFileSync(join(ui, f), join(out, f));
for (const f of readdirSync(join(ui, 'flags'))) copyFileSync(join(ui, 'flags', f), join(out, 'flags', f));
writeFileSync(join(out, 'index.html'), readFileSync(join(ui, 'demo.html'), 'utf8'));
