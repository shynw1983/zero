import crypto from 'node:crypto';

export function fromBase64Url(input = '') {
  const padded = String(input).replace(/-/g, '+').replace(/_/g, '/') + '='.repeat((4 - (String(input).length % 4)) % 4);
  return Buffer.from(padded, 'base64');
}

export function toBase64Url(buf) {
  return Buffer.from(buf).toString('base64').replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/g, '');
}

export function createVapidAuthorization({ endpoint, subject, publicKeyB64Url, privateKeyB64Url, nowSeconds = Math.floor(Date.now() / 1000) }) {
  const pubRaw = fromBase64Url(publicKeyB64Url);
  if (pubRaw.length !== 65 || pubRaw[0] !== 0x04) {
    throw new Error('Invalid VAPID P-256 uncompressed public key');
  }
  const url = new URL(endpoint);
  const header = toBase64Url(Buffer.from(JSON.stringify({ typ: 'JWT', alg: 'ES256' })));
  const claims = toBase64Url(Buffer.from(JSON.stringify({
    aud: url.origin,
    exp: nowSeconds + 12 * 3600,
    sub: subject
  })));
  const unsigned = `${header}.${claims}`;
  const privateKey = crypto.createPrivateKey({
    key: {
      kty: 'EC',
      crv: 'P-256',
      x: toBase64Url(pubRaw.subarray(1, 33)),
      y: toBase64Url(pubRaw.subarray(33, 65)),
      d: privateKeyB64Url
    },
    format: 'jwk'
  });
  const sig = crypto.sign('sha256', Buffer.from(unsigned), { key: privateKey, dsaEncoding: 'ieee-p1363' });
  return `vapid t=${unsigned}.${toBase64Url(sig)}, k=${publicKeyB64Url}`;
}

export function encryptWebPushPayload({ payload, p256dhB64Url, authB64Url }) {
  const uaPublic = fromBase64Url(p256dhB64Url);
  const authSecret = fromBase64Url(authB64Url);
  if (uaPublic.length !== 65 || uaPublic[0] !== 0x04) {
    throw new Error('Invalid subscription p256dh key');
  }
  if (authSecret.length !== 16) {
    throw new Error('Invalid subscription auth secret');
  }

  const ecdh = crypto.createECDH('prime256v1');
  const asPublic = ecdh.generateKeys();
  const ecdhSecret = ecdh.computeSecret(uaPublic);
  const salt = crypto.randomBytes(16);

  const keyInfo = Buffer.concat([Buffer.from('WebPush: info\0'), uaPublic, asPublic]);
  const ikm = Buffer.from(crypto.hkdfSync('sha256', ecdhSecret, authSecret, keyInfo, 32));
  const cek = Buffer.from(crypto.hkdfSync('sha256', ikm, salt, Buffer.from('Content-Encoding: aes128gcm\0'), 16));
  const nonce = Buffer.from(crypto.hkdfSync('sha256', ikm, salt, Buffer.from('Content-Encoding: nonce\0'), 12));

  const plaintext = Buffer.concat([Buffer.from(String(payload ?? ''), 'utf8'), Buffer.from([0x02])]);
  const cipher = crypto.createCipheriv('aes-128-gcm', cek, nonce);
  const encrypted = Buffer.concat([cipher.update(plaintext), cipher.final(), cipher.getAuthTag()]);

  const header = Buffer.alloc(21 + asPublic.length);
  salt.copy(header, 0);
  header.writeUInt32BE(4096, 16);
  header[20] = asPublic.length;
  asPublic.copy(header, 21);

  return Buffer.concat([header, encrypted]);
}

// Keep the registration RPC and sender on the same provider policy.
export function isPushEndpoint(endpoint) {
  if (typeof endpoint !== 'string' || endpoint.length > 4096 || /[\s\\#\x00-\x1f\x7f]/.test(endpoint)) return false;
  return /^https:\/\/(?:fcm\.googleapis\.com|updates\.push\.services\.mozilla\.com|(?:[a-z0-9-]+\.)+push\.apple\.com|(?:[a-z0-9-]+\.)+notify\.windows\.com)(?::443)?\/[^/].*$/i.test(endpoint);
}

export async function sendWebPush({ subscription, payload, vapid, fetchImpl = fetch }) {
  if (!isPushEndpoint(subscription.endpoint)) return {ok:false, gone:true};
  const body = encryptWebPushPayload({
    payload: typeof payload === 'string' ? payload : JSON.stringify(payload),
    p256dhB64Url: subscription.p256dh,
    authB64Url: subscription.auth
  });
  const authHeader = createVapidAuthorization({
    endpoint: subscription.endpoint,
    subject: vapid.subject || 'mailto:support@zero2do.app',
    publicKeyB64Url: vapid.publicKey,
    privateKeyB64Url: vapid.privateKey
  });

  const res = await fetchImpl(subscription.endpoint, {
    method: 'POST',
    redirect: 'error',
    signal: AbortSignal.timeout(8000),
    headers: {
      Authorization: authHeader,
      'Content-Encoding': 'aes128gcm',
      'Content-Type': 'application/octet-stream',
      TTL: '300',
      Urgency: 'high'
    },
    body
  });
  return { ok: res.ok, status: res.status, gone: res.status === 404 || res.status === 410 };
}
