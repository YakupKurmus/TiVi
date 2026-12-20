import type { Channel, EpgProgram, PlaylistConfig } from './types';
import { filterChannels } from './tv-rules';

export interface CustomGroup { name: string; channelIds: string[] }
export interface HistoryEntry { channelId: string; channelName: string; title: string; startMs: number; endMs: number; watchedAt: number }
export interface Library {
  customGroups: CustomGroup[];
  hiddenGroups: string[];
  blockedGroups: string[];
  groupOrder: string[];
  channelOrder: Record<string, string[]>;
  recent: string[];
  history: HistoryEntry[];
  parental: boolean;
  pin: string;
  hideFavorites: boolean;
  hideAll: boolean;
  cleanNames: boolean;
  prefixes: string;
  suffixes: string;
  recentCount: number;
  historyMinSeconds: number;
  historyDays: number;
}
export const DEFAULT_LIBRARY: Library = {
  customGroups: [], hiddenGroups: [], blockedGroups: [], groupOrder: [], channelOrder: {}, recent: [], history: [],
  parental: false, pin: '0000', hideFavorites: false, hideAll: false, cleanNames: false, prefixes: '', suffixes: '',
  recentCount: 10, historyMinSeconds: 10, historyDays: 7,
};
export const FAVORITES = 'Favoriten';
export const ALL_CHANNELS = 'Alle Kanäle';

