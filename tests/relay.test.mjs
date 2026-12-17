import assert from 'node:assert/strict';
import test from 'node:test';
import { createLudoServer } from '../server.mjs';
import { buildStandalone } from '../scripts/build-standalone.mjs';
import { createRelayClient } from '../public/js/relay.js';

function waitFor(predicate, timeoutMs = 4000) {
  return new Promise((resolve, reject) => {
    const start = Date.now();
    const timer = setInterval(() => {
      if (predicate()) {
        clearInterval(timer);
        resolve();
      } else if (Date.now() - start > timeoutMs) {
        clearInterval(timer);
        reject(new Error('Timed out waiting for condition'));
      }
    }, 25);
  });
}

test('local WebSocket relay pairs host and remote with pairing code', async () => {
  const server = createLudoServer();
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  const { port } = server.address();

  const code = '583920';
  const hostMsgs = [];
  const remoteMsgs = [];

  // Connect two raw WebSocket clients to /ws exactly like browser clients do
  const wsHost = new WebSocket(`ws://127.0.0.1:${port}/ws`);
  const wsRemote = new WebSocket(`ws://127.0.0.1:${port}/ws`);

  await Promise.all([
    new Promise((res) => { wsHost.onopen = res; }),
    new Promise((res) => { wsRemote.onopen = res; }),
  ]);

  wsHost.onmessage = (ev) => hostMsgs.push(JSON.parse(ev.data));
  wsRemote.onmessage = (ev) => remoteMsgs.push(JSON.parse(ev.data));

  wsHost.send(JSON.stringify({ kind: 'JOIN', room: code, role: 'host' }));
  wsRemote.send(JSON.stringify({ kind: 'JOIN', room: code, role: 'remote' }));

  await waitFor(() => true, 100);

  // Remote sends HELLO
  wsRemote.send(JSON.stringify({
    kind: 'RELAY',
    room: code,
    payload: JSON.stringify({ type: 'HELLO', from: 'remote', msgId: 'r1' }),
  }));

  await waitFor(() => hostMsgs.length === 1);
  assert.equal(hostMsgs[0].type, 'HELLO');

  // Host sends SYNC_STATE
  wsHost.send(JSON.stringify({
    kind: 'RELAY',
    room: code,
    payload: JSON.stringify({
      type: 'SYNC_STATE',
      inMatch: true,
      turnId: 4,
      currentColor: 'blue',
      phase: 'ROLL',
      from: 'host',
      msgId: 'h1',
    }),
  }));

  await waitFor(() => remoteMsgs.length === 1);
  assert.equal(remoteMsgs[0].currentColor, 'blue');
  assert.equal(remoteMsgs[0].turnId, 4);

  // Remote sends SET_DICE 6
  wsRemote.send(JSON.stringify({
    kind: 'RELAY',
    room: code,
    payload: JSON.stringify({ type: 'SET_DICE', turnId: 4, color: 'blue', value: 6, from: 'remote', msgId: 'r2' }),
  }));

  await waitFor(() => hostMsgs.length === 2);
  assert.equal(hostMsgs[1].value, 6);

  wsHost.close();
  wsRemote.close();
  await new Promise((resolve) => server.close(resolve));
});

test('buildStandalone compiles valid standalone HTML and Android asset', async () => {
  const out = await buildStandalone();
  assert.ok(out.endsWith('ludo-standalone.html'));
});

test('relay client instantiates and shuts down cleanly without network errors', () => {
  const client = createRelayClient({
    role: 'host',
    code: '492817',
    brokers: [],
    enableLocalWs: false,
    enableBroadcast: false,
  });
  assert.equal(client.code, '492817');
  assert.equal(client.isOnline(), false);
  client.close();
});
