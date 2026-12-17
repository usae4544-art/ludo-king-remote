import fs from 'node:fs/promises';
import path from 'node:path';
import vm from 'node:vm';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, '..');
const PUBLIC_DIR = path.join(ROOT, 'public');

const MODULE_ORDER = [
  'board.js',
  'engine.js',
  'mqtt-codec.js',
  'relay.js',
  'sound.js',
  'ui-board.js',
  'ui-remote.js',
  'app.js',
];

function stripModuleSyntax(source) {
  let out = source.replace(/^import\s+[\s\S]*?from\s+['"]\.\/[^'"]+['"];\s*$/gm, '');
  out = out.replace(/^export\s+(?=(const|let|var|function|async\s+function|class)\b)/gm, '');
  return out.trim();
}

export async function buildStandalone() {
  const html = await fs.readFile(path.join(PUBLIC_DIR, 'index.html'), 'utf8');
  const css = await fs.readFile(path.join(PUBLIC_DIR, 'css/styles.css'), 'utf8');

  const chunks = [];
  for (const file of MODULE_ORDER) {
    const raw = await fs.readFile(path.join(PUBLIC_DIR, 'js', file), 'utf8');
    chunks.push(`// === ${file} ===\n${stripModuleSyntax(raw)}`);
  }

  const combinedJs = `(function() {\n'use strict';\n${chunks.join('\n\n')}\n})();`;
  new vm.Script(combinedJs);

  const standaloneHtml = html
    .replace('<link rel="stylesheet" href="./css/styles.css" />', `<style>\n${css}\n  </style>`)
    .replace('<script type="module" src="./js/app.js"></script>', `<script>\n${combinedJs}\n  </script>`);

  const outPath = path.join(PUBLIC_DIR, 'ludo-standalone.html');
  await fs.writeFile(outPath, standaloneHtml, 'utf8');

  const androidWww = path.join(ROOT, 'android-app/app/src/main/assets/www');
  await fs.mkdir(androidWww, { recursive: true });
  await fs.writeFile(path.join(androidWww, 'index.html'), standaloneHtml, 'utf8');

  return outPath;
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const out = await buildStandalone();
  const stat = await fs.stat(out);
  console.log(`Built standalone bundle: ${out} (${Math.round(stat.size / 1024)} KB)`);
}
