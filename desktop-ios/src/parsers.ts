import { Channel, PlaylistConfig, VodItem } from './types';

export function parseM3u(raw: string): Channel[] {
  const lines = raw.split(/\r?\n/).map((l) => l.trim()).filter(Boolean);
  const channels: Channel[] = [];
  let pendingName = '';
  let pendingGroup = 'Allgemein';
  let pendingLogo = '';
  let pendingTvgId = '';
  let idx = 1;

  for (const line of lines) {
    if (line.toUpperCase().startsWith('#EXTINF')) {
      const getAttr = (k: string) => {
        const m = line.match(new RegExp(`${k}="([^"]*)"`, 'i'));
        return m ? m[1] : '';
      };
      pendingTvgId = getAttr('tvg-id');
      pendingLogo = getAttr('tvg-logo');
      pendingGroup = getAttr('group-title') || 'Allgemein';
      const comma = line.lastIndexOf(',');
      pendingName = comma >= 0 ? line.slice(comma + 1).trim() : getAttr('tvg-name') || `Sender ${idx}`;
    } else if (!line.startsWith('#')) {
      const name = pendingName || `Sender ${idx}`;
      const badge = /4k|uhd/i.test(name) ? '4K' : /fhd/i.test(name) ? 'FHD' : /hd/i.test(name) ? 'HD' : 'SD';
      channels.push({
        id: `${pendingTvgId || 'ch'}_${idx}`,
        number: idx,
        name,
        group: pendingGroup,
        streamUrl: line,
        logoUrl: pendingLogo,
        tvgId: pendingTvgId || name,
        badge,
        show: `${name} Live`,
        timeRange: 'Live',
        progress: 0.45
      });
      idx++;
      pendingName = '';
      pendingGroup = 'Allgemein';
      pendingLogo = '';
      pendingTvgId = '';
    }
  }
  return channels;
}

export async function loadXtream(config: PlaylistConfig): Promise<{ channels: Channel[]; vod: VodItem[] }> {
  const base = config.xtreamHost.trim().replace(/\/+$/, '');
  const host = /^https?:\/\//i.test(base) ? base : `http://${base}`;
  const q = `username=${encodeURIComponent(config.xtreamUser.trim())}&password=${encodeURIComponent(config.xtreamPass.trim())}`;

  const [catRes, liveRes, vodCatRes, vodRes] = await Promise.all([
    fetch(`${host}/player_api.php?${q}&action=get_live_categories`).then((r) => r.json()),
    fetch(`${host}/player_api.php?${q}&action=get_live_streams`).then((r) => r.json()),
    fetch(`${host}/player_api.php?${q}&action=get_vod_categories`).then((r) => r.json()).catch(() => []),
    fetch(`${host}/player_api.php?${q}&action=get_vod_streams`).then((r) => r.json()).catch(() => [])
  ]);

  const liveCats = new Map<string, string>((catRes || []).map((c: any) => [String(c.category_id), String(c.category_name)]));
  const vodCats = new Map<string, string>((vodCatRes || []).map((c: any) => [String(c.category_id), String(c.category_name)]));

  const channels: Channel[] = (liveRes || []).slice(0, 1000).map((s: any, i: number) => {
    const name = String(s.name || `Sender ${i + 1}`);
    return {
      id: `xt_${s.stream_id}`,
      number: Number(s.num || i + 1),
      name,
      group: liveCats.get(String(s.category_id)) || 'Live TV',
      streamUrl: `${host}/live/${config.xtreamUser}/${config.xtreamPass}/${s.stream_id}.m3u8`,
      logoUrl: s.stream_icon || '',
      tvgId: s.epg_channel_id || name,
      badge: /4k|uhd/i.test(name) ? '4K' : 'HD',
      show: `${name} Live`,
      timeRange: 'Live',
      progress: 0.4
    };
  });

  const vod: VodItem[] = (vodRes || []).slice(0, 200).map((m: any) => ({
    id: `vod_${m.stream_id}`,
    title: String(m.name || 'Film'),
    type: 'movie' as const,
    genre: vodCats.get(String(m.category_id)) || 'Filme',
    year: String(m.year || '—'),
    rating: String(m.rating || '—').slice(0, 3),
    quality: 'HD',
    durationOrSeasons: 'Film',
    synopsis: String(m.plot || ''),
    posterUrl: m.stream_icon || '',
    streamUrl: `${host}/movie/${config.xtreamUser}/${config.xtreamPass}/${m.stream_id}.${m.container_extension || 'mp4'}`,
    gradient: 'from-slate-700/60 to-zinc-950'
  }));

  return { channels, vod };
}
