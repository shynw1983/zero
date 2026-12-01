import assert from 'node:assert/strict';
import test from 'node:test';
import { buildRealtimeWebSocketUrl, createRealtimeWatcher } from '../src/cloud-realtime.mjs';

test('buildRealtimeWebSocketUrl translates https to wss endpoint cleanly', () => {
  assert.equal(
    buildRealtimeWebSocketUrl('https://demo.supabase.co', 'sb_publishable_123'),
    'wss://demo.supabase.co/realtime/v1/websocket?apikey=sb_publishable_123&vsn=1.0.0'
  );
  assert.equal(
    buildRealtimeWebSocketUrl('http://127.0.0.1:54321', 'anon'),
    'ws://127.0.0.1:54321/realtime/v1/websocket?apikey=anon&vsn=1.0.0'
  );
  assert.equal(buildRealtimeWebSocketUrl('', 'key'), null);
});

test('createRealtimeWatcher joins zero_sync_signals, emits status/signal, and stops cleanly', async () => {
  const sent = [];
  const sockets = [];
  class FakeWebSocket {
    constructor(url) {
      this.url = url;
      this.readyState = 0;
      this.closed = false;
      sockets.push(this);
    }
    send(data) { sent.push(JSON.parse(data)); }
    close() { this.closed = true; this.readyState = 3; }
  }

  let signals = 0;
  const statuses = [];
  const watcher = createRealtimeWatcher({
    url: 'https://demo.supabase.co',
    key: 'sb_publishable_123',
    getToken: async () => 'real-jwt-token',
    onSignal: () => { signals++; },
    onStatus: s => { statuses.push(s); },
    WebSocketImpl: FakeWebSocket,
  });

  watcher.start();
  await new Promise(resolve => setTimeout(resolve, 10));
  assert.equal(sockets.length, 1);
  const ws = sockets[0];
  ws.readyState = 1;
  ws.onopen();

  assert.equal(sent.length, 1);
  assert.equal(sent[0].topic, 'realtime:public:zero_sync_signals');
  assert.equal(sent[0].event, 'phx_join');
  assert.equal(sent[0].payload.access_token, 'real-jwt-token');
  assert.equal(sent[0].payload.config.postgres_changes[0].table, 'zero_sync_signals');

  ws.onmessage({ data: JSON.stringify({ event: 'phx_reply', ref: sent[0].ref, payload: { status: 'ok' } }) });
  assert.equal(watcher.isConnected(), true);

  ws.onmessage({ data: JSON.stringify({ event: 'postgres_changes', payload: { table: 'zero_sync_signals' } }) });
  assert.equal(signals, 1);

  watcher.stop();
  assert.equal(ws.closed, true);
  assert.equal(watcher.isConnected(), false);
  assert.deepEqual(statuses, [true, false]);
});
