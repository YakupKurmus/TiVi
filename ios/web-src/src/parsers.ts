import { Channel, EpgProgram, Episode, PlaylistConfig, VodItem } from './types';

export interface M3uParseResult {
  channels: Channel[];
  detectedEpgUrl?: string;
}

const ATTR_RE = /([a-zA-Z0-9_-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s,]+))/g;

export function decodeHtmlEntities(input: string): string {
  if (!input || !input.includes('&')) return input;
  const decodeOnce = (str: string) =>
    str
      .replace(/&amp;/gi, '&')
      .replace(/&lt;/gi, '<')
      .replace(/&gt;/gi, '>')
      .replace(/&quot;/gi, '"')
      .replace(/&apos;/gi, "'")
      .replace(/&nbsp;/gi, ' ')
      .replace(/&#x([0-9a-f]+);/gi, (_, hex) => {
        const cp = parseInt(hex, 16);
        return Number.isFinite(cp) ? String.fromCodePoint(cp) : '';
      })
      .replace(/&#(\d+);/g, (_, dec) => {
        const cp = parseInt(dec, 10);
        return Number.isFinite(cp) ? String.fromCodePoint(cp) : '';
      });
  // Decode up to 2 passes to handle double-encoded XMLTV/M3U strings (e.g. &amp;gt;)
  return decodeOnce(decodeOnce(input));
}

/**
 * Fetches text from a URL and transparently decompresses GZIP (.m3u.gz / .xml.gz)
 * when the server returns raw gzip bytes.
 */
export async function fetchTextMaybeGzip(url: string): Promise<string> {
  const res = await fetch(url);
  if (!res.ok) throw new Error(`HTTP ${res.status}`);
  const buf = await res.arrayBuffer();
  const bytes = new Uint8Array(buf);
  if (bytes.length >= 2 && bytes[0] === 0x1f && bytes[1] === 0x8b && typeof DecompressionStream !== 'undefined') {
    const stream = new Blob([bytes]).stream().pipeThrough(new DecompressionStream('gzip'));
    return await new Response(stream).text();
  }
  return new TextDecoder('utf-8').decode(bytes);
}

function parseAttrs(segment: string): Record<string, string> {
  const attrs: Record<string, string> = {};
  ATTR_RE.lastIndex = 0;
  let m: RegExpExecArray | null;
  while ((m = ATTR_RE.exec(segment)) !== null) {
    attrs[m[1].toLowerCase()] = m[2] ?? m[3] ?? m[4] ?? '';
  }
  return attrs;
}

function findDisplayNameComma(line: string): number {
  let inDouble = false;
  let inSingle = false;
  let lastComma = -1;
  for (let i = 0; i < line.length; i++) {
    const ch = line[i];
    if (ch === '"' && !inSingle) inDouble = !inDouble;
    else if (ch === "'" && !inDouble) inSingle = !inSingle;
    else if (ch === ',' && !inDouble && !inSingle) lastComma = i;
  }
  return lastComma >= 0 ? lastComma : line.lastIndexOf(',');
}

/**
 * Parses an entire M3U/M3U8 playlist with zero channel cap, supporting UTF-8 BOM,
 * #EXTGRP, url-tvg/x-tvg-url header EPG detection, quoted/unquoted attributes, and tvg-chno.
 */
