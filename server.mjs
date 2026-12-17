import crypto from 'node:crypto';
import fs from 'node:fs/promises';
import http from 'node:http';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const PUBLIC_DIR = path.join(__dirname, 'public');
const PORT = Number(process.env.PORT || 8765);

const MIME = {
  '.html': 'text/html; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.png': 'image/png',
  '.svg': 'image/svg+xml',
};

function encodeWsTextFrame(text) {
  const payload = Buffer.from(text, 'utf8');
  const len = payload.length;
  let header;
  if (len < 126) {
    header = Buffer.from([0x81, len]);
  } else if (len < 65536) {
    header = Buffer.alloc(4);
    header[0] = 0x81;
    header[1] = 126;
    header.writeUInt16BE(len, 2);
  } else {
    header = Buffer.alloc(10);
    header[0] = 0x81;
    header[1] = 127;
    header.writeBigUInt64BE(BigInt(len), 2);
  }
  return Buffer.concat([header, payload]);
}

function decodeWsFrames(buffer) {
  const frames = [];
  let offset = 0;

  while (offset + 2 <= buffer.length) {
    const b0 = buffer[offset];
    const b1 = buffer[offset + 1];
    const opcode = b0 & 0x0f;
    const masked = (b1 & 0x80) !== 0;
    let payloadLen = b1 & 0x7f;
    let cursor = offset + 2;

    if (payloadLen === 126) {
      if (cursor + 2 > buffer.length) break;
      payloadLen = buffer.readUInt16BE(cursor);
      cursor += 2;
    } else if (payloadLen === 127) {
      if (cursor + 8 > buffer.length) break;
      payloadLen = Number(buffer.readBigUInt64BE(cursor));
      cursor += 8;
    }

    const maskLen = masked ? 4 : 0;
    if (cursor + maskLen + payloadLen > buffer.length) break;

    let maskKey = null;
    if (masked) {
      maskKey = buffer.subarray(cursor, cursor + 4);
      cursor += 4;
    }

    const data = Buffer.from(buffer.subarray(cursor, cursor + payloadLen));
    if (masked && maskKey) {
      for (let i = 0; i < data.length; i += 1) {
        data[i] ^= maskKey[i & 3];
      }
    }

    frames.push({ opcode, data });
    offset = cursor + payloadLen;
  }

  return { frames, rest: buffer.subarray(offset) };
}

export function createLudoServer() {
  const rooms = new Map(); // roomCode -> Set<client>

  const server = http.createServer(async (req, res) => {
    try {
      const urlPath = (req.url || '/').split('?')[0];
      if (urlPath === '/health') {
        res.writeHead(200, { 'Content-Type': 'application/json' });
        res.end(JSON.stringify({ ok: true, rooms: rooms.size }));
        return;
      }

      const rel = urlPath === '/' ? 'index.html' : urlPath.replace(/^\/+/, '');
      const fullPath = path.resolve(PUBLIC_DIR, rel);
      if (!fullPath.startsWith(PUBLIC_DIR)) {
        res.writeHead(403);
        res.end('Forbidden');
        return;
      }

      const data = await fs.readFile(fullPath);
      const ext = path.extname(fullPath);
      res.writeHead(200, { 'Content-Type': MIME[ext] || 'application/octet-stream' });
      res.end(data);
    } catch {
      res.writeHead(404);
      res.end('Not found');
    }
  });

  server.on('upgrade', (req, socket) => {
    const urlPath = (req.url || '/').split('?')[0];
    if (urlPath !== '/ws') {
      socket.destroy();
      return;
    }

    const key = req.headers['sec-websocket-key'];
    if (!key) {
      socket.destroy();
      return;
    }

    const accept = crypto
      .createHash('sha1')
      .update(`${key}258EAFA5-E914-47DA-95CA-C5AB0DC85B11`)
      .digest('base64');

    socket.write(
      [
        'HTTP/1.1 101 Switching Protocols',
        'Upgrade: websocket',
        'Connection: Upgrade',
        `Sec-WebSocket-Accept: ${accept}`,
        '',
        '',
      ].join('\r\n')
    );

    const client = { socket, room: null };
    let buf = Buffer.alloc(0);

    const cleanup = () => {
      if (client.room && rooms.has(client.room)) {
        const set = rooms.get(client.room);
        set.delete(client);
        if (set.size === 0) rooms.delete(client.room);
      }
      client.room = null;
    };

    socket.on('data', (chunk) => {
      buf = Buffer.concat([buf, chunk]);
      const { frames, rest } = decodeWsFrames(buf);
      buf = rest;

      for (const f of frames) {
        if (f.opcode === 0x8) {
          socket.end();
          cleanup();
          return;
        }
        if (f.opcode === 0x9) {
          // Pong
          const pong = Buffer.concat([Buffer.from([0x8a, f.data.length]), f.data]);
          socket.write(pong);
          continue;
        }
        if (f.opcode !== 0x1) continue;

        try {
          const msg = JSON.parse(f.data.toString('utf8'));
          if (msg.kind === 'JOIN' && msg.room) {
            cleanup();
            client.room = String(msg.room);
            if (!rooms.has(client.room)) rooms.set(client.room, new Set());
            rooms.get(client.room).add(client);
          } else if (msg.kind === 'RELAY' && client.room && msg.payload) {
            const peers = rooms.get(client.room);
            if (!peers) continue;
            const outFrame = encodeWsTextFrame(String(msg.payload));
            for (const peer of peers) {
              if (peer !== client && !peer.socket.destroyed) {
                peer.socket.write(outFrame);
              }
            }
          }
        } catch {
          // Ignore malformed JSON frames
        }
      }
    });

    socket.on('close', cleanup);
    socket.on('error', cleanup);
  });

  return server;
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const server = createLudoServer();
  server.listen(PORT, '0.0.0.0', () => {
    console.log(`Ludo King server listening on http://0.0.0.0:${PORT}`);
  });
}
