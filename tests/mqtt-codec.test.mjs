import assert from 'node:assert/strict';
import test from 'node:test';
import {
  concatBytes,
  encodeConnect,
  encodePingReq,
  encodePublish,
  encodeSubscribe,
  parseMqttBuffer,
} from '../public/js/mqtt-codec.js';

test('encodes CONNECT, SUBSCRIBE, PINGREQ cleanly', () => {
  const conn = encodeConnect('lk_host_test');
  assert.equal(conn[0], 0x10);
  const sub = encodeSubscribe(7, 'ludoking-antigem-v1/492817/cmd');
  assert.equal(sub[0], 0x82);
  const ping = encodePingReq();
  assert.deepEqual([...ping], [0xc0, 0x00]);
});

test('round-trips PUBLISH packets including payloads > 128 bytes and fragmented chunks', () => {
  const topic = 'ludoking-antigem-v1/492817/state';
  const bigPayload = JSON.stringify({
    type: 'SYNC_STATE',
    turnId: 42,
    activeColors: ['blue', 'red', 'green', 'yellow'],
    pad: 'x'.repeat(240),
  });

  const pkt1 = encodePublish(topic, '{"type":"HELLO"}');
  const pkt2 = encodePublish(topic, bigPayload);
  const combined = concatBytes(pkt1, pkt2);

  // Feed split across arbitrary byte boundaries
  const partA = combined.subarray(0, 25);
  const partB = combined.subarray(25);

  const res1 = parseMqttBuffer(partA);
  assert.equal(res1.packets.length, 0);

  const res2 = parseMqttBuffer(concatBytes(res1.rest, partB));
  assert.equal(res2.rest.length, 0);
  assert.equal(res2.packets.length, 2);
  assert.equal(res2.packets[0].topic, topic);
  assert.equal(res2.packets[0].payload, '{"type":"HELLO"}');
  assert.equal(res2.packets[1].payload, bigPayload);
});

test('parses CONNACK, SUBACK, and PINGRESP', () => {
  const stream = new Uint8Array([
    0x20, 0x02, 0x00, 0x00, // CONNACK OK
    0x90, 0x03, 0x00, 0x01, 0x00, // SUBACK
    0xd0, 0x00, // PINGRESP
  ]);
  const { packets, rest } = parseMqttBuffer(stream);
  assert.equal(rest.length, 0);
  assert.deepEqual(packets.map((p) => p.type), ['CONNACK', 'SUBACK', 'PINGRESP']);
  assert.equal(packets[0].returnCode, 0);
});
