import { Channel, VodItem, WatchHistoryEntry } from './types';

const STORAGE_KEY = 'tivi_history_v1';

export interface WatchHistoryState {
  recent: WatchHistoryEntry[];
  playCounts: Record<string, number>;
  genreCounts: Record<string, number>;
  watchedEpisodes?: Record<string, boolean>;
  itemProgress?: Record<string, number>;
  episodeProgress?: Record<string, number>;
}

const EMPTY_HISTORY: WatchHistoryState = {
  recent: [],
  playCounts: {},
  genreCounts: {},
  watchedEpisodes: {},
  itemProgress: {},
  episodeProgress: {}
};

export function loadWatchHistory(): WatchHistoryState {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) return EMPTY_HISTORY;
    const parsed = JSON.parse(raw);
    if (!parsed || typeof parsed !== 'object') return EMPTY_HISTORY;
    return {
      recent: Array.isArray(parsed.recent) ? parsed.recent : [],
      playCounts: parsed.playCounts && typeof parsed.playCounts === 'object' ? parsed.playCounts : {},
      genreCounts: parsed.genreCounts && typeof parsed.genreCounts === 'object' ? parsed.genreCounts : {},
      watchedEpisodes: parsed.watchedEpisodes && typeof parsed.watchedEpisodes === 'object' ? parsed.watchedEpisodes : {},
      itemProgress: parsed.itemProgress && typeof parsed.itemProgress === 'object' ? parsed.itemProgress : {},
      episodeProgress: parsed.episodeProgress && typeof parsed.episodeProgress === 'object' ? parsed.episodeProgress : {}
    };
  } catch {
    return EMPTY_HISTORY;
  }
}

export function saveWatchHistory(state: WatchHistoryState): void {
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
  } catch {
    // Ignore storage quota errors
  }
}

export function toggleWatchedEpisode(
  prev: WatchHistoryState,
  episodeId: string
): WatchHistoryState {
  const watchedEpisodes = { ...(prev.watchedEpisodes || {}) };
  if (watchedEpisodes[episodeId]) {
    delete watchedEpisodes[episodeId];
  } else {
    watchedEpisodes[episodeId] = true;
  }
  const next: WatchHistoryState = { ...prev, watchedEpisodes };
  saveWatchHistory(next);
  return next;
}

export function clearWatchHistory(): WatchHistoryState {
  saveWatchHistory(EMPTY_HISTORY);
  return EMPTY_HISTORY;
}

const BACKUP_KEYS = [
  'tivi_playlist',
  'tivi_playlists_v1',
  'tivi_active_playlist_id',
  'tivi_ios_player',
  'tivi_pinned_groups_v1',
  'tivi_hidden_groups_v1',
  'tivi_favs',
  'tivi_watchlist',
  'tivi_design',
  'tivi_settings',
  'tivi_remote',
  'tivi_last_channel',
  'tivi_history_v1',
  'tivi_playlist_v1',
  'tivi_favorites_v1',
  'tivi_watchlist_v1',
  'tivi_design_v1',
  'tivi_settings_v1',
  'tivi_bindings_v1',
  'tivi_last_channel_v1'
];

export function buildBackupPayload(): string {
  const data: Record<string, string | null> = {};
  for (const key of BACKUP_KEYS) {
    try {
      const val = localStorage.getItem(key);
      if (val !== null) data[key] = val;
    } catch {
      // ignore
    }
  }
  return JSON.stringify(
    {
      app: 'TiVi',
      version: '1.9.0',
      exportedAt: new Date().toISOString(),
      data
    },
    null,
    2
  );
}

export function restoreBackupPayload(rawJson: string): { ok: boolean; count: number; error?: string } {
  try {
    const parsed = JSON.parse(rawJson);
    const data = parsed && typeof parsed === 'object' ? (parsed.data || parsed) : null;
    if (!data || typeof data !== 'object') {
      return { ok: false, count: 0, error: 'Ungültiges Backup-Format.' };
    }
    let count = 0;
    for (const key of BACKUP_KEYS) {
      if (typeof data[key] === 'string') {
        localStorage.setItem(key, data[key]);
        count += 1;
      }
    }
    return { ok: count > 0, count, error: count === 0 ? 'Keine TiVi-Einstellungen in der Datei gefunden.' : undefined };
  } catch {
    return { ok: false, count: 0, error: 'JSON-Datei konnte nicht gelesen werden.' };
  }
}

