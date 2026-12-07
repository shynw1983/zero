import {randomUUID} from 'node:crypto';
import { sendWebPush } from './_lib/web-push.mjs';

export default async function handler(req, res) {
  if (req.method !== 'GET' && req.method !== 'POST') {
    res.status(405).json({ error: 'method_not_allowed' });
    return;
  }

  const cronSecret = process.env.CRON_SECRET;
  const auth = String(req.headers?.authorization ?? '');
  if (!cronSecret || auth !== `Bearer ${cronSecret}`) {
    res.status(401).json({ error: 'unauthorized' });
    return;
  }

  const supabaseUrl = process.env.SUPABASE_URL;
  const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY;
  const publicKey = process.env.VAPID_PUBLIC_KEY;
  const privateKey = process.env.VAPID_PRIVATE_KEY;
  const subject = process.env.VAPID_SUBJECT || 'mailto:support@zero2do.app';
  if (!supabaseUrl || !serviceKey || !publicKey || !privateKey) {
    res.status(500).json({ error: 'server_unconfigured' });
    return;
  }

  const base = supabaseUrl.replace(/\/$/, '');
  const rpcHeaders = {
    'Content-Type': 'application/json',
    apikey: serviceKey,
    Authorization: `Bearer ${serviceKey}`
  };

  async function rpc(name, args) {
    const response = await fetch(base + '/rest/v1/rpc/zero_internal_' + name, {
      method: 'POST', headers: rpcHeaders, body: JSON.stringify(args), signal: AbortSignal.timeout(8000)
    });
    if (!response.ok) throw Error(name);
    return response;
  }

  try {
    const deadline = Date.now() + 35_000;
    let processed = 0, sent = 0, pruned = 0;
    do {
      const receipt = randomUUID();
      const items = await (await rpc('claim_pushes', {delivery_receipt:receipt, window_minutes:60})).json();
      if (!items.length) break;
      const delivered = [], gone = [];
      await Promise.all(items.map(async item => {
        const [subscription] = item.subscriptions;
        const payload = {
          title: item.title || 'ZERO', body: item.kind === 'event' ? 'Calendar event reminder' : 'Task reminder',
          url: item.itemId ? '/?task=' + encodeURIComponent(item.itemId) : '/', tag:item.dedupeKey
        };
        try {
          const result = await sendWebPush({subscription, payload, vapid:{publicKey, privateKey, subject}});
          if (result.ok) delivered.push(item.dedupeKey);
          else if (result.gone) gone.push(item.dedupeKey);
        } catch {
          // The lease expires so that a later dispatch can retry this device.
        }
      }));
      await rpc('finish_pushes', {delivery_receipt:receipt, delivered, gone});
      sent += delivered.length;
      pruned += gone.length;
      processed += items.length;
      if (items.length < 16) break;
    } while (Date.now() < deadline);
    res.status(200).json({processed, sent, marked:sent, pruned});
  } catch {
    res.status(502).json({error:'dispatch_failed'});
  }
}
