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

  try {
    const dueRes = await fetch(`${base}/rest/v1/rpc/zero_internal_due_pushes`, {
      method: 'POST',
      headers: rpcHeaders,
      body: JSON.stringify({ window_minutes: 5 })
    });
    if (!dueRes.ok) {
      res.status(502).json({ error: 'due_query_failed' });
      return;
    }

    const items = await dueRes.json();
    const deliveredKeys = [];
    const expiredEndpoints = new Set();
    let sentCount = 0;

    for (const item of Array.isArray(items) ? items : []) {
      const subs = Array.isArray(item.subscriptions) ? item.subscriptions : [];
      if (!subs.length) continue;

      const notificationPayload = JSON.stringify({
        title: item.title || 'ZERO',
        body: item.kind === 'event' ? 'Calendar event reminder' : 'Task reminder',
        url: item.itemId ? `/?task=${encodeURIComponent(item.itemId)}` : '/',
        tag: item.dedupeKey
      });

      let anyDelivered = false;
      for (const subscription of subs) {
        try {
          const outcome = await sendWebPush({
            subscription,
            payload: notificationPayload,
            vapid: { publicKey, privateKey, subject }
          });
          if (outcome.ok) {
            anyDelivered = true;
            sentCount += 1;
          } else if (outcome.gone) {
            expiredEndpoints.add(subscription.endpoint);
          }
        } catch {
          // Leave transient endpoint failures unmarked for next retry window.
        }
      }
      if (anyDelivered && item.dedupeKey) {
        deliveredKeys.push(item.dedupeKey);
      }
    }

    if (deliveredKeys.length) {
      await fetch(`${base}/rest/v1/rpc/zero_internal_mark_pushes`, {
        method: 'POST',
        headers: rpcHeaders,
        body: JSON.stringify({ keys: deliveredKeys })
      });
    }

    if (expiredEndpoints.size) {
      await fetch(`${base}/rest/v1/rpc/zero_internal_prune_pushes`, {
        method: 'POST',
        headers: rpcHeaders,
        body: JSON.stringify({ endpoints: Array.from(expiredEndpoints) })
      });
    }

    res.status(200).json({
      processed: Array.isArray(items) ? items.length : 0,
      sent: sentCount,
      marked: deliveredKeys.length,
      pruned: expiredEndpoints.size
    });
  } catch {
    res.status(500).json({ error: 'dispatch_failed' });
  }
}