export function recordWatchEntry(
  prev: WatchHistoryState,
  entry: Omit<WatchHistoryEntry, 'watchedAt'>
): WatchHistoryState {
  const watchedAt = Date.now();
  const nextRecent = [
    { ...entry, watchedAt },
    ...prev.recent.filter((r) => !(r.id === entry.id && r.kind === entry.kind))
  ].slice(0, 40);

  const playCounts = {
    ...prev.playCounts,
    [entry.id]: (prev.playCounts[entry.id] || 0) + 1
  };

  const genreKey = (entry.genre || '').trim();
  const genreCounts = genreKey
    ? {
        ...prev.genreCounts,
        [genreKey]: (prev.genreCounts[genreKey] || 0) + 1
      }
    : prev.genreCounts;

  const itemProgress = { ...(prev.itemProgress || {}) };
  if (entry.progress > 0 && entry.progress <= 1) {
    itemProgress[entry.id] = entry.progress;
  }

  const next: WatchHistoryState = {
    ...prev,
    recent: nextRecent,
    playCounts,
    genreCounts,
    itemProgress
  };
  saveWatchHistory(next);
  return next;
}

export interface ContinueWatchingItem {
  item: VodItem;
  progress: number;
  episodeLabel?: string;
  episodeId?: string;
  watchedAt: number;
}

/** Items started but not finished (0 < progress < 0.95). Falls back to demo episode progress. */
export function buildContinueWatching(
  vodItems: VodItem[],
  history: WatchHistoryState
): ContinueWatchingItem[] {
  const byId = new Map(vodItems.map((v) => [v.id, v]));
  const result: ContinueWatchingItem[] = [];
  const seen = new Set<string>();

  for (const entry of history.recent) {
    if (entry.kind === 'channel') continue;
    if (entry.progress <= 0 || entry.progress >= 0.95) continue;
    const item = byId.get(entry.id);
    if (!item || seen.has(item.id)) continue;
    seen.add(item.id);
    result.push({
      item,
      progress: entry.progress,
      episodeLabel: entry.episodeLabel,
      episodeId: entry.episodeId,
      watchedAt: entry.watchedAt
    });
  }

  // Also include VOD items that already carry partial episode progress (e.g. Demo mode)
  for (const item of vodItems) {
    if (seen.has(item.id)) continue;
    const partialEp = item.episodes?.find((ep) => ep.progress > 0 && ep.progress < 0.95);
    if (partialEp) {
      seen.add(item.id);
      result.push({
        item,
        progress: partialEp.progress,
        episodeLabel: `S${partialEp.season} E${partialEp.number} · ${partialEp.title}`,
        episodeId: partialEp.id,
        watchedAt: 0
      });
    }
  }

  return result.slice(0, 14);
}

/** Returns top genres derived from viewing history + favorite channel groups. */
export function getTopGenres(history: WatchHistoryState, favoriteChannels: Channel[]): string[] {
  const scores: Record<string, number> = { ...history.genreCounts };
  for (const ch of favoriteChannels) {
    if (ch.group && ch.group !== 'Allgemein') {
      scores[ch.group] = (scores[ch.group] || 0) + 1;
    }
  }
  return Object.entries(scores)
    .sort((a, b) => b[1] - a[1])
    .map(([genre]) => genre)
    .slice(0, 3);
}

/** Personalized recommendations based on top genres & play history. */
export function buildRecommendations(
  vodItems: VodItem[],
  history: WatchHistoryState,
  favoriteChannels: Channel[]
): { items: VodItem[]; reason: string } {
  const topGenres = getTopGenres(history, favoriteChannels);
  const recentIds = new Set(history.recent.map((r) => r.id));

  if (topGenres.length > 0) {
    const matched = vodItems.filter((v) =>
      topGenres.some((g) => v.genre.toLowerCase().includes(g.toLowerCase()))
    );
    const unseenFirst = [
      ...matched.filter((v) => !recentIds.has(v.id)),
      ...matched.filter((v) => recentIds.has(v.id))
    ];
    if (unseenFirst.length > 0) {
      return {
        items: unseenFirst.slice(0, 16),
        reason: `Basierend auf ${topGenres.slice(0, 2).join(' & ')}`
      };
    }
  }

  // Fallback to highest-rated titles when user has no history yet
  const fallback = [...vodItems]
    .sort((a, b) => (parseFloat(b.rating) || 0) - (parseFloat(a.rating) || 0))
    .slice(0, 16);
  return {
    items: fallback,
    reason: 'Empfehlungen für dich'
  };
}

/** Popular items sorted by user play count first, then rating. */
export function buildPopularItems(vodItems: VodItem[], history: WatchHistoryState): VodItem[] {
  return [...vodItems]
    .sort((a, b) => {
      const ca = history.playCounts[a.id] || 0;
      const cb = history.playCounts[b.id] || 0;
      if (cb !== ca) return cb - ca;
      return (parseFloat(b.rating) || 0) - (parseFloat(a.rating) || 0);
    })
    .slice(0, 16);
}

export function buildNewestItems(vodItems: VodItem[]): VodItem[] {
  return [...vodItems]
    .sort((a, b) => (parseInt(b.year, 10) || 0) - (parseInt(a.year, 10) || 0))
    .slice(0, 16);
}

export function buildTop10Items(vodItems: VodItem[], history: WatchHistoryState): VodItem[] {
  return buildPopularItems(vodItems, history).slice(0, 10);
}
