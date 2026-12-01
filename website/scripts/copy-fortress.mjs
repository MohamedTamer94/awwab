// Serves tools/fortress-web under /fortress/ so the WebUSB page gets HTTPS on the same domain.
// Copied at build time so there is one source of truth; public/fortress/ is gitignored.
import { cpSync, mkdirSync, rmSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

const src = fileURLToPath(new URL('../../tools/fortress-web/', import.meta.url));
const out = fileURLToPath(new URL('../public/fortress/', import.meta.url));
rmSync(out, { recursive: true, force: true });
mkdirSync(out, { recursive: true });
for (const f of ['index.html', 'app.js', 'logic.js', 'adb.bundle.js', 'THIRD_PARTY_LICENSES.txt']) {
  cpSync(src + f, out + f);
}
console.log('fortress: copied to public/fortress/');
