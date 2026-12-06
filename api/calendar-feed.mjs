import { buildCalendarFeedIcs } from './_lib/ics-feed.mjs';

export default async function handler(req, res) {
  if (req.method !== 'GET') {
    res.status(405).json({ error: 'method_not_allowed' });
    return;
  }

  const rawToken = Array.isArray(req.query?.token) ? req.query.token[0] : req.query?.token;
  const token = String(rawToken ?? '').trim();
  if (!/^[a-f0-9]{64}$/i.test(token)) {
    res.status(404).send('Not found');
    return;
  }

  const supabaseUrl = process.env.SUPABASE_URL;
  const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY;
  if (!supabaseUrl || !serviceKey) {
    res.status(500).json({ error: 'server_unconfigured' });
    return;
  }

  try {
    const rpcRes = await fetch(`${supabaseUrl.replace(/\/$/, '')}/rest/v1/rpc/zero_internal_calendar_feed`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        apikey: serviceKey,
        Authorization: `Bearer ${serviceKey}`
      },
      body: JSON.stringify({ feed_token: token })
    });

    if (!rpcRes.ok) {
      res.status(502).json({ error: 'upstream_error' });
      return;
    }

    const payload = await rpcRes.json();
    if (!payload) {
      res.status(404).send('Not found');
      return;
    }

    const ics = buildCalendarFeedIcs(payload);
    res.setHeader('Content-Type', 'text/calendar; charset=utf-8');
    res.setHeader('Content-Disposition', 'inline; filename="zero.ics"');
    res.setHeader('Cache-Control', 'private, no-store, max-age=0');
    res.status(200).send(ics);
  } catch {
    res.status(500).json({ error: 'internal_error' });
  }
}
