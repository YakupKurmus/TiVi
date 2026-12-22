import { loadLogoIndexCache, LogoIndexCache, saveLogoIndexCache } from './db';
import { Channel } from './types';

const IPTV_ORG_CHANNELS_URL = 'https://iptv-org.github.io/api/channels.json';
const IPTV_ORG_LOGOS_URL = 'https://iptv-org.github.io/api/logos.json';
const LOGO_CACHE_TTL_MS = 7 * 24 * 60 * 60 * 1000;

interface RawIptvOrgLogo {
  channel: string;
  feed?: string | null;
  in_use?: boolean;
  width?: number;
  height?: number;
  format?: string | null;
  url: string;
}

interface RawIptvOrgChannel {
  id: string;
  name: string;
  alt_names?: string[];
  closed?: string | null;
}

let memoryIndex: LogoIndexCache | null = null;
let inflightFetch: Promise<LogoIndexCache> | null = null;

export function normalizeChannelName(raw: string): string {
  if (!raw) return '';
  let s = raw.toLowerCase().trim();
  // Remove leading country/provider prefixes like "DE:", "DE |", "[DE]", "(TR)", "GER -"
  s = s.replace(/^(?:\[[a-z0-9._-]{1,8}\]|\([a-z0-9._-]{1,8}\)|[a-z]{2,4}\s*[:|\-/])\s*/i, '');
  // Remove common quality/codec/region tags
  s = s.replace(/\b(4k|uhd|fhd|hd|sd|hevc|h\.?265|h\.?264|raw|50fps|60fps|vip|hq|low|backup|bak|alt)\b/gi, ' ');
  // Remove parenthetical/bracketed suffixes like "(backup)" or "[HD]"
  s = s.replace(/\[[^\]]*\]|\([^)]*\)/g, ' ');
  // Collapse to alphanumeric Unicode characters for resilient matching
  return s.replace(/[^\p{L}\p{N}]+/gu, '');
}

function logoScore(item: RawIptvOrgLogo): number {
  const fmt = (item.format || '').toUpperCase();
  // Skip SVG because native Swift UIImage(data:) in GlassPlaylistOverlayView cannot decode SVG
  if (fmt === 'SVG' || /\.svg(?:$|\?)/i.test(item.url)) return -1;

  let score = 0;
  if (item.in_use !== false) score += 100;
  if (item.feed == null) score += 40;
  if (fmt === 'PNG') score += 30;
  else if (fmt === 'WEBP') score += 20;
  else if (fmt === 'JPEG' || fmt === 'JPG') score += 10;

  const w = item.width || 0;
  if (w >= 120 && w <= 1024) score += 15;
  else if (w > 0) score += 5;

  return score;
}

async function fetchAndBuildLogoIndex(): Promise<LogoIndexCache> {
  const [logosRes, channelsRes] = await Promise.all([
    fetch(IPTV_ORG_LOGOS_URL, { cache: 'no-cache' }),
    fetch(IPTV_ORG_CHANNELS_URL, { cache: 'no-cache' })
  ]);
  if (!logosRes.ok || !channelsRes.ok) {
    throw new Error(`Logo-Datenbank nicht erreichbar (${logosRes.status}/${channelsRes.status})`);
  }

  const [logos, channels] = (await Promise.all([
    logosRes.json(),
    channelsRes.json()
  ])) as [RawIptvOrgLogo[], RawIptvOrgChannel[]];

  const bestById = new Map<string, { url: string; score: number }>();
  for (const item of logos) {
    if (!item?.channel || !item?.url || !/^https?:\/\//i.test(item.url)) continue;
    const score = logoScore(item);
    if (score < 0) continue;
    const key = item.channel.toLowerCase();
    const prev = bestById.get(key);
    if (!prev || score > prev.score) {
      bestById.set(key, { url: item.url, score });
    }
  }

  const byId: Record<string, string> = Object.create(null);
  bestById.forEach((v, k) => {
    byId[k] = v.url;
  });

  const byName: Record<string, string> = Object.create(null);
  const nameScores = new Map<string, number>();

  for (const ch of channels) {
    if (!ch?.id) continue;
    const idKey = ch.id.toLowerCase();
    const logo = bestById.get(idKey);
    if (!logo) continue;

    const activeBonus = ch.closed ? 0 : 200;
    const candidates = [ch.name, ...(Array.isArray(ch.alt_names) ? ch.alt_names : [])];
    for (let i = 0; i < candidates.length; i++) {
      const norm = normalizeChannelName(candidates[i] || '');
      if (norm.length < 2) continue;
      // Prefer primary name over alt_names and active channels over closed ones
      const score = activeBonus + logo.score + (i === 0 ? 25 : 0);
      const prevScore = nameScores.get(norm) ?? -1;
      if (score > prevScore) {
        nameScores.set(norm, score);
        byName[norm] = logo.url;
      }
    }
  }

  const index: LogoIndexCache = {
    savedAt: Date.now(),
    byId,
    byName
  };
  memoryIndex = index;
  await saveLogoIndexCache(index);
  return index;
}

export async function getOriginalLogoIndex(forceRefresh = false): Promise<LogoIndexCache> {
  if (!forceRefresh && memoryIndex && Date.now() - memoryIndex.savedAt < LOGO_CACHE_TTL_MS) {
    return memoryIndex;
  }

  if (!forceRefresh) {
    const cached = await loadLogoIndexCache();
    if (cached && Date.now() - cached.savedAt < LOGO_CACHE_TTL_MS) {
      memoryIndex = cached;
      return cached;
    }
  }

  if (!inflightFetch) {
    inflightFetch = fetchAndBuildLogoIndex().finally(() => {
      inflightFetch = null;
    });
  }
  return inflightFetch;
}

export function resolveOriginalLogoUrl(channel: Channel, index: LogoIndexCache): string | null {
  const tvgKey = (channel.tvgId || '').trim().toLowerCase();
  if (tvgKey && index.byId[tvgKey]) {
    return index.byId[tvgKey];
  }
  const norm = normalizeChannelName(channel.name);
  if (norm && index.byName[norm]) {
    return index.byName[norm];
  }
  return null;
}

export function applyOriginalLogos(
  channels: Channel[],
  index: LogoIndexCache
): { channels: Channel[]; matchedCount: number; updatedCount: number } {
  let matchedCount = 0;
  let updatedCount = 0;
  const next = channels.map((ch) => {
    const providerLogoUrl = ch.providerLogoUrl ?? ch.logoUrl ?? '';
    const original = resolveOriginalLogoUrl(ch, index);
    if (original) {
      matchedCount++;
      if (original !== ch.logoUrl) updatedCount++;
      return { ...ch, providerLogoUrl, logoUrl: original };
    }
    return ch.providerLogoUrl === undefined ? { ...ch, providerLogoUrl } : ch;
  });
  return { channels: next, matchedCount, updatedCount };
}

export function restoreProviderLogos(channels: Channel[]): Channel[] {
  return channels.map((ch) => {
    if (ch.providerLogoUrl !== undefined) {
      return { ...ch, logoUrl: ch.providerLogoUrl };
    }
    return ch;
  });
}