function ordered<T>(items: T[], order: string[], key: (item: T) => string): T[] {
  if (!order.length) return items;
  const rank = new Map(order.map((k, i) => [k, i]));
  return items.map((item, i) => ({ item, i })).sort((a, b) =>
    (rank.get(key(a.item)) ?? order.length + a.i) - (rank.get(key(b.item)) ?? order.length + b.i)).map(x => x.item);
}
/** Every group that exists, hidden ones included: defaults first, then own groups, then playlist groups. */
export function allGroupNames(channels: Channel[], lib: Library): string[] {
  const own = lib.customGroups.map(g => g.name);
  const playlist = Array.from(new Set(channels.map(c => c.group))).filter(g => !own.includes(g));
  return [FAVORITES, ALL_CHANNELS, ...ordered([...own, ...playlist], lib.groupOrder, g => g)];
}
export function visibleGroupNames(channels: Channel[], lib: Library): string[] {
  return allGroupNames(channels, lib).filter(g => !lib.hiddenGroups.includes(g)
    && !(g === FAVORITES && lib.hideFavorites) && !(g === ALL_CHANNELS && lib.hideAll));
}
export function groupChannels(channels: Channel[], group: string, favorites: Set<string>, lib: Library, query = ''): Channel[] {
  const own = lib.customGroups.find(g => g.name === group);
  const base = own
    ? filterChannels(channels.filter(c => own.channelIds.includes(c.id)), ALL_CHANNELS, favorites, query)
    : filterChannels(channels, group, favorites, query);
  return ordered(base, lib.channelOrder[group] ?? [], c => c.id);
}
export function cleanName(name: string, lib: Pick<Library, 'cleanNames' | 'prefixes' | 'suffixes'>): string {
  if (!lib.cleanNames) return name;
  let out = name;
  const parts = (text: string) => text.split(',').filter(p => p.trim());
  for (const p of parts(lib.prefixes)) {
    const cut = out.startsWith(p) ? p : out.startsWith(p.trim()) ? p.trim() : '';
    if (cut) out = out.slice(cut.length);
  }
  for (const s of parts(lib.suffixes)) {
    const cut = out.endsWith(s) ? s : out.endsWith(s.trim()) ? s.trim() : '';
    if (cut) out = out.slice(0, -cut.length);
  }
  return out.trim() || name;
}
export function pushRecent(recent: string[], id: string, max: number): string[] {
  return [id, ...recent.filter(x => x !== id)].slice(0, Math.max(1, max) + 1);
}
/** The channel watched right before the current one (quick switch). */
export const previousChannelId = (recent: string[], currentId: string | undefined) => recent.find(id => id !== currentId);
export function addHistory(history: HistoryEntry[], entry: HistoryEntry, days: number): HistoryEntry[] {
  const limit = entry.watchedAt - days * 86_400_000;
  return [entry, ...history.filter(h => !(h.channelId === entry.channelId && h.startMs === entry.startMs))]
    .filter(h => h.watchedAt >= limit).slice(0, 200);
}
export function moveItem<T>(list: T[], from: number, to: number): T[] {
  if (from === to || from < 0 || to < 0 || from >= list.length || to >= list.length) return list;
  const next = [...list];
  const [item] = next.splice(from, 1);
  next.splice(to, 0, item as T);
  return next;
}
export function createGroup(lib: Library, name: string, existing: string[]): Library | null {
  const clean = name.trim();
  if (!clean || existing.includes(clean)) return null;
  return { ...lib, customGroups: [...lib.customGroups, { name: clean, channelIds: [] }] };
}
/** Copy adds channels to an own group; move also takes them out of the own group they came from. */
export function copyChannels(lib: Library, ids: string[], target: string, source: string, move: boolean): Library {
  return { ...lib, customGroups: lib.customGroups.map(g => {
    if (g.name === target) return { ...g, channelIds: Array.from(new Set([...g.channelIds, ...ids])) };
    if (move && g.name === source) return { ...g, channelIds: g.channelIds.filter(id => !ids.includes(id)) };
    return g;
  }) };
}
export function deleteGroup(lib: Library, name: string): Library {
  const { [name]: _removed, ...channelOrder } = lib.channelOrder;
  return { ...lib, customGroups: lib.customGroups.filter(g => g.name !== name), channelOrder,
    blockedGroups: lib.blockedGroups.filter(g => g !== name), groupOrder: lib.groupOrder.filter(g => g !== name) };
}
export const toggle = (list: string[], item: string) => list.includes(item) ? list.filter(x => x !== item) : [...list, item];
export function isLocked(ch: Channel, currentGroup: string, lib: Library, unlocked: Set<string>): string | null {
  if (!lib.parental) return null;
  return [ch.group, currentGroup].find(g => lib.blockedGroups.includes(g) && !unlocked.has(g)) ?? null;
}
export function programsOf(ch: Channel | null | undefined, epg: Record<string, EpgProgram[]>): EpgProgram[] {
  if (!ch) return [];
  return (ch.tvgId && epg[ch.tvgId.toLowerCase()]) || epg[ch.name.toLowerCase()] || [];
}
export const hasCatchup = (ch: Channel | null | undefined) => (ch?.catchupDays ?? 0) > 0;
export function shouldRecordHistory(ch: Channel | null, watchedSeconds: number, minimumSeconds: number): boolean {
  return hasCatchup(ch) && watchedSeconds >= Math.max(1, minimumSeconds);
}
const pad = (n: number) => String(n).padStart(2, '0');
/** Archive address for a past programme: Xtream timeshift, an M3U catch-up template, or a start-time query. */
export function catchupUrl(ch: Channel, prog: Pick<EpgProgram, 'startMs' | 'endMs'>, cfg: PlaylistConfig, now = Date.now()): string {
  const start = Math.floor(prog.startMs / 1000), end = Math.floor(prog.endMs / 1000);
  const minutes = Math.max(1, Math.round((prog.endMs - prog.startMs) / 60_000));
  const xtream = /^xt_(\d+)_/.exec(ch.id);
  if (cfg.type === 'xtream' && xtream) {
    const d = new Date(prog.startMs);
    const stamp = `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}:${pad(d.getHours())}-${pad(d.getMinutes())}`;
    const host = cfg.xtreamHost.trim().replace(/\/+$/, '');
    return `${host}/timeshift/${cfg.xtreamUser}/${cfg.xtreamPass}/${minutes}/${stamp}/${xtream[1]}.${cfg.xtreamFormat ?? 'm3u8'}`;
  }
  if (ch.catchupSource) {
    const values: Record<string, number> = { utc: start, start, lutc: Math.floor(now / 1000), now: Math.floor(now / 1000),
      utcend: end, end, duration: end - start, offset: Math.floor(now / 1000) - start };
    return ch.catchupSource.replace(/\$?\{(\w+)\}/g, (all, name: string) => name in values ? String(values[name]) : all);
  }
  if (cfg.type === 'demo') return ch.streamUrl;
  return `${ch.streamUrl}${ch.streamUrl.includes('?') ? '&' : '?'}utc=${start}&lutc=${Math.floor(now / 1000)}`;
}
/** Past programmes of one day (0 = today) that are still inside the channel's archive. */
export function archivePrograms(programs: EpgProgram[], ch: Channel, dayOffset: number, now = Date.now()): EpgProgram[] {
  const day = new Date(now); day.setHours(0, 0, 0, 0);
  const from = day.getTime() - dayOffset * 86_400_000, to = from + 86_400_000;
  const oldest = now - (ch.catchupDays ?? 0) * 86_400_000;
  return programs.filter(p => p.startMs >= from && p.startMs < to && p.startMs <= now && p.startMs >= oldest);
}
export function dayLabel(offset: number, now = Date.now()): string {
  if (offset === 0) return 'Heute';
  if (offset === 1) return 'Gestern';
  return new Date(now - offset * 86_400_000).toLocaleDateString('de-DE', { weekday: 'long', day: 'numeric', month: 'short' });
}
