// Foreground-only Supabase Realtime WebSocket watcher (Phoenix v1).
// Subscribes to public.zero_sync_signals while visible & online, and closes when hidden or offline.

export function buildRealtimeWebSocketUrl(baseUrl, publishableKey) {
  if (!baseUrl || !publishableKey) return null;
  let parsed;
  try {
    parsed = new URL(baseUrl);
  } catch {
    return null;
  }
  const proto = parsed.protocol === 'http:' ? 'ws:' : 'wss:';
  return `${proto}//${parsed.host}/realtime/v1/websocket?apikey=${encodeURIComponent(publishableKey)}&vsn=1.0.0`;
}

export function createRealtimeWatcher({
  url,
  key,
  getToken,
  onSignal,
  onStatus = () => {},
  WebSocketImpl = globalThis.WebSocket
}) {
  let active = false;
  let socket = null;
  let heartbeatTimer = null;
  let reconnectTimer = null;
  let backoffMs = 3000;
  let refCounter = 1;
  let joinRef = null;
  let connected = false;
  let connectSeq = 0;

  function setConnected(next) {
    if (connected === next) return;
    connected = next;
    try { onStatus(next); } catch {}
  }

  function clearTimers() {
    if (heartbeatTimer) { clearInterval(heartbeatTimer); heartbeatTimer = null; }
    if (reconnectTimer) { clearTimeout(reconnectTimer); reconnectTimer = null; }
  }

  function closeSocket() {
    clearTimers();
    if (socket) {
      const target = socket;
      socket = null;
      try {
        target.onopen = null;
        target.onmessage = null;
        target.onerror = null;
        target.onclose = null;
        target.close();
      } catch {}
    }
    setConnected(false);
  }

  function scheduleReconnect() {
    if (!active || reconnectTimer) return;
    if (typeof document !== 'undefined' && document.hidden) return;
    if (typeof navigator !== 'undefined' && navigator.onLine === false) return;
    const delay = backoffMs;
    backoffMs = Math.min(30000, backoffMs * 2);
    reconnectTimer = setTimeout(() => {
      reconnectTimer = null;
      void connect();
    }, delay);
  }

  async function connect() {
    if (!active || socket) return;
    if (typeof document !== 'undefined' && document.hidden) return;
    if (typeof navigator !== 'undefined' && navigator.onLine === false) return;
    const wsUrl = buildRealtimeWebSocketUrl(url, key);
    if (!wsUrl || !WebSocketImpl) return;
    const seq = ++connectSeq;
    let token;
    try {
      token = await getToken();
    } catch {
      scheduleReconnect();
      return;
    }
    if (!active || seq !== connectSeq || !token || token === 'fixture') return;

    let ws;
    try {
      ws = new WebSocketImpl(wsUrl);
    } catch {
      scheduleReconnect();
      return;
    }
    socket = ws;

    ws.onopen = () => {
      if (!active || socket !== ws) { try { ws.close(); } catch {}; return; }
      backoffMs = 3000;
      joinRef = String(refCounter++);
      try {
        ws.send(JSON.stringify({
          topic: 'realtime:public:zero_sync_signals',
          event: 'phx_join',
          payload: {
            config: {
              broadcast: { self: false },
              presence: { key: '' },
              postgres_changes: [{ event: '*', schema: 'public', table: 'zero_sync_signals' }]
            },
            access_token: token
          },
          ref: joinRef
        }));
      } catch {
        closeSocket();
        scheduleReconnect();
        return;
      }
      heartbeatTimer = setInterval(() => {
        if (!active || socket !== ws || ws.readyState !== 1) return;
        try {
          ws.send(JSON.stringify({
            topic: 'phoenix',
            event: 'heartbeat',
            payload: {},
            ref: String(refCounter++)
          }));
        } catch {}
      }, 25000);
    };

    ws.onmessage = event => {
      if (!active || socket !== ws) return;
      let msg;
      try {
        msg = JSON.parse(event.data);
      } catch {
        return;
      }
      if (msg.event === 'phx_reply' && msg.ref === joinRef) {
        setConnected(msg.payload?.status === 'ok');
      }
      if (msg.event === 'postgres_changes' ||
          ((msg.event === 'INSERT' || msg.event === 'UPDATE' || msg.event === 'DELETE') &&
            (!msg.payload?.table || msg.payload.table === 'zero_sync_signals'))) {
        try { onSignal(); } catch {}
      }
    };

    ws.onerror = () => {};
    ws.onclose = () => {
      if (socket !== ws) return;
      closeSocket();
      scheduleReconnect();
    };
  }

  return {
    start() {
      if (active) {
        if (!socket && !reconnectTimer) void connect();
        return;
      }
      active = true;
      backoffMs = 3000;
      void connect();
    },
    stop() {
      active = false;
      connectSeq++;
      closeSocket();
    },
    refresh() {
      if (!active) return;
      if ((typeof document !== 'undefined' && document.hidden) ||
          (typeof navigator !== 'undefined' && navigator.onLine === false)) {
        closeSocket();
      } else if (!socket) {
        backoffMs = 3000;
        clearTimers();
        void connect();
      }
    },
    isConnected: () => connected
  };
}
