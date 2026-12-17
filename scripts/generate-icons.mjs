import fs from 'node:fs/promises';
import path from 'node:path';
import zlib from 'node:zlib';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, '..');

function makeCrcTable() {
  const table = new Uint32Array(256);
  for (let n = 0; n < 256; n += 1) {
    let c = n;
    for (let k = 0; k < 8; k += 1) {
      c = (c & 1) ? (0xedb88320 ^ (c >>> 1)) : (c >>> 1);
    }
    table[n] = c >>> 0;
  }
  return table;
}
const CRC_TABLE = makeCrcTable();

function crc32(buf) {
  let c = 0xffffffff;
  for (let i = 0; i < buf.length; i += 1) {
    c = CRC_TABLE[(c ^ buf[i]) & 0xff] ^ (c >>> 8);
  }
  return (c ^ 0xffffffff) >>> 0;
}

function pngChunk(type, data) {
  const len = Buffer.alloc(4);
  len.writeUInt32BE(data.length, 0);
  const typeBuf = Buffer.from(type, 'ascii');
  const crcBuf = Buffer.alloc(4);
  crcBuf.writeUInt32BE(crc32(Buffer.concat([typeBuf, data])), 0);
  return Buffer.concat([len, typeBuf, data, crcBuf]);
}

function encodePng(width, height, rgba) {
  const raw = Buffer.alloc(height * (1 + width * 4));
  for (let y = 0; y < height; y += 1) {
    const rowStart = y * (1 + width * 4);
    raw[rowStart] = 0;
    rgba.copy(raw, rowStart + 1, y * width * 4, (y + 1) * width * 4);
  }
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(width, 0);
  ihdr.writeUInt32BE(height, 4);
  ihdr[8] = 8; // bit depth
  ihdr[9] = 6; // RGBA
  const idat = zlib.deflateSync(raw, { level: 9 });
  return Buffer.concat([
    Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]),
    pngChunk('IHDR', ihdr),
    pngChunk('IDAT', idat),
    pngChunk('IEND', Buffer.alloc(0)),
  ]);
}

function drawLudoIcon(size) {
  const rgba = Buffer.alloc(size * size * 4);
  const rCorner = size * 0.2;
  const cx = size / 2;
  const cy = size / 2;

  for (let y = 0; y < size; y += 1) {
    for (let x = 0; x < size; x += 1) {
      const idx = (y * size + x) * 4;
      // Rounded-square alpha mask
      const dx = Math.max(0, Math.abs(x + 0.5 - cx) - (size / 2 - rCorner));
      const dy = Math.max(0, Math.abs(y + 0.5 - cy) - (size / 2 - rCorner));
      const distCorner = Math.hypot(dx, dy);
      if (distCorner > rCorner) {
        rgba[idx + 3] = 0;
        continue;
      }

      const nx = (x + 0.5) / size;
      const ny = (y + 0.5) / size;

      // Outer gold frame
      let r = 250;
      let g = 204;
      let b = 21;

      const margin = 0.07;
      if (nx > margin && nx < 1 - margin && ny > margin && ny < 1 - margin) {
        // Cross divider lines
        const onCross = Math.abs(nx - 0.5) < 0.03 || Math.abs(ny - 0.5) < 0.03;
        if (onCross) {
          r = 255; g = 255; b = 255;
        } else if (nx < 0.5 && ny < 0.5) {
          r = 225; g = 29; b = 46; // Red
        } else if (nx >= 0.5 && ny < 0.5) {
          r = 0; g = 166; b = 81; // Green
        } else if (nx < 0.5 && ny >= 0.5) {
          r = 0; g = 136; b = 238; // Blue
        } else {
          r = 245; g = 184; b = 0; // Yellow
        }

        // Center golden medallion + crown motif
        const distCenter = Math.hypot(nx - 0.5, ny - 0.5);
        if (distCenter < 0.22) {
          r = 15; g = 35; b = 92;
          if (distCenter > 0.185) {
            r = 250; g = 204; b = 21;
          } else {
            // Simple crisp crown shape inside medallion
            const kx = nx - 0.5;
            const ky = ny - 0.5;
            const inBase = Math.abs(kx) < 0.11 && ky >= 0.02 && ky <= 0.075;
            const inLeftPeak = kx >= -0.11 && kx <= -0.035 && ky >= -0.07 + (kx + 0.11) * 1.1 && ky <= 0.03;
            const inMidPeak = Math.abs(kx) <= 0.045 && ky >= -0.095 + Math.abs(kx) * 1.9 && ky <= 0.03;
            const inRightPeak = kx >= 0.035 && kx <= 0.11 && ky >= -0.07 + (0.11 - kx) * 1.1 && ky <= 0.03;
            if (inBase || inLeftPeak || inMidPeak || inRightPeak) {
              r = 253; g = 224; b = 71;
            }
          }
        }
      }

      rgba[idx] = r;
      rgba[idx + 1] = g;
      rgba[idx + 2] = b;
      rgba[idx + 3] = 255;
    }
  }

  return encodePng(size, size, rgba);
}

const DENSITIES = [
  ['mipmap-mdpi', 48],
  ['mipmap-hdpi', 72],
  ['mipmap-xhdpi', 96],
  ['mipmap-xxhdpi', 144],
  ['mipmap-xxxhdpi', 192],
];

async function run() {
  const resBase = path.join(ROOT, 'android-app/app/src/main/res');
  for (const [folder, size] of DENSITIES) {
    const dir = path.join(resBase, folder);
    await fs.mkdir(dir, { recursive: true });
    await fs.writeFile(path.join(dir, 'ic_launcher.png'), drawLudoIcon(size));
  }
  await fs.writeFile(path.join(ROOT, 'public/icon-192.png'), drawLudoIcon(192));
  console.log('Generated Ludo King PNG icons for web & Android mipmaps.');
}

run();