export function parseM3uWithMeta(raw: string): M3uParseResult {
  const clean = raw.charCodeAt(0) === 0xfeff ? raw.slice(1) : raw;
  const lines = clean.split(/\r?\n/);
  const channels: Channel[] = [];
  let detectedEpgUrl: string | undefined;

  let pendingName = '';
  let pendingGroup = '';
  let pendingLogo = '';
  let pendingTvgId = '';
  let pendingNumber: number | null = null;
  let idx = 1;

  for (let i = 0; i < lines.length; i++) {
    const line = lines[i].trim();
    if (!line) continue;

    if (line.toUpperCase().startsWith('#EXTM3U')) {
      const attrs = parseAttrs(line);
      const epg = attrs['url-tvg'] || attrs['x-tvg-url'] || attrs['tvg-url'];
      if (epg) {
        detectedEpgUrl = epg.split(',').find((u) => /^https?:\/\//i.test(u.trim()))?.trim() || epg.trim();
      }
    } else if (line.toUpperCase().startsWith('#EXTINF')) {
      const comma = findDisplayNameComma(line);
      const header = comma >= 0 ? line.slice(0, comma) : line;
      const attrs = parseAttrs(header);
      pendingTvgId = decodeHtmlEntities((attrs['tvg-id'] || '').trim());
      pendingLogo = (attrs['tvg-logo'] || attrs['logo'] || '').trim();
      const grp = decodeHtmlEntities((attrs['group-title'] || attrs['tvg-group'] || '').trim());
      if (grp) pendingGroup = grp;
      const chNo = Number(attrs['tvg-chno'] || attrs['channel-number']);
      pendingNumber = Number.isFinite(chNo) && chNo > 0 ? chNo : null;
      const display = decodeHtmlEntities(comma >= 0 ? line.slice(comma + 1).trim() : '');
      pendingName = display || decodeHtmlEntities((attrs['tvg-name'] || '').trim()) || `Sender ${idx}`;
    } else if (line.toUpperCase().startsWith('#EXTGRP:')) {
      const grp = decodeHtmlEntities(line.slice(8).trim());
      if (grp) pendingGroup = grp;
    } else if (line.startsWith('#')) {
      // Skip comments / #EXTVLCOPT / #KODIPROP without losing pending metadata
    } else {
      const name = pendingName || `Sender ${idx}`;
      const group = pendingGroup || 'Allgemein';
      const tvgId = pendingTvgId || name;
      const badge = /4k|uhd/i.test(name) ? '4K' : /fhd|1080/i.test(name) ? 'FHD' : /hd/i.test(name) ? 'HD' : 'SD';
      channels.push({
        id: `${tvgId.slice(0, 40)}_${idx}`,
        number: pendingNumber ?? idx,
        name,
        group,
        streamUrl: line,
        logoUrl: pendingLogo,
        tvgId,
        badge,
        show: undefined,
        timeRange: 'Live'
      });
      idx++;
      pendingName = '';
      pendingGroup = '';
      pendingLogo = '';
      pendingTvgId = '';
      pendingNumber = null;
    }
  }
  return { channels, detectedEpgUrl };
}

export function parseM3u(raw: string): Channel[] {
  return parseM3uWithMeta(raw).channels;
}

function parseXmltvDate(raw: string | null): number {
  if (!raw) return 0;
  const m = raw.trim().match(/^(\d{4})(\d{2})(\d{2})(\d{2})(\d{2})(\d{2})(?:\s*([+-]\d{2}):?(\d{2}))?/);
  if (!m) return 0;
  const [, y, mo, d, h, mi, s, tzH, tzM] = m;
  let ms = Date.UTC(Number(y), Number(mo) - 1, Number(d), Number(h), Number(mi), Number(s));
  if (tzH && tzM) {
    const sign = tzH.startsWith('-') ? -1 : 1;
    const offsetMin = sign * (Math.abs(Number(tzH)) * 60 + Number(tzM));
    ms -= offsetMin * 60_000;
  }
  return ms;
}

export function parseXmltv(xml: string, allowedKeys?: Set<string>): Record<string, EpgProgram[]> {
  const byChannel: Record<string, EpgProgram[]> = {};
  const now = Date.now();
  const minMs = now - 12 * 3600_000;
  const maxMs = now + 48 * 3600_000;

  try {
    const doc = new DOMParser().parseFromString(xml, 'text/xml');
    const nodes = doc.getElementsByTagName('programme');
    for (let i = 0; i < nodes.length; i++) {
      const el = nodes[i];
      const ch = (el.getAttribute('channel') || '').trim();
      if (!ch) continue;
      const key = ch.toLowerCase();
      if (allowedKeys && allowedKeys.size > 0 && !allowedKeys.has(key)) continue;
      const startMs = parseXmltvDate(el.getAttribute('start'));
      const endMs = parseXmltvDate(el.getAttribute('stop'));
      if (!startMs || endMs <= startMs || endMs < minMs || startMs > maxMs) continue;
      const title = decodeHtmlEntities(el.getElementsByTagName('title')[0]?.textContent?.trim() || '');
      if (!title) continue;
      const description = decodeHtmlEntities(el.getElementsByTagName('desc')[0]?.textContent?.trim() || '');
      (byChannel[key] ||= []).push({
        id: `epg_${key}_${i}`,
        channelKey: ch,
        title,
        description,
        startMs,
        endMs
      });
    }
    for (const list of Object.values(byChannel)) {
      list.sort((a, b) => a.startMs - b.startMs);
    }
  } catch {
    // Return partial EPG map if XML is malformed
  }
  return byChannel;
}

export function attachEpgToChannels(
  channels: Channel[],
  epgMap: Record<string, EpgProgram[]>,
  offsetMin = 0
): Channel[] {
  const now = Date.now();
  const offsetMs = offsetMin * 60_000;
  const fmt = (ms: number) => new Date(ms).toLocaleTimeString('de-DE', { hour: '2-digit', minute: '2-digit' });
  return channels.map((ch) => {
    const list = epgMap[(ch.tvgId || '').toLowerCase()] || epgMap[ch.name.toLowerCase()];
    if (!list || !list.length) return ch;
    const liveIdx = list.findIndex((p) => now >= p.startMs + offsetMs && now <= p.endMs + offsetMs);
    const cur = liveIdx >= 0 ? list[liveIdx] : list.find((p) => p.endMs + offsetMs >= now) || list[0];
    const next = liveIdx >= 0 ? list[liveIdx + 1] : list[1];
    const curStart = cur.startMs + offsetMs;
    const curEnd = cur.endMs + offsetMs;
    const total = Math.max(1, curEnd - curStart);
    const progress = Math.max(0, Math.min(1, (now - curStart) / total));
    return {
      ...ch,
      show: cur.title,
      timeRange: `${fmt(curStart)} – ${fmt(curEnd)}`,
      progress,
      nextShow: next?.title,
      nextTime: next ? `${fmt(next.startMs + offsetMs)} – ${fmt(next.endMs + offsetMs)}` : undefined
    };
  });
}

function normalizeHost(raw: string): string {
  const base = raw.trim().replace(/\/+$/, '');
  return /^https?:\/\//i.test(base) ? base : `http://${base}`;
}

export function xtreamXmltvUrl(config: PlaylistConfig): string {
  const host = normalizeHost(config.xtreamHost);
  const q = `username=${encodeURIComponent(config.xtreamUser.trim())}&password=${encodeURIComponent(config.xtreamPass.trim())}`;
  return `${host}/xmltv.php?${q}`;
}

export function buildXtreamCatchupUrl(
  config: PlaylistConfig,
  channelId: string,
  startMs: number,
  endMs: number
): string {
  const host = normalizeHost(config.xtreamHost);
  const encUser = encodeURIComponent(config.xtreamUser.trim());
  const encPass = encodeURIComponent(config.xtreamPass.trim());
  const ext = config.xtreamFormat || 'm3u8';
  const match = channelId.match(/^xt_([^_]+)_/);
  const streamId = match ? match[1] : channelId;
  const durationMin = Math.max(1, Math.round((endMs - startMs) / 60_000));
  const d = new Date(startMs);
  const pad = (n: number) => String(n).padStart(2, '0');
  const startFmt = `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}:${pad(d.getHours())}-${pad(d.getMinutes())}`;
  return `${host}/timeshift/${encUser}/${encPass}/${durationMin}/${startFmt}/${streamId}.${ext}`;
}

async function fetchJsonStrict(url: string): Promise<any> {
  const res = await fetch(url);
  if (!res.ok) throw new Error(`Server antwortete mit HTTP ${res.status}`);
  return await res.json();
}

/**
 * Loads the ENTIRE Xtream playlist (ALL live channels, ALL movies, ALL series — no slice limits).
 */
export async function loadXtream(
  config: PlaylistConfig,
  onProgress?: (msg: string) => void
): Promise<{ channels: Channel[]; vod: VodItem[]; movieCount: number; seriesCount: number }> {
  const host = normalizeHost(config.xtreamHost);
  const user = config.xtreamUser.trim();
  const pass = config.xtreamPass.trim();
  const encUser = encodeURIComponent(user);
  const encPass = encodeURIComponent(pass);
  const ext = config.xtreamFormat || 'm3u8';
  const q = `username=${encUser}&password=${encPass}`;

  onProgress?.('Lade alle Live-Sender, Filme & Serien (Xtream)…');
  const [catRes, liveRes, vodCatRes, vodRes, serCatRes, serRes] = await Promise.all([
    fetchJsonStrict(`${host}/player_api.php?${q}&action=get_live_categories`).catch(() => []),
    fetchJsonStrict(`${host}/player_api.php?${q}&action=get_live_streams`),
    fetchJsonStrict(`${host}/player_api.php?${q}&action=get_vod_categories`).catch(() => []),
    fetchJsonStrict(`${host}/player_api.php?${q}&action=get_vod_streams`).catch(() => []),
    fetchJsonStrict(`${host}/player_api.php?${q}&action=get_series_categories`).catch(() => []),
    fetchJsonStrict(`${host}/player_api.php?${q}&action=get_series`).catch(() => [])
  ]);

  if (!Array.isArray(liveRes) && liveRes && typeof liveRes === 'object') {
    const auth = (liveRes as any)?.user_info?.auth;
    if (auth === 0 || auth === '0' || (liveRes as any)?.user_info?.status === 'Expired') {
      throw new Error('Xtream-Login fehlgeschlagen (Benutzername, Passwort oder Abo ungültig)');
    }
  }

  const liveCats = new Map<string, string>(
    (Array.isArray(catRes) ? catRes : []).map((c: any) => [String(c.category_id), decodeHtmlEntities(String(c.category_name || ''))])
  );
  const vodCats = new Map<string, string>(
    (Array.isArray(vodCatRes) ? vodCatRes : []).map((c: any) => [String(c.category_id), decodeHtmlEntities(String(c.category_name || ''))])
  );
  const serCats = new Map<string, string>(
    (Array.isArray(serCatRes) ? serCatRes : []).map((c: any) => [String(c.category_id), decodeHtmlEntities(String(c.category_name || ''))])
  );

  const liveArr = Array.isArray(liveRes) ? liveRes : [];
  const channels: Channel[] = liveArr.map((s: any, i: number) => {
    const name = decodeHtmlEntities(String(s.name || `Sender ${i + 1}`));
    const badge = /4k|uhd/i.test(name) ? '4K' : /fhd/i.test(name) ? 'FHD' : /hd/i.test(name) ? 'HD' : 'SD';
    return {
      id: `xt_${s.stream_id}_${i + 1}`,
      number: Number(s.num || i + 1),
      name,
      group: liveCats.get(String(s.category_id)) || 'Live TV',
      streamUrl: `${host}/live/${encUser}/${encPass}/${s.stream_id}.${ext}`,
      logoUrl: s.stream_icon || '',
      tvgId: s.epg_channel_id || name,
      badge,
      timeRange: 'Live',
      tvArchive: Boolean(Number(s.tv_archive)),
      tvArchiveDuration: Number(s.tv_archive_duration || 0) || undefined
    };
  });

  const vodArr = Array.isArray(vodRes) ? vodRes : [];
  const movies: VodItem[] = vodArr.map((m: any, i: number) => ({
    id: `vod_${m.stream_id}_${i + 1}`,
    title: decodeHtmlEntities(String(m.name || 'Film')),
    type: 'movie' as const,
    genre: vodCats.get(String(m.category_id)) || 'Filme',
    year: String(m.year || '—'),
    rating: String(m.rating || '—').slice(0, 3),
    quality: /4k|uhd/i.test(String(m.name || '')) ? '4K' : 'HD',
    durationOrSeasons: 'Film',
    synopsis: decodeHtmlEntities(String(m.plot || '')),
    posterUrl: m.stream_icon || '',
    streamUrl: `${host}/movie/${encUser}/${encPass}/${m.stream_id}.${String(m.container_extension || 'mp4').trim().replace(/^\./, '') || 'mp4'}`,
    gradient: 'from-slate-700/60 to-zinc-950'
  }));

  const serArr = Array.isArray(serRes) ? serRes : [];
  const series: VodItem[] = serArr.map((s: any, i: number) => ({
    id: `ser_${s.series_id ?? i + 1}`,
    title: decodeHtmlEntities(String(s.name || 'Serie')),
    type: 'series' as const,
    genre: serCats.get(String(s.category_id)) || 'Serien',
    year: String(s.releaseDate || '').slice(0, 4) || '—',
    rating: String(s.rating || '—').slice(0, 3),
    quality: 'HD',
    durationOrSeasons: 'Serie',
    synopsis: decodeHtmlEntities(String(s.plot || '')),
    posterUrl: s.cover || '',
    gradient: 'from-indigo-900/50 to-zinc-950',
    episodes: []
  }));

  return {
    channels,
    vod: [...movies, ...series],
    movieCount: movies.length,
    seriesCount: series.length
  };
}

function normalizeTrailerUrl(raw: unknown): string | undefined {
  if (typeof raw !== 'string') return undefined;
  const s = raw.trim();
  if (!s || s === '0' || /^null|none|undefined$/i.test(s)) return undefined;
  if (/^https?:\/\//i.test(s)) return s;
  if (/^[A-Za-z0-9_-]{6,20}$/.test(s)) {
    return `https://www.youtube.com/watch?v=${encodeURIComponent(s)}`;
  }
  return undefined;
}

function firstBackdrop(raw: unknown): string | undefined {
  if (Array.isArray(raw)) {
    const first = raw.find((x) => typeof x === 'string' && /^https?:\/\//i.test(x.trim()));
    return typeof first === 'string' ? first.trim() : undefined;
  }
  if (typeof raw === 'string' && /^https?:\/\//i.test(raw.trim())) {
    return raw.trim();
  }
  return undefined;
}

export async function loadXtreamVodInfo(
  config: PlaylistConfig,
  vodId: string
): Promise<{ trailerUrl?: string; backdropUrl?: string; synopsis?: string; duration?: string; cast?: string; director?: string; tmdbId?: string }> {
  const host = normalizeHost(config.xtreamHost);
  const encUser = encodeURIComponent(config.xtreamUser.trim());
  const encPass = encodeURIComponent(config.xtreamPass.trim());
  const q = `username=${encUser}&password=${encPass}`;
  const res = await fetch(`${host}/player_api.php?${q}&action=get_vod_info&vod_id=${encodeURIComponent(vodId)}`);
  if (!res.ok) throw new Error(`HTTP ${res.status}`);
  const root = await res.json();
  const info = root?.info || {};
  const rawCast = info.cast || info.actors;
  const rawTmdb = info.tmdb_id || root?.movie_data?.tmdb_id;
  return {
    trailerUrl: normalizeTrailerUrl(info.youtube_trailer || info.trailer),
    backdropUrl: firstBackdrop(info.backdrop_path),
    synopsis: typeof info.plot === 'string' && info.plot.trim() ? decodeHtmlEntities(info.plot.trim()) : undefined,
    duration: typeof info.duration === 'string' && info.duration.trim() ? info.duration.trim() : undefined,
    cast: typeof rawCast === 'string' && rawCast.trim() ? decodeHtmlEntities(rawCast.trim()) : undefined,
    director: typeof info.director === 'string' && info.director.trim() ? decodeHtmlEntities(info.director.trim()) : undefined,
    tmdbId: rawTmdb && String(rawTmdb) !== '0' ? String(rawTmdb) : undefined
  };
}

export async function loadXtreamSeriesDetails(
  config: PlaylistConfig,
  seriesId: string
): Promise<{ episodes: Episode[]; trailerUrl?: string; backdropUrl?: string; synopsis?: string; cast?: string; director?: string; tmdbId?: string }> {
  const host = normalizeHost(config.xtreamHost);
  const user = config.xtreamUser.trim();
  const pass = config.xtreamPass.trim();
  const encUser = encodeURIComponent(user);
  const encPass = encodeURIComponent(pass);
  const q = `username=${encUser}&password=${encPass}`;
  const res = await fetch(`${host}/player_api.php?${q}&action=get_series_info&series_id=${encodeURIComponent(seriesId)}`);
  if (!res.ok) throw new Error(`HTTP ${res.status}`);
  const root = await res.json();
  const info = root?.info || {};
  const epsObj = root?.episodes || {};
  const list: Episode[] = [];
  for (const [seasonKey, arr] of Object.entries(epsObj)) {
    const season = Number(seasonKey) || 1;
    if (!Array.isArray(arr)) continue;
    arr.forEach((ep: any, idx: number) => {
      const epId = String(ep.id ?? `${season}_${idx + 1}`);
      const ext = String(ep.container_extension || 'mp4').trim().replace(/^\./, '') || 'mp4';
      list.push({
        id: epId,
        season,
        number: Number(ep.episode_num || idx + 1),
        title: decodeHtmlEntities(String(ep.title || `Folge ${idx + 1}`)),
        duration: String(ep?.info?.duration || '—'),
        streamUrl: `${host}/series/${encUser}/${encPass}/${epId}.${ext}`,
        progress: 0
      });
    });
  }
  const rawCast = info.cast || info.actors;
  const rawTmdb = info.tmdb_id;
  return {
    episodes: list.sort((a, b) => a.season - b.season || a.number - b.number),
    trailerUrl: normalizeTrailerUrl(info.youtube_trailer || info.trailer),
    backdropUrl: firstBackdrop(info.backdrop_path),
    synopsis: typeof info.plot === 'string' && info.plot.trim() ? decodeHtmlEntities(info.plot.trim()) : undefined,
    cast: typeof rawCast === 'string' && rawCast.trim() ? decodeHtmlEntities(rawCast.trim()) : undefined,
    director: typeof info.director === 'string' && info.director.trim() ? decodeHtmlEntities(info.director.trim()) : undefined,
    tmdbId: rawTmdb && String(rawTmdb) !== '0' ? String(rawTmdb) : undefined
  };
}

export async function loadXtreamSeriesEpisodes(config: PlaylistConfig, seriesId: string): Promise<Episode[]> {
  const details = await loadXtreamSeriesDetails(config, seriesId);
  return details.episodes;
}

export function normalizeTitleForMatch(raw: string): string {
  return String(raw || '')
    .replace(/^[^|/:]{1,14}[|/:]\s*/u, '')
    .replace(/\[[^\]]*\]|\([^)]*\)/g, ' ')
    .replace(/\b(4k|uhd|fhd|hd|sd|1080p|720p|2160p|hevc|h265|x265|multi|dual|sub|dub|extended|uncut|imax)\b/gi, ' ')
    .replace(/[^\p{L}\p{N}\s]/gu, ' ')
    .replace(/\s+/g, ' ')
    .trim()
    .toLowerCase();
}

export function detectSourceLanguageFlag(text: string): { code: string; flag: string } {
  const s = ` ${String(text || '').toUpperCase()} `;
  const rules: Array<[RegExp, string, string]> = [
    [/\b(DE|GER|DEUTSCH|GERMAN)\b/, 'DE', '🇩🇪'],
    [/\b(TR|TUR|TÜRK|TURK|TURKISH)\b/, 'TR', '🇹🇷'],
    [/\b(EN|ENG|ENGLISH|UK|US|USA)\b/, 'EN', '🇺🇸'],
    [/\b(SV|SE|SVENSKA|SWEDISH)\b/, 'SV', '🇸🇪'],
    [/\b(IT|ITA|ITALIAN|ITALIANO)\b/, 'IT', '🇮🇹'],
    [/\b(GR|GRE|GREEK|HELLAS)\b/, 'GR', '🇬🇷'],
    [/\b(FR|FRE|FRENCH|FRANCAIS|FRANÇAIS)\b/, 'FR', '🇫🇷'],
    [/\b(ES|ESP|SPANISH|ESPAÑOL|LATINO)\b/, 'ES', '🇪🇸'],
    [/\b(PT|POR|PORTUGUESE|BR)\b/, 'PT', '🇵🇹'],
    [/\b(PL|POL|POLISH|POLSKI)\b/, 'PL', '🇵🇱'],
    [/\b(NL|DUT|DUTCH|NEDERLANDS)\b/, 'NL', '🇳🇱'],
    [/\b(RU|RUS|RUSSIAN)\b/, 'RU', '🇷🇺'],
    [/\b(AR|ARA|ARABIC)\b/, 'AR', '🇸🇦'],
    [/\b(AL|ALB|ALBANIAN|SHQIP)\b/, 'AL', '🇦🇱'],
    [/\b(EXYU|YU|HR|SR|BS|CRO|SERB)\b/, 'YU', '🇭🇷'],
    [/\b(RO|RUM|ROMANIAN)\b/, 'RO', '🇷🇴'],
    [/\b(NO|NOR|NORSK)\b/, 'NO', '🇳🇴'],
    [/\b(DK|DAN|DANSK)\b/, 'DK', '🇩🇰'],
    [/\b(FI|FIN|SUOMI)\b/, 'FI', '🇫🇮']
  ];
  for (const [re, code, flag] of rules) {
    if (re.test(s)) return { code, flag };
  }
  return { code: 'INT', flag: '🌐' };
}

export function extractYouTubeId(url: string): string | undefined {
  const m = String(url || '').match(/(?:youtube\.com\/(?:watch\?v=|embed\/|shorts\/)|youtu\.be\/)([A-Za-z0-9_-]{11})/);
  return m?.[1];
}

export function getTrailerThumbnail(url: string, fallback?: string): string | undefined {
  const ytId = extractYouTubeId(url);
  if (ytId) return `https://i.ytimg.com/vi/${ytId}/hqdefault.jpg`;
  return fallback;
}

export function parseCastList(cast?: string, director?: string): Array<{ name: string; role: string; initials: string }> {
  const out: Array<{ name: string; role: string; initials: string }> = [];
  const seen = new Set<string>();
  const toInitials = (name: string) =>
    name
      .split(/\s+/)
      .filter(Boolean)
      .slice(0, 2)
      .map((p) => p[0]?.toUpperCase() ?? '')
      .join('') || '?';

  if (cast) {
    for (const part of cast.split(/[,;/]+/)) {
      const name = part.trim();
      if (!name || seen.has(name.toLowerCase())) continue;
      seen.add(name.toLowerCase());
      out.push({ name, role: 'Besetzung', initials: toInitials(name) });
    }
  }
  if (director) {
    for (const part of director.split(/[,;/]+/)) {
      const name = part.trim();
      if (!name || seen.has(name.toLowerCase())) continue;
      seen.add(name.toLowerCase());
      out.push({ name, role: 'Regie', initials: toInitials(name) });
    }
  }
  return out;
}

export function findSameMovieSources(
  item: VodItem,
  catalog: VodItem[]
): Array<{ item: VodItem; flag: string; langCode: string }> {
  const targetNorm = normalizeTitleForMatch(item.title);
  if (!targetNorm) return [];
  const matches: Array<{ item: VodItem; flag: string; langCode: string }> = [];
  const seenIds = new Set<string>();
  for (const cand of catalog) {
    if (cand.type !== item.type) continue;
    if (seenIds.has(cand.id)) continue;
    if (normalizeTitleForMatch(cand.title) !== targetNorm) continue;
    seenIds.add(cand.id);
    const { code, flag } = detectSourceLanguageFlag(`${cand.genre} ${cand.title}`);
    matches.push({ item: cand, flag, langCode: code });
  }
  return matches.sort((a, b) => {
    if (a.item.id === item.id) return -1;
    if (b.item.id === item.id) return 1;
    return a.item.genre.localeCompare(b.item.genre);
  });
}

export function getRecommendedItems(item: VodItem, catalog: VodItem[], limit = 15): VodItem[] {
  const targetNorm = normalizeTitleForMatch(item.title);
  const targetTokens = new Set(
    String(item.genre || '')
      .toLowerCase()
      .split(/[,/|&-]+/)
      .map((t) => t.trim())
      .filter((t) => t.length > 2)
  );
  const seenNorms = new Set<string>([targetNorm]);
  const scored: Array<{ cand: VodItem; score: number }> = [];

  for (const cand of catalog) {
    if (cand.type !== item.type || cand.id === item.id) continue;
    const norm = normalizeTitleForMatch(cand.title);
    if (!norm || seenNorms.has(norm)) continue;
    seenNorms.add(norm);

    let score = 0;
    const candGenre = String(cand.genre || '').toLowerCase();
    if (candGenre === String(item.genre || '').toLowerCase()) score += 4;
    for (const tok of targetTokens) {
      if (candGenre.includes(tok)) score += 2;
    }
    const ratingNum = parseFloat(cand.rating);
    if (Number.isFinite(ratingNum)) score += ratingNum * 0.15;
    if (cand.posterUrl) score += 0.5;
    if (score > 0 || scored.length < limit) {
      scored.push({ cand, score });
    }
  }

  return scored
    .sort((a, b) => b.score - a.score)
    .slice(0, limit)
    .map((x) => x.cand);
}


