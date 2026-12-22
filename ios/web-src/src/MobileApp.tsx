import React, { useEffect, useMemo, useRef, useState } from 'react';
import { Calendar, Check, CheckCircle2, ChevronDown, ChevronLeft, ChevronRight, Clapperboard, Clock, Download, Eye, EyeOff, Film, Heart, LayoutGrid, List, MoreHorizontal, Pencil, Pin, Play, Plus, Radio, RefreshCw, RotateCcw, Search, Settings, SkipForward, Star, Trash2, Tv, Upload, X } from 'lucide-react';
import { MobilePlayer } from './components/MobilePlayer';
import {
  attachEpgToChannels,
  buildXtreamCatchupUrl,
  fetchTextMaybeGzip,
  findSameMovieSources,
  getRecommendedItems,
  getTrailerThumbnail,
  loadXtream,
  loadXtreamSeriesDetails,
  loadXtreamVodInfo,
  parseCastList,
  parseM3uWithMeta,
  parseXmltv,
  xtreamXmltvUrl
} from './parsers';
import { DEMO_CHANNELS, DEMO_VOD } from './sampleData';
import { AppTab, Channel, ColorThemeId, EpgProgram, OfflineDownloadItem, PlaylistConfig, PlaylistType, VodItem } from './types';
import { useClock } from './hooks';
import {
  clearPlaylistCache,
  deletePlaylistCacheFor,
  loadPlaylistCache,
  loadPlaylistCacheFor,
  savePlaylistCache,
  savePlaylistCacheFor
} from './db';
import {
  ContinueWatchingItem,
  WatchHistoryState,
  buildBackupPayload,
  buildContinueWatching,
  clearWatchHistory,
  loadWatchHistory,
  recordWatchEntry,
  restoreBackupPayload,
  toggleWatchedEpisode
} from './history';
import {
  applyOriginalLogos,
  getOriginalLogoIndex,
  restoreProviderLogos
} from './logoResolver';

function cleanChannelTitle(raw: string): string {
  let s = raw.trim();
  if (s.startsWith('#')) {
    const idx = s.indexOf(' ');
    if (idx > 1 && /^\d+$/.test(s.slice(1, idx))) {
      s = s.slice(idx + 1).trim();
    }
  }
  for (const sep of ['|', ':']) {
    const pos = s.indexOf(sep);
    if (pos >= 0) {
      const after = s.slice(pos + 1).trim();
      if (after) s = after;
    }
  }
  return s || raw;
}

const CHANNEL_BATCH = 200;

const TABS: { id: AppTab; label: string; icon: React.ReactNode }[] = [
  { id: 'live', label: 'Live TV', icon: <Radio size={22} /> },
  { id: 'movies', label: 'Filme', icon: <Film size={22} /> },
  { id: 'series', label: 'Serien', icon: <Clapperboard size={22} /> },
  { id: 'settings', label: 'Mehr', icon: <Settings size={22} /> },
];

const MOBILE_THEMES: { id: ColorThemeId; label: string }[] = [
  { id: 'tivimate_midnight', label: 'TiviMate Blue' },
  { id: 'apple_obsidian', label: 'Apple Glass' },
  { id: 'oled_pure', label: 'OLED Schwarz' },
  { id: 'nordic_slate', label: 'Nordic Slate' },
  { id: 'cinema_gold', label: 'Cinema Gold' },
];

interface PlayState {
  url: string;
  title: string;
  subtitle: string;
  live: boolean;
  itemId?: string;
  episodeId?: string;
  startPosition?: number;
}

const MobilePoster: React.FC<{
  v: VodItem;
  rank?: number;
  progress?: number;
  onOpen: (item: VodItem) => void;
}> = ({ v, rank, progress = 0, onOpen }) => (
  <button
    onClick={() => onOpen(v)}
    className={`poster-card text-left active:scale-95 transition-transform ${rank != null ? 'w-[126px] shrink-0' : 'w-full'}`}
  >
    <div
      className={`aspect-[2/3] rounded-2xl overflow-hidden relative flex flex-col justify-end p-2.5 border border-white/10 bg-gradient-to-b ${
        v.gradient || 'from-slate-700/60 to-zinc-950'
      }`}
    >
      {v.posterUrl && (
        <img src={v.posterUrl} alt="" className="absolute inset-0 w-full h-full object-cover" loading="lazy" />
      )}
      <div
        className="absolute inset-0"
        style={{
          background:
            rank != null
              ? 'linear-gradient(180deg, rgba(0,0,0,0.65) 0%, transparent 40%, rgba(0,0,0,0.88) 100%)'
              : 'linear-gradient(180deg, transparent 40%, rgba(0,0,0,0.8) 100%)'
        }}
      />
      {rank != null && (
        <span className="absolute top-1.5 left-2.5 text-2xl font-black text-white drop-shadow leading-none">{rank}</span>
      )}
      <div className="relative text-center">
        {!v.posterUrl && <div className="font-bold leading-tight text-sm drop-shadow uppercase">{v.title}</div>}
        {rank != null && <div className="text-[11px] text-white/80 truncate">{v.genre}</div>}
      </div>
      {progress > 0 && (
        <div className="absolute bottom-0 inset-x-0 h-1 bg-black/50">
          <div className="h-full bg-white" style={{ width: `${Math.min(100, Math.round(progress * 100))}%` }} />
        </div>
      )}
    </div>
    {rank == null && (
      <>
        <div className="mt-1.5 text-xs text-white/85 truncate px-0.5 font-medium">{v.title}</div>
        <div className="text-[11px] text-white/50 truncate px-0.5">★ {v.rating} · {v.year}</div>
      </>
    )}
  </button>
);

const MobileVodTab: React.FC<{
  t: 'movie' | 'series';
  vod: VodItem[];
  genre: string;
  watchlist: Set<string>;
  progressMap?: Record<string, number>;
  continueItems?: ContinueWatchingItem[];
  onGenre: (g: string) => void;
  onOpen: (v: VodItem) => void;
  onToggleWatchlist: (id: string) => void;
}> = ({ t, vod, genre, watchlist, progressMap = {}, continueItems = [], onGenre, onOpen, onToggleWatchlist }) => {
  const [heroIdx, setHeroIdx] = useState(0);
  const heroTouchX = useRef<number | null>(null);
  const [sortBy, setSortBy] = useState<'default' | 'title' | 'year' | 'recent' | 'rating'>('default');
  const [groupMenuOpen, setGroupMenuOpen] = useState(false);
  const [vodQuery, setVodQuery] = useState('');
  const [vodVisibleCount, setVodVisibleCount] = useState(120);
  const items = useMemo(() => vod.filter((v) => v.type === t), [vod, t]);
  const genreOptions = useMemo(() => {
    const counts = new Map<string, number>();
    let wlCount = 0;
    for (const v of items) {
      if (watchlist.has(v.id)) wlCount++;
      const g = (v.genre || '').trim();
      if (g) counts.set(g, (counts.get(g) || 0) + 1);
    }
    return [
      { name: 'Alle', count: items.length },
      { name: 'Merkliste', count: wlCount },
      ...Array.from(counts.entries()).map(([name, count]) => ({ name, count }))
    ];
  }, [items, watchlist]);
  const heroList = useMemo(() => items.slice(0, 6), [items]);
  const top10 = useMemo(
    () => [...items].sort((a, b) => (parseFloat(b.rating) || 0) - (parseFloat(a.rating) || 0)).slice(0, 10),
    [items]
  );
  const newest = useMemo(
    () => [...items].sort((a, b) => (parseInt(b.year, 10) || 0) - (parseInt(a.year, 10) || 0)).slice(0, 15),
    [items]
  );
  const filtered = useMemo(() => {
    const qLower = vodQuery.trim().toLowerCase();
    const base =
      genre === 'Alle'
        ? items
        : genre === 'Merkliste'
        ? items.filter((v) => watchlist.has(v.id))
        : items.filter((v) => (v.genre || '').trim() === genre);
    const searched = qLower
      ? base.filter((v) => v.title.toLowerCase().includes(qLower) || v.genre.toLowerCase().includes(qLower))
      : base;
    const copy = [...searched];
    switch (sortBy) {
      case 'title':
        return copy.sort((a, b) => a.title.localeCompare(b.title, 'de'));
      case 'year':
      case 'recent':
        return copy.sort((a, b) => (parseInt(b.year, 10) || 0) - (parseInt(a.year, 10) || 0));
      case 'rating':
        return copy.sort((a, b) => (parseFloat(b.rating) || 0) - (parseFloat(a.rating) || 0));
      default:
        return copy;
    }
  }, [items, genre, watchlist, sortBy, vodQuery]);

  useEffect(() => {
    setHeroIdx(0);
    setVodQuery('');
    setVodVisibleCount(120);
  }, [t]);

  useEffect(() => {
    setVodVisibleCount(120);
  }, [genre, sortBy, vodQuery]);

  const heroItem = heroList[heroIdx % Math.max(1, heroList.length)];
  const plural = t === 'series' ? 'Serien' : 'Filme';
  const singular = t === 'series' ? 'Serie' : 'Film';

  return (
    <div className="space-y-5 pb-4">
      {/* Full-bleed Apple TV Hero Banner (IMG_5154) */}
      {genre === 'Alle' && heroItem && (
        <div
          onTouchStart={(e) => {
            heroTouchX.current = e.touches[0]?.clientX ?? null;
          }}
          onTouchEnd={(e) => {
            if (heroTouchX.current == null || heroList.length <= 1) return;
            const dx = (e.changedTouches[0]?.clientX ?? heroTouchX.current) - heroTouchX.current;
            heroTouchX.current = null;
            if (Math.abs(dx) < 35) return;
            setHeroIdx((i) => (dx < 0 ? (i + 1) % heroList.length : (i - 1 + heroList.length) % heroList.length));
          }}
          className={`relative min-h-[62dvh] flex flex-col justify-end items-center text-center px-5 pb-6 overflow-hidden touch-pan-y bg-gradient-to-br ${
            heroItem.gradient || 'from-slate-700/60 to-zinc-950'
          }`}
          style={{ paddingTop: 'max(72px, calc(env(safe-area-inset-top) + 56px))' }}
        >
          {heroItem.posterUrl && (
            <img src={heroItem.posterUrl} alt="" className="absolute inset-0 w-full h-full object-cover" />
          )}
          <div
            className="absolute inset-0"
            style={{
              background:
                'linear-gradient(180deg, rgba(0,0,0,0.45) 0%, rgba(0,0,0,0.10) 35%, rgba(0,0,0,0.72) 76%, var(--tivi-bg) 100%)'
            }}
          />
          <div className="relative z-10 flex flex-col items-center gap-2.5 w-full max-w-sm">
            <h2 className="text-4xl font-black uppercase tracking-wide leading-none drop-shadow-lg line-clamp-2">
              {heroItem.title}
            </h2>
            <p className="text-xs text-white/85 font-medium">
              {singular} · {heroItem.genre}{heroItem.year !== '—' ? ` · ${heroItem.year}` : ''} · {heroItem.quality}
            </p>
            <div className="flex items-center justify-center gap-3 mt-1">
              <button
                onClick={() => onOpen(heroItem)}
                className="px-7 py-3 rounded-full bg-white text-black text-sm font-semibold flex items-center gap-2 shadow-xl active:scale-95 transition-transform"
              >
                <Play size={16} fill="currentColor" /> Wiedergeben
              </button>
              <button
                onClick={() => onToggleWatchlist(heroItem.id)}
                aria-label="Merkliste"
                className={`w-11 h-11 rounded-full border backdrop-blur-md flex items-center justify-center active:scale-95 transition-transform ${
                  watchlist.has(heroItem.id)
                    ? 'bg-white text-black border-white'
                    : 'bg-white/20 border-white/25 text-white'
                }`}
              >
                {watchlist.has(heroItem.id) ? <Check size={19} /> : <Plus size={20} />}
              </button>
            </div>
            {heroList.length > 1 && (
              <div className="flex items-center gap-1.5 mt-2">
                {heroList.map((_, i) => (
                  <button
                    key={i}
                    onClick={() => setHeroIdx(i)}
                    aria-label={`Banner ${i + 1}`}
                    className={`h-1.5 rounded-full transition-all ${i === heroIdx % heroList.length ? 'w-5 bg-white' : 'w-1.5 bg-white/40'}`}
                  />
                ))}
              </div>
            )}
          </div>
        </div>
      )}

      {/* In-Tab-Suche + Gruppen-Dropdown in Glas-Optik + Sortierung */}
      <div className={`px-4 space-y-2.5 relative ${genre !== 'Alle' ? 'pt-1' : ''}`}>
        <div className="relative">
          <Search size={15} className="absolute left-3.5 top-1/2 -translate-y-1/2 text-white/45 pointer-events-none" />
          <input
            value={vodQuery}
            onChange={(e) => setVodQuery(e.target.value)}
            placeholder={`${plural} durchsuchen…`}
            type="search"
            className="glass w-full rounded-2xl pl-9 pr-9 py-2.5 text-sm text-white placeholder:text-white/45 outline-none"
          />
          {vodQuery && (
            <button
              onClick={() => setVodQuery('')}
              aria-label="Suche leeren"
              className="absolute right-3 top-1/2 -translate-y-1/2 text-white/55"
            >
              <X size={15} />
            </button>
          )}
        </div>

        <div className="relative">
          <button
            onClick={() => setGroupMenuOpen((v) => !v)}
            className="glass rounded-2xl w-full px-4 py-3 flex items-center justify-between gap-3 text-left active:scale-[0.99] transition-transform"
          >
            <span className="min-w-0 flex items-center gap-2">
              <span className="text-xs uppercase tracking-wider text-white/50 shrink-0">Gruppe</span>
              <span className="text-sm font-semibold text-white truncate">{genre}</span>
            </span>
            <span className="flex items-center gap-2 shrink-0 text-white/70">
              <span className="text-xs tabular-nums">{filtered.length}</span>
              <ChevronDown size={16} className={`transition-transform ${groupMenuOpen ? 'rotate-180' : ''}`} />
            </span>
          </button>

          {groupMenuOpen && (
            <>
              <div className="fixed inset-0 z-20" onClick={() => setGroupMenuOpen(false)} />
              <div className="glass-strong absolute left-0 right-0 top-[calc(100%+6px)] z-30 rounded-2xl max-h-72 overflow-y-auto overscroll-contain divide-y divide-white/10 shadow-2xl">
                {genreOptions.map((opt) => {
                  const selected = opt.name === genre;
                  return (
                    <button
                      key={opt.name}
                      onClick={() => {
                        onGenre(opt.name);
                        setGroupMenuOpen(false);
                      }}
                      className={`w-full px-4 py-3 flex items-center justify-between gap-3 text-left text-sm active:bg-white/15 ${
                        selected ? 'bg-white/12 text-amber-400 font-semibold' : 'text-white/90'
                      }`}
                    >
                      <span className="truncate">{opt.name}</span>
                      <span className="flex items-center gap-2 shrink-0 text-xs text-white/55">
                        <span className="tabular-nums">{opt.count}</span>
                        {selected && <Check size={14} className="text-amber-400" />}
                      </span>
                    </button>
                  );
                })}
              </div>
            </>
          )}
        </div>

        <div className="flex items-center justify-between gap-2">
          <span className="text-xs text-white/55">{filtered.length} {plural}</span>
          <select
            value={sortBy}
            onChange={(e) => setSortBy(e.target.value as 'default' | 'title' | 'year' | 'recent' | 'rating')}
            aria-label="Sortierung"
            className="glass rounded-full px-3.5 py-1.5 text-xs font-medium outline-none"
          >
            <option value="default" className="text-black">Sortierung: Standard</option>
            <option value="title" className="text-black">Titel (A–Z)</option>
            <option value="year" className="text-black">Erscheinungsjahr</option>
            <option value="recent" className="text-black">Zuletzt hinzugefügt</option>
            <option value="rating" className="text-black">Bewertung</option>
          </select>
        </div>
      </div>

      {genre === 'Alle' && sortBy === 'default' && !vodQuery.trim() ? (
        <>
          {continueItems.length > 0 && (
            <section className="space-y-2.5">
              <div className="px-4">
                <h3 className="text-lg font-bold">Weiterschauen ›</h3>
              </div>
              <div className="flex gap-3 overflow-x-auto no-scrollbar px-4 pb-1">
                {continueItems.map(({ item, progress, episodeLabel }) => (
                  <button
                    key={`vcw_${item.id}`}
                    onClick={() => onOpen(item)}
                    className={`shrink-0 w-[210px] aspect-video rounded-2xl border border-white/15 bg-gradient-to-br ${
                      item.gradient || 'from-slate-700/70 to-zinc-950'
                    } overflow-hidden relative text-left p-3 flex flex-col justify-between active:scale-95 transition`}
                  >
                    {item.posterUrl && (
                      <img src={item.posterUrl} alt="" className="absolute inset-0 w-full h-full object-cover opacity-70" loading="lazy" />
                    )}
                    <div className="absolute inset-0 bg-gradient-to-t from-black/90 via-black/30 to-black/15" />
                    <span className="relative self-end text-[10px] px-1.5 py-0.5 rounded bg-black/55 tabular-nums font-medium">
                      {Math.round(progress * 100)} %
                    </span>
                    <div className="relative space-y-1">
                      <div className="text-xs font-bold truncate">{item.title}</div>
                      <div className="text-[10px] text-white/75 truncate">{episodeLabel || item.genre}</div>
                      <div className="w-full h-1 rounded-full bg-white/25 overflow-hidden">
                        <div className="h-full bg-white" style={{ width: `${Math.max(4, Math.round(progress * 100))}%` }} />
                      </div>
                    </div>
                  </button>
                ))}
              </div>
            </section>
          )}

          <section className="space-y-2.5">
            <div className="px-4">
              <h3 className="text-lg font-bold">{t === 'series' ? 'Must-See Serien ›' : 'Highlights ›'}</h3>
            </div>
            <div className="flex gap-3 overflow-x-auto no-scrollbar px-4 pb-1">
              {items.slice(0, 15).map((v) => (
                <div key={`mhl_${v.id}`} className="w-[122px] shrink-0">
                  <MobilePoster v={v} progress={progressMap[v.id] ?? 0} onOpen={onOpen} />
                </div>
              ))}
            </div>
          </section>

          <section className="space-y-2.5">
            <div className="px-4">
              <h3 className="text-lg font-bold">Top 10 {plural} ›</h3>
            </div>
            <div className="flex gap-3 overflow-x-auto no-scrollbar px-4 pb-1">
              {top10.map((v, i) => (
                <MobilePoster key={`mtop_${v.id}`} v={v} rank={i + 1} progress={progressMap[v.id] ?? 0} onOpen={onOpen} />
              ))}
            </div>
          </section>

          <section className="space-y-2.5">
            <div className="px-4">
              <h3 className="text-lg font-bold">Neue {plural} ›</h3>
            </div>
            <div className="flex gap-3 overflow-x-auto no-scrollbar px-4 pb-1">
              {newest.map((v) => (
                <div key={`mnew_${v.id}`} className="w-[122px] shrink-0">
                  <MobilePoster v={v} progress={progressMap[v.id] ?? 0} onOpen={onOpen} />
                </div>
              ))}
            </div>
          </section>
        </>
      ) : filtered.length === 0 ? (
        <p className="text-center text-white/50 py-10 text-sm">
          {genre === 'Merkliste' ? 'Noch nichts auf der Merkliste.' : `Keine ${plural} gefunden.`}
        </p>
      ) : (
        <>
          <div className="grid grid-cols-2 gap-x-3 gap-y-4 px-4">
            {filtered.slice(0, vodVisibleCount).map((v) => (
              <MobilePoster key={v.id} v={v} progress={progressMap[v.id] ?? 0} onOpen={onOpen} />
            ))}
          </div>
          {vodVisibleCount < filtered.length && (
            <div className="px-4 pt-2">
              <button
                onClick={() => setVodVisibleCount((c) => Math.min(filtered.length, c + 120))}
                className="glass rounded-2xl w-full py-3.5 text-sm font-semibold text-white/85 active:bg-white/10"
              >
                Weitere {plural} laden ({Math.min(vodVisibleCount, filtered.length)} / {filtered.length})
              </button>
            </div>
          )}
        </>
      )}
    </div>
  );
};

export default function MobileApp() {
  const clock = useClock();
  const [tab, setTab] = useState<AppTab>('live');
  const [channels, setChannels] = useState<Channel[]>(DEMO_CHANNELS);
  const [vod, setVod] = useState<VodItem[]>(DEMO_VOD);
  const [watchHistory, setWatchHistory] = useState<WatchHistoryState>(() => loadWatchHistory());
  const epgMapRef = useRef<Record<string, EpgProgram[]>>({});
  const [catchupChannel, setCatchupChannel] = useState<Channel | null>(null);
  const continueItemsAll = useMemo(() => buildContinueWatching(vod, watchHistory), [vod, watchHistory]);
  const continueMovies = useMemo(() => continueItemsAll.filter((c) => c.item.type === 'movie'), [continueItemsAll]);
  const continueSeries = useMemo(() => continueItemsAll.filter((c) => c.item.type === 'series'), [continueItemsAll]);
  const [group, setGroup] = useState('Alle');
  const [liveSelectedGroup, setLiveSelectedGroup] = useState<string | null>(null);
  const [liveViewMode, setLiveViewMode] = useState<'grid' | 'list' | 'guide'>('list');
  const [liveSort, setLiveSort] = useState<'default' | 'recent' | 'asc' | 'desc'>('default');
  const [liveMenuOpen, setLiveMenuOpen] = useState(false);
  const [liveOverviewQuery, setLiveOverviewQuery] = useState('');
  const [livePrefixFilter, setLivePrefixFilter] = useState('Alle');
  const [liveEditGroups, setLiveEditGroups] = useState(false);
  const [liveChannelQuery, setLiveChannelQuery] = useState('');
  const [liveChannelSearchOpen, setLiveChannelSearchOpen] = useState(false);
  const [liveGroupDropdownOpen, setLiveGroupDropdownOpen] = useState(false);
  const [pinnedGroups, setPinnedGroups] = useState<Set<string>>(() => {
    try {
      const parsed = JSON.parse(localStorage.getItem('tivi_pinned_groups_v1') || '[]');
      return new Set(Array.isArray(parsed) ? parsed : []);
    } catch {
      return new Set();
    }
  });
  const [hiddenGroups, setHiddenGroups] = useState<Set<string>>(() => {
    try {
      const parsed = JSON.parse(localStorage.getItem('tivi_hidden_groups_v1') || '[]');
      return new Set(Array.isArray(parsed) ? parsed : []);
    } catch {
      return new Set();
    }
  });
  const [genre, setGenre] = useState('Alle');
  const [query, setQuery] = useState('');
  const [visibleCount, setVisibleCount] = useState(CHANNEL_BATCH);
  const [theme, setTheme] = useState<ColorThemeId>(() => {
    try {
      return JSON.parse(localStorage.getItem('tivi_design') || '{}').colorTheme || 'tivimate_midnight';
    } catch {
      return 'tivimate_midnight';
    }
  });
  const [favs, setFavs] = useState<Set<string>>(() => {
    try {
      const parsed = JSON.parse(localStorage.getItem('tivi_favs') || '[]');
      return new Set(Array.isArray(parsed) ? parsed : []);
    } catch {
      return new Set();
    }
  });
  const [watchlist, setWatchlist] = useState<Set<string>>(() => {
    try {
      const parsed = JSON.parse(localStorage.getItem('tivi_watchlist') || '[]');
      return new Set(Array.isArray(parsed) ? parsed : []);
    } catch {
      return new Set();
    }
  });
  const [play, setPlay] = useState<PlayState | null>(null);
  const [activeCh, setActiveCh] = useState<Channel | null>(null);
  const [detail, setDetail] = useState<VodItem | null>(null);
  const [detailSeason, setDetailSeason] = useState<number>(1);
  const [loadingEps, setLoadingEps] = useState(false);
  const [sourcesOpen, setSourcesOpen] = useState(false);
  const [detailScrolled, setDetailScrolled] = useState(false);
  const [downloads, setDownloads] = useState<Record<string, OfflineDownloadItem>>({});

  useEffect(() => {
    const w = window as any;
    w.__tiviOnDownloadsUpdate = (list: OfflineDownloadItem[]) => {
      if (!Array.isArray(list)) return;
      const map: Record<string, OfflineDownloadItem> = {};
      for (const item of list) {
        if (item?.id) map[item.id] = item;
      }
      setDownloads(map);
    };
    const nativeDownload = w.webkit?.messageHandlers?.nativeDownload;
    if (nativeDownload) {
      nativeDownload.postMessage({ action: 'list' });
    }
    return () => {
      delete w.__tiviOnDownloadsUpdate;
    };
  }, []);
  const defaultPlaylist = (id = 'pl_default'): PlaylistConfig => ({
    id,
    type: 'demo',
    name: 'TiVi Demo',
    m3uUrl: '',
    epgUrl: '',
    xtreamHost: '',
    xtreamUser: '',
    xtreamPass: '',
    xtreamFormat: 'm3u8',
    autoSyncOnStart: true,
    loadEpg: true
  });
  const [playlists, setPlaylists] = useState<PlaylistConfig[]>(() => {
    try {
      const savedList = JSON.parse(localStorage.getItem('tivi_playlists_v1') || 'null');
      if (Array.isArray(savedList) && savedList.length > 0) {
        return savedList.map((p: any, idx: number) => ({
          ...defaultPlaylist(p.id || `pl_${idx}`),
          ...p
        }));
      }
      const legacy = JSON.parse(localStorage.getItem('tivi_playlist') || 'null');
      if (legacy && typeof legacy === 'object') {
        return [{ ...defaultPlaylist('pl_default'), ...legacy, id: legacy.id || 'pl_default' }];
      }
    } catch {}
    return [defaultPlaylist('pl_default')];
  });
  const [activePlaylistId, setActivePlaylistId] = useState<string>(() => {
    try {
      const savedId = localStorage.getItem('tivi_active_playlist_id');
      if (savedId) return savedId;
    } catch {}
    return playlists[0]?.id || 'pl_default';
  });
  const activePlaylist = useMemo(
    () => playlists.find((p) => p.id === activePlaylistId) || playlists[0],
    [playlists, activePlaylistId]
  );
  const [cfg, setCfg] = useState<PlaylistConfig>(() => activePlaylist || defaultPlaylist('pl_default'));
  const [status, setStatus] = useState('');
  const [backupStatus, setBackupStatus] = useState('');
  const backupInputRef = useRef<HTMLInputElement>(null);
  const [loading, setLoading] = useState(false);
  const [autoStart, setAutoStart] = useState<boolean>(() => {
    try {
      return !!JSON.parse(localStorage.getItem('tivi_settings') || '{}').autoStartLastChannel;
    } catch {
      return false;
    }
  });
  const [autoNext, setAutoNext] = useState<boolean>(() => {
    try {
      const parsed = JSON.parse(localStorage.getItem('tivi_settings') || '{}');
      return parsed.autoPlayNextEpisode !== false;
    } catch {
      return true;
    }
  });
  const [useOriginalLogos, setUseOriginalLogos] = useState<boolean>(() => {
    try {
      const parsed = JSON.parse(localStorage.getItem('tivi_settings') || '{}');
      return parsed.useOriginalLogos !== false;
    } catch {
      return true;
    }
  });
  const [logoUpdating, setLogoUpdating] = useState(false);
  const [logoStatus, setLogoStatus] = useState('');
  const [defaultPlayer, setDefaultPlayer] = useState<'ksplayer' | 'apple'>(() => {
    try {
      return localStorage.getItem('tivi_ios_player') === 'apple' ? 'apple' : 'ksplayer';
    } catch {
      return 'ksplayer';
    }
  });
  useEffect(() => {
    try {
      localStorage.setItem('tivi_ios_player', defaultPlayer);
    } catch {}
  }, [defaultPlayer]);

  useEffect(() => {
    document.documentElement.dataset.theme = theme;
    try {
      const prev = JSON.parse(localStorage.getItem('tivi_design') || '{}');
      localStorage.setItem('tivi_design', JSON.stringify({ ...(prev && typeof prev === 'object' ? prev : {}), colorTheme: theme }));
    } catch {}
  }, [theme]);

  useEffect(() => {
    try {
      localStorage.setItem('tivi_playlists_v1', JSON.stringify(playlists));
      localStorage.setItem('tivi_active_playlist_id', activePlaylistId);
      if (activePlaylist) {
        localStorage.setItem('tivi_playlist', JSON.stringify(activePlaylist));
      }
    } catch {}
  }, [playlists, activePlaylistId, activePlaylist]);

  useEffect(() => {
    try {
      const prev = JSON.parse(localStorage.getItem('tivi_settings') || '{}');
      localStorage.setItem(
        'tivi_settings',
        JSON.stringify({
          ...(prev && typeof prev === 'object' ? prev : {}),
          autoStartLastChannel: autoStart,
          autoPlayNextEpisode: autoNext,
          useOriginalLogos
        })
      );
    } catch {}
  }, [autoStart, autoNext, useOriginalLogos]);

  const maybeApplyOriginalLogos = async (list: Channel[], enabled = useOriginalLogos): Promise<Channel[]> => {
    if (!enabled || !list.length) return list;
    try {
      const index = await getOriginalLogoIndex(false);
      return applyOriginalLogos(list, index).channels;
    } catch {
      return list;
    }
  };

  useEffect(() => {
    let cancelled = false;
    (async () => {
      const targetPl = activePlaylist || cfg;
      const plId = targetPl.id || 'pl_default';
      const cached = (await loadPlaylistCacheFor(plId)) || (await loadPlaylistCache());
      let initial = DEMO_CHANNELS;
      if (!cancelled && cached && cached.channels.length > 0 && targetPl.type !== 'demo') {
        epgMapRef.current = cached.epgByChannel || {};
        const refreshed = Object.keys(epgMapRef.current).length > 0
          ? attachEpgToChannels(cached.channels, epgMapRef.current)
          : cached.channels;
        setChannels(refreshed);
        if (cached.vod.length) setVod(cached.vod);
        initial = refreshed;
        setStatus(`Aus IndexedDB geladen: ${cached.meta.channelCount} Sender`);
        if (useOriginalLogos) {
          maybeApplyOriginalLogos(refreshed, true).then((withLogos) => {
            if (!cancelled) setChannels(withLogos);
          });
        }
      }
      if (!cancelled && autoStart) {
        const lastId = localStorage.getItem('tivi_last_channel');
        const target = (lastId && initial.find((c) => c.id === lastId)) || initial[0];
        if (target) {
          playChannel(target, initial);
        }
      }
      if (!cancelled && targetPl.type !== 'demo' && targetPl.autoSyncOnStart !== false) {
        loadPlaylist(targetPl);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, []);

  useEffect(() => {
    const id = window.setInterval(() => {
      if (Object.keys(epgMapRef.current).length > 0) {
        setChannels((prev) => attachEpgToChannels(prev, epgMapRef.current));
      }
    }, 60_000);
    return () => window.clearInterval(id);
  }, []);

  const togglePinGroup = (name: string) => {
    setPinnedGroups((prev) => {
      const next = new Set(prev);
      next.has(name) ? next.delete(name) : next.add(name);
      try {
        localStorage.setItem('tivi_pinned_groups_v1', JSON.stringify([...next]));
      } catch {}
      return next;
    });
  };

  const toggleHideGroup = (name: string) => {
    setHiddenGroups((prev) => {
      const next = new Set(prev);
      next.has(name) ? next.delete(name) : next.add(name);
      try {
        localStorage.setItem('tivi_hidden_groups_v1', JSON.stringify([...next]));
      } catch {}
      return next;
    });
  };

  const extractGroupPrefix = (name: string): string | null => {
    const m = name.trim().match(/^([A-Za-zÀ-ÿ0-9]{2,6})\s*[|:\-–•]\s*.+/);
    return m ? m[1].toUpperCase() : null;
  };

  const groups = useMemo(() => ['Alle', 'Favoriten', ...Array.from(new Set(channels.map((c) => c.group)))], [channels]);
  const groupCounts = useMemo(() => {
    const counts = new Map<string, number>();
    const favCounts = new Map<string, number>();
    for (const ch of channels) {
      const g = ch.group || 'Allgemein';
      counts.set(g, (counts.get(g) || 0) + 1);
      if (favs.has(ch.id)) favCounts.set(g, (favCounts.get(g) || 0) + 1);
    }
    return {
      categories: Array.from(counts.entries()).map(([name, count]) => ({ name, count })),
      favCategories: Array.from(favCounts.entries()).map(([name, count]) => ({ name, count }))
    };
  }, [channels, favs]);

  const livePrefixOptions = useMemo(() => {
    const prefixCounts = new Map<string, number>();
    for (const cat of groupCounts.categories) {
      if (hiddenGroups.has(cat.name)) continue;
      const pfx = extractGroupPrefix(cat.name);
      if (pfx) prefixCounts.set(pfx, (prefixCounts.get(pfx) || 0) + 1);
    }
    const detected = Array.from(prefixCounts.entries())
      .filter(([, count]) => count >= 2)
      .sort((a, b) => b[1] - a[1])
      .slice(0, 12)
      .map(([pfx]) => pfx);
    const chips: string[] = ['Alle'];
    if (pinnedGroups.size > 0) chips.push('Angepinnt');
    return [...chips, ...detected];
  }, [groupCounts.categories, hiddenGroups, pinnedGroups.size]);

  const recentLiveChannels = useMemo(() => {
    const chMap = new Map(channels.map((c) => [c.id, c]));
    const out: Channel[] = [];
    const seen = new Set<string>();
    for (const entry of watchHistory.recent) {
      if (entry.kind !== 'channel') continue;
      const ch = chMap.get(entry.id);
      if (ch && !seen.has(ch.id)) {
        seen.add(ch.id);
        out.push(ch);
        if (out.length >= 6) break;
      }
    }
    return out;
  }, [channels, watchHistory.recent]);

  const filteredOverviewCategories = useMemo(() => {
    const qLower = liveOverviewQuery.trim().toLowerCase();
    return groupCounts.categories.filter((cat) => {
      if (!liveEditGroups && hiddenGroups.has(cat.name)) return false;
      if (livePrefixFilter === 'Angepinnt' && !pinnedGroups.has(cat.name)) return false;
      if (livePrefixFilter !== 'Alle' && livePrefixFilter !== 'Angepinnt') {
        if (extractGroupPrefix(cat.name) !== livePrefixFilter) return false;
      }
      if (qLower && !cat.name.toLowerCase().includes(qLower)) return false;
      return true;
    });
  }, [groupCounts.categories, liveOverviewQuery, livePrefixFilter, liveEditGroups, hiddenGroups, pinnedGroups]);

  const pinnedOverviewCategories = useMemo(
    () => filteredOverviewCategories.filter((cat) => pinnedGroups.has(cat.name) && !hiddenGroups.has(cat.name)),
    [filteredOverviewCategories, pinnedGroups, hiddenGroups]
  );

  const overviewMatchingChannels = useMemo(() => {
    const qLower = liveOverviewQuery.trim().toLowerCase();
    if (qLower.length < 2) return [];
    return channels
      .filter(
        (c) =>
          c.name.toLowerCase().includes(qLower) ||
          (c.show ?? '').toLowerCase().includes(qLower)
      )
      .slice(0, 20);
  }, [channels, liveOverviewQuery]);

  const list = useMemo(() => {
    const qLower = liveChannelQuery.trim().toLowerCase();
    const base = channels.filter((c) => {
      const inGroup = group === 'Alle' ? true : group === 'Favoriten' ? favs.has(c.id) : c.group === group;
      if (!inGroup) return false;
      if (qLower) {
        return (
          c.name.toLowerCase().includes(qLower) ||
          (c.show ?? '').toLowerCase().includes(qLower)
        );
      }
      return true;
    });
    if (liveSort === 'default') return base;
    const copy = [...base];
    if (liveSort === 'asc') return copy.sort((a, b) => a.name.localeCompare(b.name, 'de'));
    if (liveSort === 'desc') return copy.sort((a, b) => b.name.localeCompare(a.name, 'de'));
    return copy.reverse();
  }, [channels, group, favs, liveSort, liveChannelQuery]);
  const visibleList = useMemo(() => list.slice(0, visibleCount), [list, visibleCount]);

  useEffect(() => {
    setVisibleCount(CHANNEL_BATCH);
  }, [group, channels, liveSort, liveChannelQuery]);

  const toggleFav = (id: string) => {
    setFavs((prev) => {
      const n = new Set(prev);
      n.has(id) ? n.delete(id) : n.add(id);
      localStorage.setItem('tivi_favs', JSON.stringify([...n]));
      return n;
    });
  };

  const toggleWatchlist = (id: string) => {
    setWatchlist((prev) => {
      const n = new Set(prev);
      n.has(id) ? n.delete(id) : n.add(id);
      localStorage.setItem('tivi_watchlist', JSON.stringify([...n]));
      return n;
    });
  };

  const getNativePlay = () => (window as any).webkit?.messageHandlers?.nativePlay;
  const lastNativeEpisodeRef = useRef<string | undefined>(undefined);

  useEffect(() => {
    (window as any).__tiviOnNativeProgress = (itemId: string, progress: number, reportedEpId?: string) => {
      if (!Number.isFinite(progress) || progress <= 0) return;
      const epId = reportedEpId || lastNativeEpisodeRef.current;
      setWatchHistory((prev) => {
        const clamped = Math.max(0, Math.min(1, progress));
        const itemProgress = { ...(prev.itemProgress || {}) };
        if (itemId) itemProgress[itemId] = clamped;
        const episodeProgress = { ...(prev.episodeProgress || {}) };
        if (epId) episodeProgress[epId] = clamped;
        const watchedEpisodes = { ...(prev.watchedEpisodes || {}) };
        if (epId && clamped >= 0.95) {
          watchedEpisodes[epId] = true;
        }
        const recent = itemId ? prev.recent.map((r) => (r.id === itemId ? { ...r, progress: clamped } : r)) : prev.recent;
        const next = { ...prev, itemProgress, episodeProgress, watchedEpisodes, recent };
        try {
          localStorage.setItem('tivi_history_v1', JSON.stringify(next));
        } catch {}
        return next;
      });
    };
    (window as any).__tiviOnNativeFavorite = (itemId: string, isFav: boolean) => {
      if (!itemId) return;
      setFavs((prev) => {
        const next = new Set(prev);
        if (isFav) next.add(itemId);
        else next.delete(itemId);
        try {
          localStorage.setItem('tivi_favs', JSON.stringify([...next]));
        } catch {}
        return next;
      });
    };
    return () => {
      delete (window as any).__tiviOnNativeProgress;
      delete (window as any).__tiviOnNativeFavorite;
    };
  }, []);

  const playChannel = (c: Channel, poolOverride?: Channel[]) => {
    setActiveCh(c);
    localStorage.setItem('tivi_last_channel', c.id);
    setWatchHistory((prev) =>
      recordWatchEntry(prev, {
        id: c.id,
        kind: 'channel',
        title: c.name,
        subtitle: c.show || c.group,
        genre: c.group,
        progress: c.progress ?? 0.5
      })
    );
    const nativePlay = getNativePlay();
    // On native iOS app, play ALL Live TV streams (.ts & .m3u8) in native MPVKit (AirPlay, Chromecast, Bluetooth & Background)
    if (nativePlay) {
      const pool = poolOverride && poolOverride.length ? poolOverride : (channels.length ? channels : list);
      const fullIdx = Math.max(0, pool.findIndex((ch) => ch.id === c.id));
      const maxQueue = 4000;
      let start = 0;
      if (pool.length > maxQueue) {
        start = Math.max(0, Math.min(fullIdx - Math.floor(maxQueue / 2), pool.length - maxQueue));
      }
      const slice = pool.slice(start, start + maxQueue);
      const currentIndex = Math.max(0, fullIdx - start);
      const queue = slice.map((ch) => ({
        url: ch.streamUrl,
        title: ch.name,
        subtitle: ch.show ?? ch.group,
        group: ch.group || 'Allgemein',
        logo: ch.logoUrl || '',
        isFavorite: favs.has(ch.id),
        live: true,
        itemId: ch.id,
        episodeId: '',
        startPosition: 0
      }));
      nativePlay.postMessage({
        url: c.streamUrl,
        title: `#${c.number} ${c.name}`,
        subtitle: c.show ?? c.group,
        live: true,
        itemId: c.id,
        startPosition: 0,
        queue,
        currentIndex,
        autoPlayNext: true,
        playerEngine: defaultPlayer
      });
      return;
    }
    setPlay({ url: c.streamUrl, title: c.name, subtitle: c.show ?? c.group, live: true });
  };

  const zap = (d: number) => {
    const l = list.length ? list : channels;
    if (!l.length) return;
    const i = Math.max(0, l.findIndex((c) => c.id === activeCh?.id));
    playChannel(l[(i + d + l.length) % l.length]);
  };

  const playVod = (
    title: string,
    subtitle: string,
    url: string,
    item?: VodItem,
    episodeId?: string,
    episodeLabel?: string
  ) => {
    const offlineKey = episodeId || item?.id || '';
    const offlineRec = offlineKey ? downloads[offlineKey] : undefined;
    const effectiveUrl = offlineRec?.status === 'completed' && offlineRec.localUrl ? offlineRec.localUrl : url;
    if (!effectiveUrl) return;
    const savedProgress = episodeId
      ? watchHistory.episodeProgress?.[episodeId] ?? 0
      : item
      ? watchHistory.itemProgress?.[item.id] ?? 0
      : 0;
    const resumePos = savedProgress > 0.02 && savedProgress < 0.94 ? savedProgress : 0;
    lastNativeEpisodeRef.current = episodeId;
    if (item) {
      setWatchHistory((prev) =>
        recordWatchEntry(prev, {
          id: item.id,
          kind: item.type,
          title: item.title,
          subtitle: item.genre,
          genre: item.genre,
          progress: savedProgress > 0 && savedProgress < 0.95 ? savedProgress : 0.05,
          episodeId,
          episodeLabel
        })
      );
    }
    const nativePlay = getNativePlay();
    // On native iOS app, ALWAYS play Movies & Series in native player with full episode/movie queue
    if (nativePlay) {
      let queue: Array<{
        url: string;
        title: string;
        subtitle: string;
        live: boolean;
        itemId: string;
        episodeId: string;
        startPosition: number;
      }> = [];
      let currentIndex = 0;

      if (item && item.type === 'series' && item.episodes && item.episodes.length > 0) {
        queue = item.episodes
          .filter((ep) => Boolean(ep.streamUrl || item.streamUrl || downloads[ep.id]?.localUrl))
          .map((ep) => {
            const epProg = ep.id === episodeId ? resumePos : (watchHistory.episodeProgress?.[ep.id] ?? 0);
            const epOffline = downloads[ep.id];
            const epUrl = epOffline?.status === 'completed' && epOffline.localUrl
              ? epOffline.localUrl
              : ep.streamUrl || item.streamUrl || effectiveUrl;
            return {
              url: epUrl,
              title: `${item.title} · S${ep.season}E${ep.number}`,
              subtitle: ep.title,
              live: false,
              itemId: item.id,
              episodeId: ep.id,
              startPosition: epProg > 0.02 && epProg < 0.94 ? epProg : 0
            };
          });
        const foundIdx = queue.findIndex((q) => q.episodeId === episodeId || q.url === effectiveUrl);
        currentIndex = foundIdx >= 0 ? foundIdx : 0;
      } else if (item && item.type === 'movie') {
        const movies = vod.filter((v) => v.type === 'movie' && Boolean(v.streamUrl || downloads[v.id]?.localUrl));
        const mIdx = Math.max(0, movies.findIndex((m) => m.id === item.id));
        const start = Math.max(0, mIdx - 50);
        const slice = movies.slice(start, start + 100);
        queue = slice.map((m) => {
          const mp = watchHistory.itemProgress?.[m.id] ?? 0;
          const mOffline = downloads[m.id];
          return {
            url: (mOffline?.status === 'completed' && mOffline.localUrl ? mOffline.localUrl : m.streamUrl) || effectiveUrl,
            title: m.title,
            subtitle: `${m.year} · ${m.genre}`,
            live: false,
            itemId: m.id,
            episodeId: '',
            startPosition: mp > 0.02 && mp < 0.94 ? mp : 0
          };
        });
        const foundIdx = slice.findIndex((m) => m.id === item.id);
        currentIndex = foundIdx >= 0 ? foundIdx : 0;
      }

      nativePlay.postMessage({
        url: effectiveUrl,
        title,
        subtitle,
        live: false,
        itemId: item?.id ?? '',
        episodeId: episodeId ?? '',
        startPosition: resumePos,
        queue,
        currentIndex,
        autoPlayNext: autoNext,
        playerEngine: defaultPlayer
      });
      return;
    }
    setActiveCh(null);
    setPlay({
      url: effectiveUrl,
      title,
      subtitle,
      live: false,
      itemId: item?.id,
      episodeId,
      startPosition: resumePos
    });
  };

  const openTrailer = (url: string, title = 'Trailer') => {
    if (!url) return;
    const nativeTrailer = (window as any).webkit?.messageHandlers?.nativeTrailer;
    if (nativeTrailer) {
      nativeTrailer.postMessage({ url, title, playerEngine: defaultPlayer });
      return;
    }
    window.open(url, '_blank', 'noopener');
  };

  const toggleOfflineDownload = (item: VodItem, targetUrl?: string, customId?: string, customTitle?: string) => {
    const dlId = customId || item.id;
    const dlUrl = targetUrl || item.streamUrl || '';
    const nativeDownload = (window as any).webkit?.messageHandlers?.nativeDownload;
    if (!nativeDownload) return;
    const existing = downloads[dlId];
    if (existing?.status === 'downloading') {
      nativeDownload.postMessage({ action: 'cancel', id: dlId });
      return;
    }
    if (existing?.status === 'completed') {
      nativeDownload.postMessage({ action: 'delete', id: dlId });
      return;
    }
    if (!dlUrl) return;
    const extMatch = dlUrl.split('?')[0].match(/\.([a-z0-9]{2,5})$/i);
    nativeDownload.postMessage({
      action: 'start',
      id: dlId,
      url: dlUrl,
      title: customTitle || item.title,
      posterUrl: item.posterUrl || item.backdropUrl || '',
      type: item.type,
      genre: item.genre || '',
      subtitle: `${item.year || ''} · ${item.genre || ''}`,
      ext: extMatch ? extMatch[1].toLowerCase() : 'mp4'
    });
  };

  const openDetail = async (item: VodItem) => {
    setDetail(item);
    setSourcesOpen(false);
    setDetailScrolled(false);
    const firstSeason = item.episodes?.[0]?.season ?? 1;
    setDetailSeason(firstSeason);
    const pl = activePlaylist || cfg;
    if (pl.type !== 'xtream') return;

    if (item.type === 'series' && item.id.startsWith('ser_') && (!item.episodes?.length || !item.trailerUrl)) {
      setLoadingEps(true);
      try {
        const info = await loadXtreamSeriesDetails(pl, item.id.slice(4));
        if (info.episodes.length) setDetailSeason(info.episodes[0].season);
        setDetail((cur) =>
          cur?.id === item.id
            ? {
                ...cur,
                episodes: info.episodes.length ? info.episodes : cur.episodes,
                trailerUrl: info.trailerUrl ?? cur.trailerUrl,
                backdropUrl: info.backdropUrl ?? cur.backdropUrl,
                synopsis: cur.synopsis || info.synopsis || '',
                cast: info.cast ?? cur.cast,
                director: info.director ?? cur.director
              }
            : cur
        );
      } catch {
        // Ignore episode/detail fetch failure
      } finally {
        setLoadingEps(false);
      }
    } else if (item.type === 'movie' && item.id.startsWith('vod_') && !item.trailerUrl) {
      const m = item.id.match(/^vod_([^_]+)_/);
      if (!m) return;
      try {
        const info = await loadXtreamVodInfo(pl, m[1]);
        setDetail((cur) =>
          cur?.id === item.id
            ? {
                ...cur,
                trailerUrl: info.trailerUrl ?? cur.trailerUrl,
                backdropUrl: info.backdropUrl ?? cur.backdropUrl,
                synopsis: cur.synopsis || info.synopsis || '',
                durationOrSeasons: info.duration || cur.durationOrSeasons,
                cast: info.cast ?? cur.cast,
                director: info.director ?? cur.director
              }
            : cur
        );
      } catch {
        // Ignore VOD info fetch failure
      }
    }
  };

  const upsertPlaylist = (pl: PlaylistConfig) => {
    const id = pl.id || `pl_${Date.now()}`;
    const saved: PlaylistConfig = { ...pl, id };
    setPlaylists((prev) => {
      const idx = prev.findIndex((p) => p.id === id);
      if (idx >= 0) {
        const next = [...prev];
        next[idx] = saved;
        return next;
      }
      return [...prev, saved];
    });
    setActivePlaylistId(id);
    setCfg(saved);
    return saved;
  };

  const loadPlaylist = async (target: PlaylistConfig = cfg) => {
    setLoading(true);
    setStatus('Lade komplette Playlist …');
    try {
      const syncedAt = Date.now();
      const plId = target.id || `pl_${syncedAt}`;
      const withId: PlaylistConfig = { ...target, id: plId };
      if (withId.type === 'demo') {
        epgMapRef.current = {};
        setChannels(DEMO_CHANNELS);
        setVod(DEMO_VOD);
        upsertPlaylist({ ...withId, lastSyncedAt: syncedAt });
        await clearPlaylistCache();
        setStatus(`Demo-Daten geladen (${DEMO_CHANNELS.length} Sender)`);
      } else if (withId.type === 'm3u') {
        if (!withId.m3uUrl.trim()) throw new Error('Bitte gib eine M3U-URL ein');
        const raw = await fetchTextMaybeGzip(withId.m3uUrl.trim());
        const { channels: parsed, detectedEpgUrl } = parseM3uWithMeta(raw);
        if (!parsed.length) throw new Error('Keine Sender in der M3U gefunden');
        let loaded = parsed;
        let epgMap: Record<string, EpgProgram[]> = {};
        const epgUrl = withId.epgUrl.trim() || detectedEpgUrl || '';
        if (withId.loadEpg !== false && epgUrl) {
          setStatus(`${parsed.length} Sender geladen · Lade EPG …`);
          try {
            const xml = await fetchTextMaybeGzip(epgUrl);
            const keys = new Set<string>();
            parsed.forEach((c) => {
              if (c.tvgId) keys.add(c.tvgId.toLowerCase());
              keys.add(c.name.toLowerCase());
            });
            epgMap = parseXmltv(xml, keys);
            loaded = attachEpgToChannels(parsed, epgMap);
          } catch {}
        }
        epgMapRef.current = epgMap;
        loaded = await maybeApplyOriginalLogos(loaded);
        setChannels(loaded);
        upsertPlaylist({ ...withId, epgUrl, lastSyncedAt: syncedAt });
        const cacheData = {
          playlistKey: withId.m3uUrl.trim(),
          channels: loaded,
          vod,
          epgByChannel: epgMap
        };
        await Promise.all([savePlaylistCache(cacheData), savePlaylistCacheFor(plId, cacheData)]);
        setStatus(`${loaded.length} Sender komplett geladen & gespeichert`);
      } else {
        if (!withId.xtreamHost.trim() || !withId.xtreamUser.trim()) {
          throw new Error('Bitte Server-URL, Benutzername und Passwort eingeben');
        }
        const r = await loadXtream(withId, setStatus);
        if (!r.channels.length) throw new Error('Keine Live-Sender vom Xtream-Server erhalten');
        let loaded = r.channels;
        let epgMap: Record<string, EpgProgram[]> = {};
        const epgUrl = withId.epgUrl.trim() || xtreamXmltvUrl(withId);
        if (withId.loadEpg !== false && epgUrl) {
          setStatus(`${r.channels.length} Sender · Lade EPG …`);
          try {
            const xml = await fetchTextMaybeGzip(epgUrl);
            const keys = new Set<string>();
            r.channels.forEach((c) => {
              if (c.tvgId) keys.add(c.tvgId.toLowerCase());
              keys.add(c.name.toLowerCase());
            });
            epgMap = parseXmltv(xml, keys);
            loaded = attachEpgToChannels(r.channels, epgMap);
          } catch {}
        }
        epgMapRef.current = epgMap;
        loaded = await maybeApplyOriginalLogos(loaded);
        const nextVod = r.vod.length ? r.vod : DEMO_VOD;
        setChannels(loaded);
        setVod(nextVod);
        upsertPlaylist({ ...withId, lastSyncedAt: syncedAt });
        const cacheData = {
          playlistKey: `${withId.xtreamHost.trim()}:${withId.xtreamUser.trim()}`,
          channels: loaded,
          vod: nextVod,
          epgByChannel: epgMap
        };
        await Promise.all([savePlaylistCache(cacheData), savePlaylistCacheFor(plId, cacheData)]);
        setStatus(`${loaded.length} Sender, ${r.movieCount} Filme & ${r.seriesCount} Serien gespeichert`);
      }
      setGroup('Alle');
      setLiveSelectedGroup(null);
      setLiveChannelQuery('');
      setLiveChannelSearchOpen(false);
      setLiveGroupDropdownOpen(false);
      setGenre('Alle');
    } catch (e) {
      const msg = (e as Error)?.message || 'Verbindung fehlgeschlagen';
      const isWebPwa = /^https?:$/i.test(window.location.protocol);
      setStatus(`Fehler: ${msg}${isWebPwa && /fetch|load failed|network/i.test(msg) ? ' (evtl. CORS – in der iOS-App ohne CORS)' : ''}`);
    }
    setLoading(false);
  };

  const switchPlaylist = async (pl: PlaylistConfig) => {
    const id = pl.id || 'pl_default';
    setActivePlaylistId(id);
    setCfg(pl);
    setGroup('Alle');
    setLiveSelectedGroup(null);
    setLiveChannelQuery('');
    setLiveChannelSearchOpen(false);
    setLiveGroupDropdownOpen(false);
    setGenre('Alle');
    if (pl.type === 'demo') {
      epgMapRef.current = {};
      setChannels(DEMO_CHANNELS);
      setVod(DEMO_VOD);
      setStatus(`Aktive Wiedergabeliste: ${pl.name || 'TiVi Demo'}`);
      return;
    }
    const cached = await loadPlaylistCacheFor(id);
    if (cached && cached.channels.length > 0) {
      epgMapRef.current = cached.epgByChannel || {};
      let refreshed = Object.keys(epgMapRef.current).length > 0
        ? attachEpgToChannels(cached.channels, epgMapRef.current)
        : cached.channels;
      if (useOriginalLogos) {
        refreshed = await maybeApplyOriginalLogos(refreshed, true);
      }
      setChannels(refreshed);
      setVod(cached.vod.length ? cached.vod : DEMO_VOD);
      await savePlaylistCache({
        playlistKey: cached.meta.playlistKey,
        channels: refreshed,
        vod: cached.vod,
        epgByChannel: cached.epgByChannel
      });
      setStatus(`Gewechselt zu „${pl.name || 'Playlist'}“ (${refreshed.length} Sender)`);
    } else {
      await loadPlaylist(pl);
    }
  };

  const persistUpdatedChannels = async (nextChannels: Channel[]) => {
    const pl = activePlaylist || cfg;
    if (!pl || pl.type === 'demo') return;
    const plId = pl.id || 'pl_default';
    const playlistKey =
      pl.type === 'm3u' ? pl.m3uUrl.trim() : `${pl.xtreamHost.trim()}:${pl.xtreamUser.trim()}`;
    const cacheData = {
      playlistKey,
      channels: nextChannels,
      vod,
      epgByChannel: epgMapRef.current
    };
    await Promise.all([savePlaylistCache(cacheData), savePlaylistCacheFor(plId, cacheData)]);
  };

  const refreshOriginalLogosNow = async (forceRefresh = true) => {
    if (logoUpdating) return;
    setLogoUpdating(true);
    setLogoStatus('Lade offizielle Sender-Logo-Datenbank (iptv-org) …');
    try {
      const index = await getOriginalLogoIndex(forceRefresh);
      const { channels: updated, matchedCount, updatedCount } = applyOriginalLogos(channels, index);
      setChannels(updated);
      await persistUpdatedChannels(updated);
      setLogoStatus(
        `${matchedCount} von ${channels.length} Sendern zugeordnet (${updatedCount} Logos aktualisiert).`
      );
    } catch (e) {
      setLogoStatus(`Fehler beim Laden der Logos: ${(e as Error)?.message || 'Unbekannt'}`);
    } finally {
      setLogoUpdating(false);
    }
  };

  const toggleOriginalLogos = async () => {
    const next = !useOriginalLogos;
    setUseOriginalLogos(next);
    if (next) {
      await refreshOriginalLogosNow(false);
    } else {
      const restored = restoreProviderLogos(channels);
      setChannels(restored);
      await persistUpdatedChannels(restored);
      setLogoStatus('Anbieter-Logos wiederhergestellt.');
    }
  };

  const startNewPlaylist = () => {
    setCfg({
      ...defaultPlaylist(`pl_${Date.now()}`),
      type: 'xtream',
      name: `Playlist ${playlists.length + 1}`
    });
    setStatus('Neue Wiedergabeliste ausfüllen und auf „Speichern & Aktivieren“ tippen.');
  };

  const deletePlaylist = async (id: string) => {
    if (playlists.length <= 1) return;
    const remaining = playlists.filter((p) => p.id !== id);
    setPlaylists(remaining);
    await deletePlaylistCacheFor(id);
    if (id === activePlaylistId && remaining[0]) {
      await switchPlaylist(remaining[0]);
    } else if (cfg.id === id && remaining[0]) {
      setCfg(remaining[0]);
    }
  };

  const q = query.trim().toLowerCase();
  const results = useMemo(
    () =>
      q
        ? {
            ch: channels.filter((c) => c.name.toLowerCase().includes(q) || (c.show ?? '').toLowerCase().includes(q) || c.group.toLowerCase().includes(q)).slice(0, 80),
            vod: vod.filter((v) => v.title.toLowerCase().includes(q) || v.genre.toLowerCase().includes(q)).slice(0, 60),
          }
        : null,
    [q, channels, vod]
  );

  const titles: Record<AppTab, string> = {
    home: 'Start',
    live: 'Live TV',
    movies: 'Filme',
    series: 'Serien',
    search: 'Suche',
    settings: 'Mehr',
  };

  const hero = list[0];
  const detailSeasons = useMemo(
    () => Array.from(new Set((detail?.episodes || []).map((e) => e.season))).sort((a, b) => a - b),
    [detail]
  );
  const detailEpisodes = useMemo(
    () =>
      detailSeasons.length > 1
        ? (detail?.episodes || []).filter((e) => e.season === detailSeason)
        : detail?.episodes || [],
    [detail, detailSeasons.length, detailSeason]
  );

  const handleMainScroll = (e: React.UIEvent<HTMLElement>) => {
    if (tab !== 'live') return;
    const el = e.currentTarget;
    if (visibleCount < list.length && el.scrollHeight - el.scrollTop - el.clientHeight < 400) {
      setVisibleCount((v) => Math.min(list.length, v + CHANNEL_BATCH));
    }
  };

  const isFullBleedVod = (tab === 'movies' || tab === 'series') && genre === 'Alle';

  return (
    <div className="h-[100dvh] flex flex-col overflow-hidden relative">
      {!(tab === 'live' && liveSelectedGroup !== null) && (
        <header
          className={`${isFullBleedVod ? 'absolute top-0 inset-x-0 z-20 bg-gradient-to-b from-black/55 to-transparent' : 'shrink-0'} px-5 pb-2 flex items-end justify-between gap-3`}
          style={{ paddingTop: 'max(14px, env(safe-area-inset-top))' }}
        >
          <h1 className="text-[34px] font-bold tracking-tight leading-none drop-shadow">{titles[tab]}</h1>
          <div className="flex items-center gap-2.5 pb-0.5">
            <button
              onClick={() => setTab('search')}
              aria-label="Suche"
              className={`btn-round !w-9 !h-9 ${tab === 'search' ? 'pill-active' : ''}`}
            >
              <Search size={18} />
            </button>
            <span className="text-white/60 text-sm tabular-nums">{clock}</span>
          </div>
        </header>
      )}

      <main
        className={`flex-1 overflow-y-auto overscroll-contain ${isFullBleedVod ? '' : 'pt-2'}`}
        style={{ paddingBottom: 'calc(96px + env(safe-area-inset-bottom))' }}
        onScroll={handleMainScroll}
      >
        {tab === 'live' && liveSelectedGroup === null && (
          <div className="px-4 space-y-4 pb-4">
            {/* 1. Kombi-Suche für Gruppen & Sender */}
            <div className="relative">
              <Search size={16} className="absolute left-3.5 top-1/2 -translate-y-1/2 text-white/45 pointer-events-none" />
              <input
                value={liveOverviewQuery}
                onChange={(e) => setLiveOverviewQuery(e.target.value)}
                placeholder="Gruppe oder Sender suchen…"
                type="search"
                className="glass w-full rounded-2xl pl-10 pr-9 py-2.5 text-sm text-white placeholder:text-white/45 outline-none"
              />
              {liveOverviewQuery && (
                <button
                  onClick={() => setLiveOverviewQuery('')}
                  aria-label="Suche leeren"
                  className="absolute right-3 top-1/2 -translate-y-1/2 text-white/55 hover:text-white"
                >
                  <X size={16} />
                </button>
              )}
            </div>

            {/* 2. Auto-Präfix-Chips (DE, AT, TR, Angepinnt...) */}
            {livePrefixOptions.length > 1 && (
              <div className="flex gap-2 overflow-x-auto no-scrollbar pb-0.5">
                {livePrefixOptions.map((pfx) => {
                  const active = livePrefixFilter === pfx;
                  return (
                    <button
                      key={pfx}
                      onClick={() => setLivePrefixFilter(pfx)}
                      className={`chip !min-h-[34px] !px-3.5 text-xs font-semibold transition-colors ${
                        active ? 'pill-active' : 'text-white/80'
                      }`}
                    >
                      {pfx === 'Angepinnt' ? '📌 Angepinnt' : pfx}
                    </button>
                  );
                })}
              </div>
            )}

            {/* 3. Zuletzt geschaut (1-Tap Schnellstart) */}
            {!liveOverviewQuery.trim() && recentLiveChannels.length > 0 && (
              <section className="space-y-2">
                <h2 className="text-xs font-semibold uppercase tracking-wider text-white/55 px-1 flex items-center gap-1.5">
                  <Clock size={12} /> Zuletzt geschaut
                </h2>
                <div className="flex gap-2.5 overflow-x-auto no-scrollbar pb-0.5">
                  {recentLiveChannels.map((ch) => {
                    const title = cleanChannelTitle(ch.name);
                    return (
                      <button
                        key={`rec_live_${ch.id}`}
                        onClick={() => playChannel(ch)}
                        className="glass shrink-0 w-[164px] rounded-2xl p-2.5 flex items-center gap-2.5 text-left active:scale-95 transition-transform"
                      >
                        <span className="w-10 h-10 rounded-xl bg-white/10 border border-white/15 shrink-0 flex items-center justify-center p-1 overflow-hidden">
                          {ch.logoUrl ? (
                            <img src={ch.logoUrl} alt="" className="w-full h-full object-contain" loading="lazy" />
                          ) : (
                            <span className="text-xs font-bold text-white/75">{title.slice(0, 2).toUpperCase()}</span>
                          )}
                        </span>
                        <span className="min-w-0 flex-1">
                          <span className="block text-xs font-semibold text-white truncate">{title}</span>
                          <span className="block text-[10px] text-white/55 truncate mt-0.5">{ch.show || ch.group}</span>
                        </span>
                      </button>
                    );
                  })}
                </div>
              </section>
            )}

            {/* Direkte Sendertreffer bei Suche */}
            {overviewMatchingChannels.length > 0 && (
              <section className="space-y-2">
                <h2 className="text-xs font-semibold uppercase tracking-wider text-white/55 px-1">
                  Passende Sender ({overviewMatchingChannels.length})
                </h2>
                <ul className="space-y-2">
                  {overviewMatchingChannels.map((c) => {
                    const title = cleanChannelTitle(c.name);
                    return (
                      <li key={`ov_ch_${c.id}`} className="glass rounded-2xl flex items-center gap-3 px-3.5 py-2.5">
                        <button
                          onClick={() => playChannel(c)}
                          className="flex-1 min-w-0 flex items-center gap-3 text-left active:opacity-75 transition-opacity"
                        >
                          <span className="w-10 h-10 rounded-xl bg-white/10 border border-white/15 shrink-0 flex items-center justify-center p-1 overflow-hidden">
                            {c.logoUrl ? (
                              <img src={c.logoUrl} alt="" className="w-full h-full object-contain" loading="lazy" />
                            ) : (
                              <span className="text-xs font-bold text-white/75">{title.slice(0, 2).toUpperCase()}</span>
                            )}
                          </span>
                          <span className="min-w-0 flex-1">
                            <span className="flex items-center gap-1.5">
                              <span className="text-sm font-semibold text-white truncate">{title}</span>
                              {c.badge && c.badge !== 'SD' && (
                                <span className="text-[9px] font-bold px-1.5 py-0.5 rounded bg-white/12 text-white/80 shrink-0">
                                  {c.badge}
                                </span>
                              )}
                            </span>
                            <span className="block text-[11px] text-white/60 truncate mt-0.5">
                              {c.show ? `${c.show}${c.timeRange && c.timeRange !== 'Live' ? ` (${c.timeRange})` : ''} · ` : ''}
                              {c.group}
                            </span>
                          </span>
                        </button>
                        <button
                          aria-label="Favorit"
                          onClick={() => toggleFav(c.id)}
                          className="w-9 h-9 rounded-full flex items-center justify-center shrink-0 active:scale-90 transition-transform"
                        >
                          <Heart size={17} className={favs.has(c.id) ? 'text-amber-400 fill-amber-400' : 'text-white/40'} />
                        </button>
                      </li>
                    );
                  })}
                </ul>
              </section>
            )}

            {/* 4. Favoriten Sektion */}
            {!liveOverviewQuery.trim() && livePrefixFilter === 'Alle' && (
              <section className="space-y-2">
                <h2 className="text-xs font-semibold uppercase tracking-wider text-white/55 px-1">Favoriten</h2>
                <div className="glass rounded-2xl divide-y divide-white/10 overflow-hidden">
                  <button
                    onClick={() => {
                      setGroup('Favoriten');
                      setLiveSelectedGroup('Favoriten');
                      setLiveChannelQuery('');
                      setLiveChannelSearchOpen(false);
                      setLiveMenuOpen(false);
                    }}
                    className="w-full px-4 py-3.5 flex items-center justify-between gap-3 text-left active:bg-white/10 transition-colors"
                  >
                    <span className="flex items-center gap-3 min-w-0">
                      <Star size={18} className="text-amber-400 fill-amber-400 shrink-0" />
                      <span className="text-[16px] font-semibold text-white truncate">Favoriten</span>
                    </span>
                    <span className="flex items-center gap-2 text-sm text-white/55 shrink-0">
                      <span className="tabular-nums">{favs.size}</span>
                      <ChevronRight size={16} />
                    </span>
                  </button>
                  {groupCounts.favCategories.slice(0, 5).map((fg) => (
                    <button
                      key={`favcat_${fg.name}`}
                      onClick={() => {
                        setGroup(fg.name);
                        setLiveSelectedGroup(fg.name);
                        setLiveChannelQuery('');
                        setLiveChannelSearchOpen(false);
                        setLiveMenuOpen(false);
                      }}
                      className="w-full px-4 py-3 flex items-center justify-between gap-3 text-left active:bg-white/10 transition-colors"
                    >
                      <span className="flex items-center gap-3 min-w-0">
                        <Radio size={16} className="text-white/75 shrink-0" />
                        <span className="text-[15px] font-medium text-white truncate">{fg.name}</span>
                      </span>
                      <span className="flex items-center gap-2 text-sm text-white/55 shrink-0">
                        <span className="tabular-nums">{fg.count}</span>
                        <ChevronRight size={16} />
                      </span>
                    </button>
                  ))}
                </div>
              </section>
            )}

            {/* 5. Angepinnte Gruppen */}
            {pinnedOverviewCategories.length > 0 && livePrefixFilter !== 'Angepinnt' && !liveEditGroups && (
              <section className="space-y-2">
                <h2 className="text-xs font-semibold uppercase tracking-wider text-white/55 px-1 flex items-center gap-1.5">
                  <Pin size={12} className="text-amber-400" /> Angepinnt
                </h2>
                <div className="glass rounded-2xl divide-y divide-white/10 overflow-hidden">
                  {pinnedOverviewCategories.map((cat) => (
                    <button
                      key={`pin_${cat.name}`}
                      onClick={() => {
                        setGroup(cat.name);
                        setLiveSelectedGroup(cat.name);
                        setLiveChannelQuery('');
                        setLiveChannelSearchOpen(false);
                        setLiveMenuOpen(false);
                      }}
                      className="w-full px-4 py-3.5 flex items-center justify-between gap-3 text-left active:bg-white/10 transition-colors"
                    >
                      <span className="flex items-center gap-2.5 min-w-0">
                        <Pin size={14} className="text-amber-400 shrink-0" />
                        <span className="text-[16px] font-semibold text-white truncate">{cat.name}</span>
                      </span>
                      <span className="flex items-center gap-2 text-sm text-white/55 shrink-0">
                        <span className="tabular-nums">{cat.count}</span>
                        <ChevronRight size={16} />
                      </span>
                    </button>
                  ))}
                </div>
              </section>
            )}

            {/* 6. Kategorien Sektion inkl. Bearbeiten (Anpinnen / Ausblenden) */}
            <section className="space-y-2">
              <div className="flex items-center justify-between px-1">
                <h2 className="text-xs font-semibold uppercase tracking-wider text-white/55">
                  Kategorien ({filteredOverviewCategories.length})
                </h2>
                <button
                  onClick={() => setLiveEditGroups((v) => !v)}
                  className={`text-xs font-semibold px-2.5 py-1 rounded-full transition-colors ${
                    liveEditGroups ? 'pill-active' : 'bg-white/10 text-white/75'
                  }`}
                >
                  {liveEditGroups ? 'Fertig' : 'Bearbeiten'}
                </button>
              </div>
              <div className="glass rounded-2xl divide-y divide-white/10 overflow-hidden">
                {!liveOverviewQuery.trim() && livePrefixFilter === 'Alle' && !liveEditGroups && (
                  <button
                    onClick={() => {
                      setGroup('Alle');
                      setLiveSelectedGroup('Alle Sender');
                      setLiveChannelQuery('');
                      setLiveChannelSearchOpen(false);
                      setLiveMenuOpen(false);
                    }}
                    className="w-full px-4 py-3.5 flex items-center justify-between gap-3 text-left active:bg-white/10 transition-colors"
                  >
                    <span className="text-[16px] font-semibold text-white truncate">Alle Sender</span>
                    <span className="flex items-center gap-2 text-sm text-white/55 shrink-0">
                      <span className="tabular-nums">{channels.length}</span>
                      <ChevronRight size={16} />
                    </span>
                  </button>
                )}
                {filteredOverviewCategories.map((cat) => {
                  const isPinned = pinnedGroups.has(cat.name);
                  const isHidden = hiddenGroups.has(cat.name);
                  if (liveEditGroups) {
                    return (
                      <div
                        key={`cat_${cat.name}`}
                        className={`w-full px-4 py-3 flex items-center justify-between gap-2 ${
                          isHidden ? 'opacity-45' : ''
                        }`}
                      >
                        <div className="min-w-0 flex-1">
                          <div className="text-[15px] font-semibold text-white truncate">{cat.name}</div>
                          <div className="text-[11px] text-white/50 tabular-nums">{cat.count} Sender</div>
                        </div>
                        <div className="flex items-center gap-1.5 shrink-0">
                          <button
                            onClick={() => togglePinGroup(cat.name)}
                            aria-label={isPinned ? 'Lösen' : 'Anpinnen'}
                            className={`w-9 h-9 rounded-full flex items-center justify-center transition-colors ${
                              isPinned ? 'bg-amber-400 text-black' : 'bg-white/10 text-white/70'
                            }`}
                          >
                            <Pin size={15} />
                          </button>
                          <button
                            onClick={() => toggleHideGroup(cat.name)}
                            aria-label={isHidden ? 'Einblenden' : 'Ausblenden'}
                            className={`w-9 h-9 rounded-full flex items-center justify-center transition-colors ${
                              isHidden ? 'bg-red-500/30 text-red-200' : 'bg-white/10 text-white/70'
                            }`}
                          >
                            {isHidden ? <EyeOff size={15} /> : <Eye size={15} />}
                          </button>
                        </div>
                      </div>
                    );
                  }
                  return (
                    <button
                      key={`cat_${cat.name}`}
                      onClick={() => {
                        setGroup(cat.name);
                        setLiveSelectedGroup(cat.name);
                        setLiveChannelQuery('');
                        setLiveChannelSearchOpen(false);
                        setLiveMenuOpen(false);
                      }}
                      className="w-full px-4 py-3.5 flex items-center justify-between gap-3 text-left active:bg-white/10 transition-colors"
                    >
                      <span className="text-[16px] font-semibold text-white truncate">{cat.name}</span>
                      <span className="flex items-center gap-2 text-sm text-white/55 shrink-0">
                        <span className="tabular-nums">{cat.count}</span>
                        <ChevronRight size={16} />
                      </span>
                    </button>
                  );
                })}
                {filteredOverviewCategories.length === 0 && (
                  <p className="text-center text-sm text-white/50 py-6">Keine passenden Kategorien.</p>
                )}
              </div>
            </section>
          </div>
        )}

        {tab === 'live' && liveSelectedGroup !== null && (
          <div className="relative pb-4">
            {/* Group Header (< Back | Group Switcher Dropdown | Search + ••• Menu) */}
            <div
              className="sticky top-0 z-20 px-4 pb-3 space-y-2 backdrop-blur-xl"
              style={{
                paddingTop: 'max(10px, env(safe-area-inset-top))',
                background: 'color-mix(in srgb, var(--tivi-bg) 82%, transparent)'
              }}
            >
              <div className="flex items-center justify-between gap-2">
                <button
                  onClick={() => {
                    setLiveSelectedGroup(null);
                    setLiveMenuOpen(false);
                    setLiveGroupDropdownOpen(false);
                    setLiveChannelSearchOpen(false);
                    setLiveChannelQuery('');
                  }}
                  aria-label="Zurück"
                  className="btn-round glass !w-10 !h-10 shrink-0 active:scale-95 transition-transform"
                >
                  <ChevronLeft size={22} />
                </button>
                <button
                  onClick={() => {
                    setLiveGroupDropdownOpen((v) => !v);
                    setLiveMenuOpen(false);
                  }}
                  className="min-w-0 flex-1 flex items-center justify-center gap-1.5 px-2 py-1.5 rounded-full active:bg-white/10"
                >
                  <h2 className="text-[17px] font-bold tracking-tight truncate">{liveSelectedGroup}</h2>
                  <ChevronDown
                    size={16}
                    className={`shrink-0 text-white/65 transition-transform ${liveGroupDropdownOpen ? 'rotate-180' : ''}`}
                  />
                </button>
                <div className="flex items-center gap-1.5 shrink-0">
                  <button
                    onClick={() => {
                      setLiveChannelSearchOpen((v) => {
                        if (v) setLiveChannelQuery('');
                        return !v;
                      });
                    }}
                    aria-label="In Gruppe suchen"
                    className={`btn-round glass !w-10 !h-10 active:scale-95 transition-transform ${
                      liveChannelSearchOpen ? 'pill-active' : ''
                    }`}
                  >
                    <Search size={18} />
                  </button>
                  <button
                    onClick={() => {
                      setLiveMenuOpen((v) => !v);
                      setLiveGroupDropdownOpen(false);
                    }}
                    aria-label="Ansicht und Sortierung"
                    className="btn-round glass !w-10 !h-10 active:scale-95 transition-transform"
                  >
                    <MoreHorizontal size={20} />
                  </button>
                </div>
              </div>

              {liveChannelSearchOpen && (
                <div className="relative">
                  <Search size={15} className="absolute left-3.5 top-1/2 -translate-y-1/2 text-white/45 pointer-events-none" />
                  <input
                    value={liveChannelQuery}
                    onChange={(e) => setLiveChannelQuery(e.target.value)}
                    placeholder={`In „${liveSelectedGroup}“ suchen…`}
                    type="search"
                    autoFocus
                    className="glass w-full rounded-2xl pl-9 pr-9 py-2 text-sm text-white placeholder:text-white/45 outline-none"
                  />
                  {liveChannelQuery && (
                    <button
                      onClick={() => setLiveChannelQuery('')}
                      aria-label="Suche leeren"
                      className="absolute right-3 top-1/2 -translate-y-1/2 text-white/55"
                    >
                      <X size={15} />
                    </button>
                  )}
                </div>
              )}
            </div>

            {/* Schneller Gruppen-Wechsler im Header */}
            {liveGroupDropdownOpen && (
              <>
                <div className="fixed inset-0 z-20" onClick={() => setLiveGroupDropdownOpen(false)} />
                <div
                  className="glass-strong fixed inset-x-4 z-30 rounded-2xl max-h-[60dvh] overflow-y-auto overscroll-contain divide-y divide-white/10 shadow-2xl"
                  style={{ top: 'calc(max(10px, env(safe-area-inset-top)) + 52px)' }}
                >
                  {[
                    { name: 'Favoriten', count: favs.size, targetGroup: 'Favoriten' },
                    { name: 'Alle Sender', count: channels.length, targetGroup: 'Alle' },
                    ...groupCounts.categories
                      .filter((c) => !hiddenGroups.has(c.name))
                      .map((c) => ({ name: c.name, count: c.count, targetGroup: c.name }))
                  ].map((opt) => {
                    const selected = liveSelectedGroup === opt.name;
                    return (
                      <button
                        key={`sw_${opt.name}`}
                        onClick={() => {
                          setGroup(opt.targetGroup);
                          setLiveSelectedGroup(opt.name);
                          setLiveGroupDropdownOpen(false);
                          setLiveChannelQuery('');
                        }}
                        className={`w-full px-4 py-3 flex items-center justify-between gap-3 text-left text-sm ${
                          selected ? 'bg-white/12 text-amber-400 font-semibold' : 'text-white/90 active:bg-white/10'
                        }`}
                      >
                        <span className="truncate">{opt.name}</span>
                        <span className="flex items-center gap-2 shrink-0 text-xs text-white/55">
                          <span className="tabular-nums">{opt.count}</span>
                          {selected && <Check size={14} className="text-amber-400" />}
                        </span>
                      </button>
                    );
                  })}
                </div>
              </>
            )}

            {/* ••• View & Sorting Menu */}
            {liveMenuOpen && (
              <>
                <div className="fixed inset-0 z-20" onClick={() => setLiveMenuOpen(false)} />
                <div
                  className="glass-strong fixed right-4 z-30 w-64 rounded-2xl shadow-2xl overflow-hidden text-sm"
                  style={{ top: 'calc(max(10px, env(safe-area-inset-top)) + 52px)' }}
                >
                  <div className="px-4 pt-3 pb-1.5 text-xs font-medium text-white/50">Ansicht</div>
                  {(
                    [
                      { id: 'grid', label: 'Raster', icon: <LayoutGrid size={16} /> },
                      { id: 'list', label: 'Liste', icon: <List size={16} /> },
                      { id: 'guide', label: 'TV-Guide', icon: <Calendar size={16} /> },
                    ] as const
                  ).map((opt) => (
                    <button
                      key={opt.id}
                      onClick={() => {
                        setLiveViewMode(opt.id);
                        setLiveMenuOpen(false);
                      }}
                      className="w-full px-4 py-2.5 flex items-center gap-3 text-left hover:bg-white/10 active:bg-white/15"
                    >
                      <span className="w-4 flex items-center justify-center text-white">
                        {liveViewMode === opt.id ? <Check size={15} /> : null}
                      </span>
                      <span className="text-white/80">{opt.icon}</span>
                      <span className="flex-1 text-white">{opt.label}</span>
                    </button>
                  ))}

                  <div className="h-px bg-white/10 my-1" />
                  <div className="px-4 pt-2 pb-1.5 text-xs font-medium text-white/50">Sortierung</div>
                  {(
                    [
                      { id: 'default', label: 'Standard' },
                      { id: 'recent', label: 'Neueste zuerst' },
                      { id: 'asc', label: 'Alphabetisch (A–Z)' },
                      { id: 'desc', label: 'Alphabetisch (Z–A)' },
                    ] as const
                  ).map((opt) => (
                    <button
                      key={opt.id}
                      onClick={() => {
                        setLiveSort(opt.id);
                        setLiveMenuOpen(false);
                      }}
                      className="w-full px-4 py-2.5 flex items-center gap-3 text-left hover:bg-white/10 active:bg-white/15"
                    >
                      <span className="w-4 flex items-center justify-center text-white">
                        {liveSort === opt.id ? <Check size={15} /> : null}
                      </span>
                      <span className="flex-1 text-white">{opt.label}</span>
                    </button>
                  ))}
                </div>
              </>
            )}

            {/* Channel List / Grid / TV-Guide */}
            {liveViewMode === 'grid' ? (
              <div className="px-4 grid grid-cols-2 gap-3 pt-1">
                {visibleList.map((c) => {
                  const title = cleanChannelTitle(c.name);
                  return (
                    <div
                      key={c.id}
                      onClick={() => playChannel(c)}
                      className="glass rounded-2xl p-3 cursor-pointer active:scale-[0.97] transition-transform"
                    >
                      <div className="aspect-[16/10] rounded-xl bg-white/8 border border-white/10 relative flex items-center justify-center p-3 overflow-hidden">
                        {c.logoUrl ? (
                          <img src={c.logoUrl} alt="" className="max-h-12 max-w-[80%] object-contain" loading="lazy" />
                        ) : (
                          <span className="text-sm font-bold text-white/75">{title.slice(0, 2).toUpperCase()}</span>
                        )}
                        {c.badge && c.badge !== 'SD' && (
                          <span className="absolute top-1.5 left-1.5 text-[9px] font-bold px-1.5 py-0.5 rounded bg-black/50 text-white/85">
                            {c.badge}
                          </span>
                        )}
                        <button
                          aria-label="Favorit"
                          onClick={(e) => {
                            e.stopPropagation();
                            toggleFav(c.id);
                          }}
                          className="absolute top-1.5 right-1.5 w-7 h-7 rounded-full bg-black/40 flex items-center justify-center"
                        >
                          <Heart size={13} className={favs.has(c.id) ? 'text-amber-400 fill-amber-400' : 'text-white/55'} />
                        </button>
                      </div>
                      <div className="mt-2 text-xs font-semibold text-white truncate">{title}</div>
                      <div className="text-[11px] text-white/55 truncate">{c.show || c.group}</div>
                    </div>
                  );
                })}
              </div>
            ) : (
              <ul className="px-4 space-y-2 pt-1">
                {visibleList.map((c) => {
                  const title = cleanChannelTitle(c.name);
                  const currentLine = c.show
                    ? `${c.show}${c.timeRange && c.timeRange !== 'Live' ? ` · ${c.timeRange}` : ''}`
                    : c.group;
                  return (
                    <li key={c.id} className="glass rounded-2xl flex items-center gap-3 px-3.5 py-2.5">
                      <button
                        onClick={() => playChannel(c)}
                        className="flex-1 min-w-0 flex items-center gap-3 text-left active:opacity-75 transition-opacity"
                      >
                        <span className="w-11 h-11 rounded-xl bg-white/10 border border-white/15 shrink-0 flex items-center justify-center p-1 overflow-hidden">
                          {c.logoUrl ? (
                            <img src={c.logoUrl} alt="" className="w-full h-full object-contain" loading="lazy" />
                          ) : (
                            <span className="text-xs font-bold text-white/75">{title.slice(0, 2).toUpperCase()}</span>
                          )}
                        </span>
                        <span className="min-w-0 flex-1">
                          <span className="flex items-center gap-1.5">
                            <span className="text-[15px] font-semibold text-white truncate">{title}</span>
                            {c.badge && c.badge !== 'SD' && (
                              <span className="text-[9px] font-bold px-1.5 py-0.5 rounded bg-white/12 text-white/80 shrink-0">
                                {c.badge}
                              </span>
                            )}
                          </span>
                          {currentLine && (
                            <span className="block text-xs text-white/70 truncate mt-0.5">{currentLine}</span>
                          )}
                          {liveViewMode === 'guide' && c.progress != null && (
                            <span className="block h-[3px] mt-1.5 rounded-full bg-white/15 overflow-hidden">
                              <span
                                className="block h-full bg-amber-400"
                                style={{ width: `${Math.round(c.progress * 100)}%` }}
                              />
                            </span>
                          )}
                          {liveViewMode === 'guide' && c.nextShow && (
                            <span className="block text-[11px] text-white/45 truncate mt-1">
                              Danach: {c.nextShow}
                              {c.nextTime ? ` (${c.nextTime.split(' – ')[0]})` : ''}
                            </span>
                          )}
                        </span>
                      </button>
                      {c.tvArchive && cfg.type === 'xtream' && (
                        <button
                          aria-label="Catch-Up / Replay"
                          onClick={() => setCatchupChannel(c)}
                          className="w-9 h-9 rounded-full flex items-center justify-center shrink-0 text-sky-300 active:scale-90 transition-transform"
                        >
                          <RotateCcw size={16} />
                        </button>
                      )}
                      <button
                        aria-label="Favorit"
                        onClick={() => toggleFav(c.id)}
                        className="w-9 h-9 rounded-full flex items-center justify-center shrink-0 active:scale-90 transition-transform"
                      >
                        <Heart size={18} className={favs.has(c.id) ? 'text-amber-400 fill-amber-400' : 'text-white/40'} />
                      </button>
                    </li>
                  );
                })}
              </ul>
            )}

            {visibleCount < list.length && (
              <div className="px-4 pt-4">
                <button
                  onClick={() => setVisibleCount((v) => Math.min(list.length, v + CHANNEL_BATCH))}
                  className="glass rounded-2xl w-full py-3.5 text-sm font-semibold text-white/85 active:bg-white/10"
                >
                  Weitere Sender laden ({visibleCount} / {list.length})
                </button>
              </div>
            )}
            {!list.length && <p className="text-center text-white/50 py-10">Keine Sender in dieser Gruppe.</p>}
          </div>
        )}

        {tab === 'movies' && (
          <MobileVodTab
            t="movie"
            vod={vod}
            genre={genre}
            watchlist={watchlist}
            progressMap={watchHistory.itemProgress}
            continueItems={continueMovies}
            onGenre={setGenre}
            onOpen={openDetail}
            onToggleWatchlist={toggleWatchlist}
          />
        )}
        {tab === 'series' && (
          <MobileVodTab
            t="series"
            vod={vod}
            genre={genre}
            watchlist={watchlist}
            progressMap={watchHistory.itemProgress}
            continueItems={continueSeries}
            onGenre={setGenre}
            onOpen={openDetail}
            onToggleWatchlist={toggleWatchlist}
          />
        )}

        {tab === 'search' && (
          <div className="px-4">
            <input
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Sendungen, Filme und mehr"
              className="glass w-full rounded-2xl px-4 py-3 outline-none"
              type="search"
              enterKeyHint="search"
            />
            {!results ? (
              <div className="mt-4 grid grid-cols-3 gap-2.5">
                {([
                  ['4K HDR', '4K', 'linear-gradient(135deg,#0a84ff,#bf5af2)'],
                  ['Action', 'Action', 'linear-gradient(135deg,#ff6b35,#541c08)'],
                  ['Comedy', 'Comedy', 'linear-gradient(135deg,#32d74b,#0b3b1e)'],
                  ['Drama', 'Drama', 'linear-gradient(135deg,#3b82f6,#0b192c)'],
                  ['Sci-Fi', 'Sci-Fi', 'linear-gradient(135deg,#2dd4bf,#0f292e)'],
                  ['Thriller', 'Thriller', 'linear-gradient(135deg,#ef4444,#2a0a0a)'],
                  ['Kinder', 'Kinder', 'linear-gradient(135deg,#f472b6,#4a1942)'],
                  ['Doku', 'Doku', 'linear-gradient(135deg,#fbbf24,#3e2707)']
                ] as [string, string, string][]).map(([label, qVal, bg]) => (
                  <button
                    key={label}
                    onClick={() => setQuery(qVal)}
                    className="aspect-[3/4] rounded-2xl p-2.5 flex items-end text-left font-bold text-sm text-white active:scale-95 transition-transform border border-white/15"
                    style={{ background: bg }}
                  >
                    {label}
                  </button>
                ))}
              </div>
            ) : (
              <div className="mt-4 space-y-5">
                {results.ch.length > 0 && (
                  <section>
                    <h2 className="text-sm text-white/60 mb-2">Sender</h2>
                    <ul className="space-y-2">
                      {results.ch.map((c) => (
                        <li key={c.id}>
                          <button onClick={() => playChannel(c)} className="glass rounded-2xl w-full min-h-[56px] px-4 py-2 text-left active:bg-white/10">
                            <span className="font-semibold block truncate">{c.name}</span>
                            <span className="block text-sm text-white/60 truncate">{c.show || c.group}</span>
                          </button>
                        </li>
                      ))}
                    </ul>
                  </section>
                )}
                {results.vod.length > 0 && (
                  <section>
                    <h2 className="text-sm text-white/60 mb-2">Filme &amp; Serien</h2>
                    <div className="grid grid-cols-2 gap-3">
                      {results.vod.map((v) => (
                        <MobilePoster key={v.id} v={v} progress={watchHistory.itemProgress?.[v.id] ?? 0} onOpen={openDetail} />
                      ))}
                    </div>
                  </section>
                )}
                {!results.ch.length && !results.vod.length && <p className="text-center text-white/50 py-8">Nichts gefunden.</p>}
              </div>
            )}
          </div>
        )}

        {tab === 'settings' && (
          <div className="px-4 space-y-4">
            <section className="glass rounded-3xl p-4 space-y-3">
              <div className="flex items-center justify-between gap-2">
                <div className="min-w-0">
                  <h2 className="font-semibold text-lg">1. Wiedergabelisten</h2>
                  <p className="text-xs text-white/60">
                    {channels.length} Sender · {vod.length} Filme/Serien
                  </p>
                </div>
                <div className="flex items-center gap-1.5 shrink-0">
                  <button
                    onClick={startNewPlaylist}
                    className="chip text-xs font-semibold gap-1"
                  >
                    <Plus size={14} /> Neu
                  </button>
                  <button
                    onClick={() => loadPlaylist(activePlaylist || cfg)}
                    disabled={loading}
                    className="chip text-xs font-semibold gap-1.5"
                  >
                    <RefreshCw size={14} className={loading ? 'animate-spin' : ''} /> Sync
                  </button>
                </div>
              </div>

              {/* Gespeicherte Wiedergabelisten */}
              <div className="space-y-2">
                {playlists.map((pl) => {
                  const isActive = (pl.id || 'pl_default') === activePlaylistId;
                  const title =
                    (pl.name || '').trim() ||
                    (pl.type === 'xtream'
                      ? pl.xtreamHost.replace(/^https?:\/\//i, '') || 'Xtream'
                      : pl.type === 'm3u'
                      ? 'M3U Playlist'
                      : 'TiVi Demo');
                  const subtitle =
                    pl.type === 'xtream'
                      ? `Xtream · ${pl.xtreamUser || '—'}`
                      : pl.type === 'm3u'
                      ? 'M3U / M3U8'
                      : 'Demo';
                  return (
                    <div
                      key={pl.id || title}
                      className={`rounded-2xl px-3 py-2.5 flex items-center gap-2.5 border transition-colors ${
                        isActive
                          ? 'bg-white/14 border-amber-400/50'
                          : 'bg-white/5 border-white/10'
                      }`}
                    >
                      <button
                        onClick={() => switchPlaylist(pl)}
                        disabled={loading}
                        className="flex-1 min-w-0 flex items-center gap-2.5 text-left"
                      >
                        <span
                          className={`w-5 h-5 rounded-full flex items-center justify-center shrink-0 border ${
                            isActive
                              ? 'bg-amber-400 border-amber-400 text-black'
                              : 'border-white/30 text-transparent'
                          }`}
                        >
                          <Check size={12} strokeWidth={3} />
                        </span>
                        <span className="min-w-0 flex-1">
                          <span className="block text-sm font-semibold text-white truncate">{title}</span>
                          <span className="block text-[11px] text-white/55 truncate">
                            {subtitle} {isActive ? '· Aktiv' : ''}
                          </span>
                        </span>
                      </button>
                      <button
                        onClick={() => {
                          setCfg(pl);
                          setStatus(`Bearbeite „${title}“`);
                        }}
                        aria-label="Bearbeiten"
                        className="w-8 h-8 rounded-full bg-white/8 flex items-center justify-center text-white/75 active:bg-white/15 shrink-0"
                      >
                        <Pencil size={14} />
                      </button>
                      {playlists.length > 1 && (
                        <button
                          onClick={() => deletePlaylist(pl.id || 'pl_default')}
                          aria-label="Löschen"
                          className="w-8 h-8 rounded-full bg-white/8 flex items-center justify-center text-red-400 active:bg-white/15 shrink-0"
                        >
                          <Trash2 size={14} />
                        </button>
                      )}
                    </div>
                  );
                })}
              </div>

              <div className="h-px bg-white/10 my-1" />
              <div className="text-xs font-medium text-white/60">
                {playlists.some((p) => p.id === cfg.id) ? 'Ausgewählte Wiedergabeliste bearbeiten' : 'Neue Wiedergabeliste hinzufügen'}
              </div>

              <div className="flex gap-2">
                {(['demo', 'm3u', 'xtream'] as PlaylistType[]).map((t) => (
                  <button key={t} onClick={() => setCfg({ ...cfg, type: t })} className={`chip flex-1 justify-center ${cfg.type === t ? 'pill-active' : ''}`}>
                    {t === 'demo' ? 'Demo' : t === 'm3u' ? 'M3U' : 'Xtream'}
                  </button>
                ))}
              </div>
              <input className="field" placeholder="Playlist-Name" value={cfg.name || ''} onChange={(e) => setCfg({ ...cfg, name: e.target.value })} />
              {cfg.type === 'm3u' && (
                <>
                  <input className="field" inputMode="url" autoCapitalize="none" autoCorrect="off" placeholder="M3U-URL (auch .gz)" value={cfg.m3uUrl} onChange={(e) => setCfg({ ...cfg, m3uUrl: e.target.value })} />
                  <input className="field" inputMode="url" autoCapitalize="none" autoCorrect="off" placeholder="EPG-URL (optional, auch .xml.gz)" value={cfg.epgUrl} onChange={(e) => setCfg({ ...cfg, epgUrl: e.target.value })} />
                </>
              )}
              {cfg.type === 'xtream' && (
                <>
                  <input className="field" inputMode="url" autoCapitalize="none" autoCorrect="off" placeholder="Server (http://host:port)" value={cfg.xtreamHost} onChange={(e) => setCfg({ ...cfg, xtreamHost: e.target.value })} />
                  <input className="field" autoCapitalize="none" autoCorrect="off" placeholder="Benutzername" value={cfg.xtreamUser} onChange={(e) => setCfg({ ...cfg, xtreamUser: e.target.value })} />
                  <input className="field" type="password" placeholder="Passwort" value={cfg.xtreamPass} onChange={(e) => setCfg({ ...cfg, xtreamPass: e.target.value })} />
                  <div className="flex gap-2">
                    {(['m3u8', 'ts'] as const).map((fmt) => (
                      <button
                        key={fmt}
                        onClick={() => setCfg({ ...cfg, xtreamFormat: fmt })}
                        className={`chip flex-1 justify-center text-xs ${(cfg.xtreamFormat || 'm3u8') === fmt ? 'pill-active' : ''}`}
                      >
                        {fmt === 'm3u8' ? 'HLS (.m3u8)' : 'MPEG-TS (.ts)'}
                      </button>
                    ))}
                  </div>
                </>
              )}
              <button onClick={() => loadPlaylist(cfg)} disabled={loading} className="btn-pill pill-active w-full font-semibold">
                {loading ? 'Lädt komplette Playlist …' : 'Speichern & Aktivieren'}
              </button>
              {status && <p className="text-sm text-white/80">{status}</p>}
            </section>

            <section className="glass rounded-3xl p-4 space-y-3">
              <h2 className="font-semibold text-lg">2. Wiedergabe &amp; Erscheinungsbild</h2>
              <button
                onClick={() => setAutoStart((v) => !v)}
                className="w-full flex items-center justify-between gap-3 py-1.5 text-left"
              >
                <span className="text-sm text-white/85">TV-Autostart (letzten Sender sofort starten)</span>
                <span className={`w-11 h-6 rounded-full p-0.5 transition shrink-0 ${autoStart ? 'bg-white' : 'bg-white/20'}`}>
                  <span className={`block w-5 h-5 rounded-full transition ${autoStart ? 'translate-x-5 bg-black' : 'bg-white'}`} />
                </span>
              </button>
              <button
                onClick={() => setAutoNext((v) => !v)}
                className="w-full flex items-center justify-between gap-3 py-1.5 text-left"
              >
                <span className="text-sm text-white/85">Automatisch nächste Episode starten</span>
                <span className={`w-11 h-6 rounded-full p-0.5 transition shrink-0 ${autoNext ? 'bg-white' : 'bg-white/20'}`}>
                  <span className={`block w-5 h-5 rounded-full transition ${autoNext ? 'translate-x-5 bg-black' : 'bg-white'}`} />
                </span>
              </button>
              <button
                onClick={toggleOriginalLogos}
                disabled={logoUpdating}
                className="w-full flex items-center justify-between gap-3 py-1.5 text-left"
              >
                <span className="text-sm text-white/85">Original-Senderlogos verwenden (iptv-org)</span>
                <span className={`w-11 h-6 rounded-full p-0.5 transition shrink-0 ${useOriginalLogos ? 'bg-white' : 'bg-white/20'}`}>
                  <span className={`block w-5 h-5 rounded-full transition ${useOriginalLogos ? 'translate-x-5 bg-black' : 'bg-white'}`} />
                </span>
              </button>
              <div className="flex items-center justify-between gap-2 pt-0.5">
                <button
                  onClick={() => refreshOriginalLogosNow(true)}
                  disabled={logoUpdating}
                  className="chip text-xs flex items-center gap-1.5 py-1.5"
                >
                  <RefreshCw className={`w-3.5 h-3.5 ${logoUpdating ? 'animate-spin' : ''}`} />
                  {logoUpdating ? 'Aktualisiere Sender-Logos …' : 'Sender-Logos jetzt aktualisieren'}
                </button>
              </div>
              {logoStatus && <p className="text-xs text-white/70">{logoStatus}</p>}
              <div className="pt-1 space-y-2">
                <div className="text-sm text-white/85 font-medium">Standard-Player (iOS)</div>
                <div className="grid grid-cols-2 gap-2">
                  <button
                    onClick={() => setDefaultPlayer('ksplayer')}
                    className={`chip text-xs justify-center py-2 ${defaultPlayer === 'ksplayer' ? 'pill-active font-semibold' : ''}`}
                  >
                    MPVKit (Alle Formate)
                  </button>
                  <button
                    onClick={() => setDefaultPlayer('apple')}
                    className={`chip text-xs justify-center py-2 ${defaultPlayer === 'apple' ? 'pill-active font-semibold' : ''}`}
                  >
                    Apple iOS System-Player
                  </button>
                </div>
                <p className="text-[11px] text-white/55">
                  {defaultPlayer === 'apple'
                    ? 'Apple System-Player: Natives PiP & Video-AirPlay (optimal für HLS/.m3u8 & MP4; kein MKV/TS).'
                    : 'MPVKit (libmpv + Metal): Spielt Live-TV (.ts/.m3u8), MKV, AVI, HDR & AC3/DTS, inkl. Glas-Senderliste & Chromecast.'}
                </p>
              </div>
              <div className="flex flex-wrap gap-2 pt-1">
                {MOBILE_THEMES.map((th) => (
                  <button
                    key={th.id}
                    onClick={() => setTheme(th.id)}
                    className={`chip text-xs ${theme === th.id ? 'pill-active font-semibold' : ''}`}
                  >
                    {th.label}
                  </button>
                ))}
              </div>
            </section>

            <section className="glass rounded-3xl p-4 space-y-3">
              <h2 className="font-semibold text-lg">3. Backup, Datenschutz &amp; Speicher</h2>
              <p className="text-xs text-white/60">
                Sichere Playlists, Favoriten, Merkliste, Verlauf und Designs als JSON-Datei (kompatibel mit Windows, macOS &amp; iOS).
              </p>
              <div className="flex flex-wrap gap-2">
                <button
                  onClick={() => {
                    const json = buildBackupPayload();
                    const filename = `tivi-backup-${new Date().toISOString().slice(0, 10)}.json`;
                    const nativeShare = (window as any).webkit?.messageHandlers?.nativeShare;
                    if (nativeShare) {
                      nativeShare.postMessage({ filename, content: json });
                      setBackupStatus('Share-Sheet für Backup geöffnet.');
                      return;
                    }
                    const blob = new Blob([json], { type: 'application/json' });
                    const url = URL.createObjectURL(blob);
                    const a = document.createElement('a');
                    a.href = url;
                    a.download = filename;
                    a.click();
                    URL.revokeObjectURL(url);
                    setBackupStatus('Backup als JSON exportiert.');
                  }}
                  className="chip text-xs font-semibold gap-1.5 pill-active"
                >
                  <Download size={14} /> Backup exportieren
                </button>
                <button
                  onClick={() => backupInputRef.current?.click()}
                  className="chip text-xs font-semibold gap-1.5"
                >
                  <Upload size={14} /> Backup importieren
                </button>
                <input
                  ref={backupInputRef}
                  type="file"
                  accept="application/json,.json"
                  className="hidden"
                  onChange={async (e) => {
                    const file = e.target.files?.[0];
                    if (!file) return;
                    const text = await file.text();
                    const res = restoreBackupPayload(text);
                    if (res.ok) {
                      setBackupStatus(`${res.count} Bereiche wiederhergestellt – lade neu …`);
                      setTimeout(() => location.reload(), 600);
                    } else {
                      setBackupStatus(res.error || 'Import fehlgeschlagen.');
                    }
                    e.target.value = '';
                  }}
                />
              </div>
              {backupStatus && <p className="text-xs text-sky-300">{backupStatus}</p>}
              <div className="flex flex-wrap gap-2 pt-1">
                <button
                  onClick={() => {
                    setWatchHistory(clearWatchHistory());
                    setBackupStatus('Wiedergabeverlauf gelöscht.');
                  }}
                  className="chip text-xs font-semibold"
                >
                  Verlauf löschen
                </button>
                <button
                  onClick={async () => {
                    await clearPlaylistCache();
                    setBackupStatus('IndexedDB-Cache geleert.');
                  }}
                  className="chip text-xs font-semibold"
                >
                  Cache leeren
                </button>
              </div>
            </section>

            {Object.keys(downloads).length > 0 && (
              <section className="glass rounded-3xl p-4 space-y-3">
                <h2 className="font-semibold text-lg flex items-center gap-2">
                  <Download size={18} /> Offline-Downloads ({Object.keys(downloads).length})
                </h2>
                <ul className="space-y-2">
                  {Object.values(downloads).map((dl) => (
                    <li key={dl.id} className="rounded-2xl bg-white/6 border border-white/10 px-3 py-2.5 flex items-center gap-3">
                      <button
                        onClick={() => {
                          if (dl.status === 'completed' && dl.localUrl) {
                            playVod(dl.title, dl.subtitle || dl.genre, dl.localUrl);
                          }
                        }}
                        disabled={dl.status !== 'completed'}
                        className="flex-1 min-w-0 text-left flex items-center gap-2.5 disabled:opacity-60"
                      >
                        <Play size={16} className="shrink-0 text-emerald-400" />
                        <span className="min-w-0 flex-1">
                          <span className="block text-sm font-semibold text-white truncate">{dl.title}</span>
                          <span className="block text-xs text-white/55 truncate">
                            {dl.status === 'completed'
                              ? `Offline bereit · ${(dl.totalBytes / (1024 * 1024)).toFixed(1)} MB`
                              : dl.status === 'downloading'
                              ? `Lädt … ${Math.round((dl.progress || 0) * 100)} %`
                              : `Fehler: ${dl.error || 'Abgebrochen'}`}
                          </span>
                        </span>
                      </button>
                      <button
                        onClick={() => {
                          const nativeDownload = (window as any).webkit?.messageHandlers?.nativeDownload;
                          nativeDownload?.postMessage({
                            action: dl.status === 'downloading' ? 'cancel' : 'delete',
                            id: dl.id
                          });
                        }}
                        aria-label="Download entfernen"
                        className="p-2 text-rose-400 active:scale-95"
                      >
                        <Trash2 size={16} />
                      </button>
                    </li>
                  ))}
                </ul>
              </section>
            )}

            <section className="glass rounded-3xl p-4">
              <h2 className="font-semibold text-lg mb-2">4. Gesten &amp; Bedienung</h2>
              <ul className="text-sm text-white/70 space-y-2">
                <li>👆 Tippen im Player: Steuerung ein/aus (oder Entsperren bei aktivem Lock)</li>
                <li>↔️ Links/Rechts wischen: Sender bzw. Episode wechseln</li>
                <li>📋 Hochwischen oder Listen-Symbol: Glas-Senderliste &amp; Gruppen-Dropdown</li>
                <li>🔒 Schloss, 🌙 Sleep-Timer, 1× Tempo &amp; ⭐ Favoriten direkt im Player</li>
                <li>🎬 MPVKit-Vollbildplayer: Live-TV (.ts/.m3u8), MKV, AVI, MP4, HDR, AC3/DTS, AirPlay &amp; Chromecast</li>
              </ul>
            </section>

            <p className="text-center text-xs text-white/40 py-2 flex items-center justify-center gap-1">
              <Tv size={14} /> TiVi v1.13.1 (Build 233) · Multi-Plattform &amp; MPVKit
            </p>
          </div>
        )}
      </main>

      <nav
        className="fixed inset-x-4 z-20 grid grid-cols-4 rounded-full bg-[#141416]/85 backdrop-blur-2xl border border-white/15 shadow-2xl p-1"
        style={{ bottom: 'max(10px, env(safe-area-inset-bottom))' }}
      >
        {TABS.map((t) => {
          const active = tab === t.id;
          return (
            <button
              key={t.id}
              onClick={() => {
                if (t.id === 'live' && tab === 'live') {
                  setLiveSelectedGroup(null);
                  setLiveMenuOpen(false);
                }
                setTab(t.id);
                setGenre('Alle');
              }}
              className={`min-h-[50px] rounded-full flex flex-col items-center justify-center gap-0.5 text-[10px] font-medium transition-all ${
                active ? 'bg-white/12 text-amber-400' : 'text-white/60'
              }`}
            >
              {t.icon}
              {t.label}
            </button>
          );
        })}
      </nav>

      {catchupChannel && (() => {
        const now = Date.now();
        const maxDays = catchupChannel.tvArchiveDuration || 7;
        const minMs = now - maxDays * 86_400_000;
        const rawList =
          epgMapRef.current[(catchupChannel.tvgId || '').toLowerCase()] ||
          epgMapRef.current[catchupChannel.name.toLowerCase()] ||
          [];
        const pastPrograms = rawList
          .filter((p) => p.endMs < now && p.startMs >= minMs)
          .sort((a, b) => b.startMs - a.startMs)
          .slice(0, 80);
        const fmtTime = (ms: number) => new Date(ms).toLocaleTimeString('de-DE', { hour: '2-digit', minute: '2-digit' });
        const fmtDate = (ms: number) => new Date(ms).toLocaleDateString('de-DE', { weekday: 'short', day: '2-digit', month: '2-digit' });
        return (
          <div
            className="fixed inset-0 z-30 flex flex-col justify-end bg-black/60"
            onClick={() => setCatchupChannel(null)}
          >
            <div
              className="glass-strong rounded-t-[28px] flex flex-col max-h-[78dvh] overflow-hidden"
              style={{ paddingBottom: 'max(14px, env(safe-area-inset-bottom))' }}
              onClick={(e) => e.stopPropagation()}
            >
              <div className="pt-2.5 pb-1 flex justify-center shrink-0">
                <div className="w-10 h-1 rounded-full bg-white/30" />
              </div>
              <div className="flex items-center justify-between gap-3 px-5 py-3 border-b border-white/10 shrink-0">
                <div className="min-w-0">
                  <h3 className="text-base font-bold truncate">Catch-Up · {cleanChannelTitle(catchupChannel.name)}</h3>
                  <p className="text-xs text-white/55">Archiv der letzten {maxDays} Tage</p>
                </div>
                <button
                  onClick={() => setCatchupChannel(null)}
                  aria-label="Schließen"
                  className="btn-round !w-9 !h-9 shrink-0"
                >
                  <X size={18} />
                </button>
              </div>
              <div className="overflow-y-auto overscroll-contain p-4 space-y-2">
                {pastPrograms.length === 0 ? (
                  <p className="text-center text-sm text-white/55 py-8">
                    Keine vergangenen EPG-Sendungen für diesen Sender im Cache gefunden.
                  </p>
                ) : (
                  pastPrograms.map((prog) => (
                    <button
                      key={prog.id}
                      onClick={() => {
                        const url = buildXtreamCatchupUrl(activePlaylist || cfg, catchupChannel.id, prog.startMs, prog.endMs);
                        setCatchupChannel(null);
                        playVod(
                          prog.title,
                          `${cleanChannelTitle(catchupChannel.name)} · ${fmtDate(prog.startMs)} ${fmtTime(prog.startMs)}`,
                          url
                        );
                      }}
                      className="glass rounded-2xl w-full px-4 py-3 text-left flex items-center gap-3 active:bg-white/10"
                    >
                      <RotateCcw size={16} className="text-sky-300 shrink-0" />
                      <div className="min-w-0 flex-1">
                        <div className="text-sm font-semibold text-white truncate">{prog.title}</div>
                        <div className="text-xs text-white/55 mt-0.5">
                          {fmtDate(prog.startMs)} · {fmtTime(prog.startMs)} – {fmtTime(prog.endMs)}
                        </div>
                      </div>
                      <Play size={15} className="text-white/70 shrink-0" />
                    </button>
                  ))
                )}
              </div>
            </div>
          </div>
        );
      })()}

      {detail && (() => {
        const savedProg = watchHistory.itemProgress?.[detail.id] ?? 0;
        const allEps = detail.episodes || [];
        const nextEp =
          detail.type === 'series'
            ? allEps.find((e) => !watchHistory.watchedEpisodes?.[e.id]) || allEps[0]
            : undefined;
        const activeTargetEp = nextEp || detailEpisodes[0] || allEps[0];
        const dlKey = detail.type === 'series' && activeTargetEp ? activeTargetEp.id : detail.id;
        const dlUrl = detail.type === 'series' && activeTargetEp
          ? activeTargetEp.streamUrl || detail.streamUrl || ''
          : detail.streamUrl || '';
        const dlTitle = detail.type === 'series' && activeTargetEp
          ? `${detail.title} S${activeTargetEp.season}E${activeTargetEp.number}`
          : detail.title;
        const dlState = downloads[dlKey];
        const sameSources = findSameMovieSources(detail, vod);
        const castList = parseCastList(detail.cast, detail.director);
        const recommendations = getRecommendedItems(detail, vod, 16);
        const playlistBadge = (activePlaylist?.name || cfg.name || 'TiVi').slice(0, 12);
        const trailerCards: Array<{ title: string; kind: string; url: string; thumb?: string }> = [];
        if (detail.trailerUrl) {
          trailerCards.push({
            title: 'Official Trailer',
            kind: 'Trailer',
            url: detail.trailerUrl,
            thumb: getTrailerThumbnail(detail.trailerUrl, detail.backdropUrl || detail.posterUrl)
          });
        } else {
          const fallbackQuery = `${detail.title}${detail.year && detail.year !== '—' ? ` ${detail.year}` : ''} Trailer`;
          trailerCards.push({
            title: `${detail.title} Trailer`,
            kind: 'YouTube Suche',
            url: `https://www.youtube.com/results?search_query=${encodeURIComponent(fallbackQuery)}`,
            thumb: detail.backdropUrl || detail.posterUrl
          });
        }

        return (
          <div className="fixed inset-0 z-30 bg-[#0a0a0d] overflow-hidden">
            {/* Large fixed banner behind scrollable content */}
            <div className={`fixed inset-x-0 top-0 h-[56vh] pointer-events-none bg-gradient-to-br ${detail.gradient || 'from-slate-800/70 to-[#0a0a0d]'}`}>
              {(detail.backdropUrl || detail.posterUrl) && (
                <img
                  src={detail.backdropUrl || detail.posterUrl}
                  alt=""
                  className="w-full h-full object-cover object-top"
                />
              )}
              <div className="absolute inset-0 bg-gradient-to-b from-black/20 via-black/35 to-[#0a0a0d]" />
            </div>

            {/* Scrollable content layer sliding transparently over fixed banner */}
            <div
              onScroll={(e) => {
                const scrolled = e.currentTarget.scrollTop > 180;
                if (scrolled !== detailScrolled) setDetailScrolled(scrolled);
              }}
              className="relative z-10 h-full overflow-y-auto overscroll-contain"
              style={{ paddingBottom: 'max(32px, env(safe-area-inset-bottom))' }}
            >
              {/* Sticky header bar with title on scroll + floating X button on top right */}
              <div
                className={`sticky top-0 z-30 flex items-center justify-between px-4 pb-2.5 transition-colors duration-200 ${
                  detailScrolled ? 'bg-[#0a0a0d]/75 backdrop-blur-2xl border-b border-white/10' : 'bg-transparent'
                }`}
                style={{ paddingTop: 'max(12px, env(safe-area-inset-top))' }}
              >
                <div className="w-10" />
                <div className={`text-sm font-semibold text-white truncate px-3 transition-opacity duration-200 ${detailScrolled ? 'opacity-100' : 'opacity-0'}`}>
                  {detail.title}
                </div>
                <button
                  aria-label="Schließen"
                  onClick={() => {
                    setSourcesOpen(false);
                    setDetail(null);
                  }}
                  className="w-10 h-10 rounded-full bg-black/45 backdrop-blur-xl border border-white/20 flex items-center justify-center text-white active:scale-95 transition-transform"
                >
                  <X size={20} />
                </button>
              </div>

              {/* Hero overlay spacing + centered title, rating pill, genre */}
              <div className="px-5 pt-[29vh]">
                <div className="text-center space-y-2">
                  <h2 className="text-3xl font-bold tracking-tight text-white drop-shadow-[0_2px_12px_rgba(0,0,0,0.8)]">
                    {detail.title}
                  </h2>
                  {detail.rating && detail.rating !== '—' && (
                    <div className="flex justify-center">
                      <span className="inline-flex items-center gap-1 px-3 py-1 rounded-full bg-white/15 backdrop-blur-xl border border-white/15 text-xs font-semibold text-white">
                        ★ {detail.rating}
                      </span>
                    </div>
                  )}
                  <p className="text-sm text-white/80 font-medium">
                    {[detail.genre, detail.year !== '—' ? detail.year : '', detail.durationOrSeasons !== '—' ? detail.durationOrSeasons : '']
                      .filter(Boolean)
                      .join(' · ')}
                  </p>
                </div>

                {savedProg > 0 && savedProg < 0.95 && (
                  <div className="mt-3 flex items-center gap-2.5">
                    <div className="flex-1 h-1.5 rounded-full bg-white/15 overflow-hidden">
                      <div className="h-full bg-white" style={{ width: `${Math.round(savedProg * 100)}%` }} />
                    </div>
                    <span className="text-xs text-white/70 tabular-nums">{Math.round(savedProg * 100)} %</span>
                  </div>
                )}

                {/* Primary Play Button */}
                <div className="mt-4">
                  {detail.type === 'movie' ? (
                    <button
                      onClick={() => playVod(detail.title, detail.genre, detail.streamUrl ?? '', detail)}
                      className="w-full h-12 rounded-full bg-white/16 hover:bg-white/22 backdrop-blur-xl border border-white/15 flex items-center justify-center gap-2 font-semibold text-white active:scale-[0.98] transition-transform"
                    >
                      <Play size={17} fill="currentColor" />
                      <span>
                        {savedProg > 0.02 && savedProg < 0.94
                          ? `Fortsetzen (${Math.round(savedProg * 100)} %)`
                          : dlState?.status === 'completed'
                          ? 'Offline abspielen'
                          : 'Film abspielen'}
                      </span>
                    </button>
                  ) : (
                    <button
                      onClick={() => {
                        if (activeTargetEp) {
                          playVod(
                            `${detail.title} S${activeTargetEp.season}E${activeTargetEp.number}`,
                            activeTargetEp.title,
                            activeTargetEp.streamUrl || detail.streamUrl || '',
                            detail,
                            activeTargetEp.id,
                            `S${activeTargetEp.season} E${activeTargetEp.number} · ${activeTargetEp.title}`
                          );
                        }
                      }}
                      disabled={!detail.episodes?.length}
                      className="w-full h-12 rounded-full bg-white/16 hover:bg-white/22 backdrop-blur-xl border border-white/15 flex items-center justify-center gap-2 font-semibold text-white active:scale-[0.98] transition-transform disabled:opacity-50"
                    >
                      <Play size={17} fill="currentColor" />
                      <span>
                        {nextEp ? `S${nextEp.season}E${nextEp.number} abspielen` : 'Serie abspielen'}
                      </span>
                    </button>
                  )}
                </div>

                {/* Secondary Action Row: Favorisieren, Download, Andere Quellen */}
                <div className="relative flex items-center gap-2.5 mt-3">
                  <button
                    aria-label="Favorisieren"
                    onClick={() => toggleWatchlist(detail.id)}
                    className={`w-12 h-12 rounded-full backdrop-blur-xl border flex items-center justify-center shrink-0 active:scale-95 transition-transform ${
                      watchlist.has(detail.id)
                        ? 'bg-rose-500/25 border-rose-400/50 text-rose-400'
                        : 'bg-white/12 border-white/15 text-white'
                    }`}
                  >
                    <Heart size={19} fill={watchlist.has(detail.id) ? 'currentColor' : 'none'} />
                  </button>

                  <button
                    aria-label="Offline Download"
                    onClick={() => toggleOfflineDownload(detail, dlUrl, dlKey, dlTitle)}
                    disabled={!dlUrl && dlState?.status !== 'completed' && dlState?.status !== 'downloading'}
                    className={`w-12 h-12 rounded-full backdrop-blur-xl border flex items-center justify-center shrink-0 active:scale-95 transition-transform disabled:opacity-40 ${
                      dlState?.status === 'completed'
                        ? 'bg-emerald-500/25 border-emerald-400/50 text-emerald-300'
                        : dlState?.status === 'downloading'
                        ? 'bg-sky-500/25 border-sky-400/50 text-sky-300'
                        : 'bg-white/12 border-white/15 text-white'
                    }`}
                    title={
                      dlState?.status === 'completed'
                        ? 'Offline gespeichert (Tippen zum Löschen)'
                        : dlState?.status === 'downloading'
                        ? `Lädt ${Math.round((dlState.progress || 0) * 100)} % (Tippen zum Abbrechen)`
                        : 'Für Offline-Nutzung herunterladen'
                    }
                  >
                    {dlState?.status === 'downloading' ? (
                      <span className="text-[11px] font-bold tabular-nums">{Math.round((dlState.progress || 0) * 100)}%</span>
                    ) : dlState?.status === 'completed' ? (
                      <Check size={19} />
                    ) : (
                      <Download size={19} />
                    )}
                  </button>

                  <button
                    onClick={() => setSourcesOpen((v) => !v)}
                    className="flex-1 h-12 rounded-full bg-white/12 backdrop-blur-xl border border-white/15 flex items-center justify-center gap-2 font-semibold text-sm text-white active:scale-[0.98] transition-transform"
                  >
                    <span>Andere Quellen{sameSources.length > 1 ? ` (${sameSources.length})` : ''}</span>
                  </button>

                  {sourcesOpen && (
                    <>
                      <div className="fixed inset-0 z-30" onClick={() => setSourcesOpen(false)} />
                      <div className="absolute left-0 right-12 top-[calc(100%+8px)] z-40 rounded-3xl bg-[#1a1a1f]/92 backdrop-blur-2xl border border-white/15 shadow-2xl max-h-80 overflow-y-auto overscroll-contain divide-y divide-white/10">
                        {sameSources.length > 0 ? (
                          sameSources.map(({ item: src, flag }) => {
                            const isCurrent = src.id === detail.id;
                            return (
                              <button
                                key={src.id}
                                onClick={() => {
                                  setSourcesOpen(false);
                                  openDetail(src);
                                }}
                                className={`w-full px-4 py-3 text-left flex flex-col gap-1 active:bg-white/15 ${
                                  isCurrent ? 'bg-white/10' : ''
                                }`}
                              >
                                <span className="text-sm font-semibold text-white truncate">{src.title}</span>
                                <span className="text-xs text-white/55 truncate">{src.genre}</span>
                                <span className="flex items-center gap-2 mt-0.5">
                                  <span className="px-2 py-0.5 rounded-md bg-white/15 text-[10px] font-bold uppercase tracking-wide text-white/90">
                                    {src.quality && src.quality !== '—' ? src.quality : playlistBadge}
                                  </span>
                                  <span className="text-base leading-none">{flag}</span>
                                  {isCurrent && <span className="text-[11px] text-amber-400 font-medium ml-auto">Aktiv</span>}
                                </span>
                              </button>
                            );
                          })
                        ) : (
                          <div className="px-4 py-4 text-xs text-white/60">
                            Keine weiteren Sprach- oder Qualitätsquellen in der Wiedergabeliste gefunden.
                          </div>
                        )}
                      </div>
                    </>
                  )}
                </div>

                {/* Synopsis */}
                {detail.synopsis && (
                  <p className="text-white/90 text-[15px] mt-5 leading-relaxed">{detail.synopsis}</p>
                )}

                {/* Offline status indicator */}
                {dlState && (
                  <div className="mt-4 rounded-2xl bg-white/8 backdrop-blur-md border border-white/10 px-3.5 py-2.5 flex items-center justify-between gap-3 text-xs">
                    <span className="text-white/85 truncate">
                      {dlState.status === 'completed'
                        ? `Offline verfügbar (${(dlState.totalBytes / (1024 * 1024)).toFixed(1)} MB)`
                        : dlState.status === 'downloading'
                        ? `Wird heruntergeladen … ${Math.round((dlState.progress || 0) * 100)} %`
                        : `Download fehlgeschlagen${dlState.error ? `: ${dlState.error}` : ''}`}
                    </span>
                    <button
                      onClick={() => toggleOfflineDownload(detail, dlUrl, dlKey, dlTitle)}
                      className="text-rose-400 font-semibold shrink-0"
                    >
                      {dlState.status === 'downloading' ? 'Abbrechen' : 'Entfernen'}
                    </button>
                  </div>
                )}

                {/* BESETZUNG */}
                {castList.length > 0 && (
                  <section className="mt-6">
                    <h3 className="text-xs font-semibold uppercase tracking-wider text-white/55 mb-3">Besetzung</h3>
                    <div className="flex gap-4 overflow-x-auto no-scrollbar pb-1">
                      {castList.map((person) => (
                        <div key={`${person.name}-${person.role}`} className="flex items-center gap-3 shrink-0 w-52">
                          <div className="w-14 h-14 rounded-full bg-white/12 border border-white/15 flex items-center justify-center text-sm font-bold text-white/85 shrink-0">
                            {person.initials}
                          </div>
                          <div className="min-w-0">
                            <div className="text-sm font-semibold text-white truncate">{person.name}</div>
                            <div className="text-xs text-white/55 truncate">{person.role}</div>
                          </div>
                        </div>
                      ))}
                    </div>
                  </section>
                )}

                {/* VIDEOS / TRAILER */}
                <section className="mt-6">
                  <h3 className="text-xs font-semibold uppercase tracking-wider text-white/55 mb-3">Videos</h3>
                  <div className="flex gap-3 overflow-x-auto no-scrollbar pb-1">
                    {trailerCards.map((vid) => (
                      <button
                        key={vid.url}
                        onClick={() => openTrailer(vid.url, `${detail.title} · ${vid.title}`)}
                        className="w-64 shrink-0 text-left active:scale-[0.98] transition-transform"
                      >
                        <div className="relative aspect-video rounded-2xl overflow-hidden bg-white/10 border border-white/10">
                          {vid.thumb && (
                            <img src={vid.thumb} alt={vid.title} className="w-full h-full object-cover" />
                          )}
                          <div className="absolute inset-0 bg-black/25 flex items-center justify-center">
                            <div className="w-11 h-11 rounded-full bg-white/25 backdrop-blur-md border border-white/30 flex items-center justify-center text-white">
                              <Play size={18} fill="currentColor" className="ml-0.5" />
                            </div>
                          </div>
                        </div>
                        <div className="mt-2 text-sm font-semibold text-white truncate">{vid.title}</div>
                        <div className="text-xs text-white/55">{vid.kind}</div>
                      </button>
                    ))}
                  </div>
                </section>

                {/* EMPFEHLUNGEN */}
                {recommendations.length > 0 && (
                  <section className="mt-6">
                    <h3 className="text-xs font-semibold uppercase tracking-wider text-white/55 mb-3">Empfehlungen</h3>
                    <div className="flex gap-3 overflow-x-auto no-scrollbar pb-1">
                      {recommendations.map((rec) => (
                        <button
                          key={rec.id}
                          onClick={() => openDetail(rec)}
                          className="w-32 shrink-0 text-left active:scale-95 transition-transform"
                        >
                          <div className={`aspect-[2/3] rounded-2xl overflow-hidden bg-gradient-to-br ${rec.gradient} border border-white/10`}>
                            {rec.posterUrl && (
                              <img src={rec.posterUrl} alt={rec.title} className="w-full h-full object-cover" loading="lazy" />
                            )}
                          </div>
                          <div className="mt-1.5 text-sm font-medium text-white line-clamp-2 leading-snug">{rec.title}</div>
                          {rec.year && rec.year !== '—' && (
                            <div className="text-xs text-white/50">{rec.year}</div>
                          )}
                        </button>
                      ))}
                    </div>
                  </section>
                )}

                {/* EPISODEN (für Serien) */}
                {detail.type === 'series' && (
                  <div className="mt-6 space-y-3">
                    <div className="flex items-center justify-between gap-2">
                      <span className="text-xs font-semibold uppercase tracking-wider text-white/55">
                        Episoden ({detailEpisodes.length})
                      </span>
                      <button
                        onClick={() => setAutoNext((v) => !v)}
                        className={`chip text-xs ${autoNext ? 'pill-active font-semibold' : ''}`}
                      >
                        Auto-Next: {autoNext ? 'An' : 'Aus'}
                      </button>
                    </div>
                    {detailSeasons.length > 1 && (
                      <div className="flex gap-2 overflow-x-auto no-scrollbar">
                        {detailSeasons.map((s) => (
                          <button
                            key={s}
                            onClick={() => setDetailSeason(s)}
                            className={`chip text-xs ${detailSeason === s ? 'pill-active font-semibold' : ''}`}
                          >
                            Staffel {s}
                          </button>
                        ))}
                      </div>
                    )}
                    {loadingEps ? (
                      <p className="text-sm text-white/60 py-4">Lade Episoden …</p>
                    ) : detailEpisodes.length > 0 ? (
                      <ul className="space-y-2">
                        {detailEpisodes.map((e) => {
                          const watched = Boolean(watchHistory.watchedEpisodes?.[e.id]);
                          const epDl = downloads[e.id];
                          return (
                            <li key={e.id} className="glass rounded-2xl flex items-stretch overflow-hidden">
                              <button
                                onClick={() =>
                                  playVod(
                                    `${detail.title} S${e.season}E${e.number}`,
                                    e.title,
                                    e.streamUrl || detail.streamUrl || '',
                                    detail,
                                    e.id,
                                    `S${e.season} E${e.number} · ${e.title}`
                                  )
                                }
                                className="flex-1 min-h-[60px] px-4 py-2.5 flex items-center gap-3 text-left active:bg-white/10 min-w-0"
                              >
                                <Play size={18} className="shrink-0" />
                                <span className="flex-1 min-w-0">
                                  <span className="block font-semibold truncate">
                                    S{e.season}E{e.number} · {e.title}
                                  </span>
                                  <span className="text-xs text-white/60">
                                    {e.duration}
                                    {watched ? ' · Gesehen' : ''}
                                    {epDl?.status === 'completed' ? ' · Offline' : ''}
                                  </span>
                                </span>
                              </button>
                              <button
                                onClick={() =>
                                  toggleOfflineDownload(
                                    detail,
                                    e.streamUrl || detail.streamUrl || '',
                                    e.id,
                                    `${detail.title} S${e.season}E${e.number}`
                                  )
                                }
                                aria-label="Folge herunterladen"
                                className={`w-11 flex items-center justify-center active:bg-white/10 ${
                                  epDl?.status === 'completed'
                                    ? 'text-emerald-400'
                                    : epDl?.status === 'downloading'
                                    ? 'text-sky-400'
                                    : 'text-white/45'
                                }`}
                              >
                                {epDl?.status === 'downloading' ? (
                                  <span className="text-[10px] font-bold">{Math.round((epDl.progress || 0) * 100)}%</span>
                                ) : epDl?.status === 'completed' ? (
                                  <Check size={17} />
                                ) : (
                                  <Download size={17} />
                                )}
                              </button>
                              <button
                                onClick={() => setWatchHistory((prev) => toggleWatchedEpisode(prev, e.id))}
                                aria-label="Gesehen umschalten"
                                className={`w-11 flex items-center justify-center active:bg-white/10 ${
                                  watched ? 'text-emerald-400' : 'text-white/35'
                                }`}
                              >
                                <CheckCircle2 size={20} />
                              </button>
                            </li>
                          );
                        })}
                      </ul>
                    ) : (
                      <p className="text-sm text-white/50 py-4">Keine Episoden gefunden.</p>
                    )}
                  </div>
                )}
              </div>
            </div>
          </div>
        );
      })()}

      {play && (() => {
        const eps = detail?.type === 'series' ? detail.episodes || [] : [];
        const epIdx = play.episodeId ? eps.findIndex((e) => e.id === play.episodeId) : -1;
        const movies = !play.live && (!detail || detail.type === 'movie') ? vod.filter((v) => v.type === 'movie' && v.streamUrl) : [];
        const movIdx = play.itemId && movies.length ? movies.findIndex((m) => m.id === play.itemId) : -1;
        const hasPrev = epIdx > 0 || movIdx > 0;
        const hasNext = (epIdx >= 0 && epIdx + 1 < eps.length) || (movIdx >= 0 && movIdx + 1 < movies.length);

        const stepVod = (delta: number) => {
          if (epIdx >= 0 && detail) {
            const target = eps[epIdx + delta];
            if (target) {
              playVod(
                `${detail.title} S${target.season}E${target.number}`,
                target.title,
                target.streamUrl || detail.streamUrl || '',
                detail,
                target.id,
                `S${target.season} E${target.number} · ${target.title}`
              );
            }
          } else if (movIdx >= 0) {
            const target = movies[movIdx + delta];
            if (target && target.streamUrl) {
              setDetail(target);
              playVod(target.title, target.genre, target.streamUrl, target);
            }
          }
        };

        return (
          <MobilePlayer
            {...play}
            hasPrev={hasPrev}
            hasNext={hasNext}
            groups={groups}
            group={group}
            channels={list}
            active={activeCh}
            favorites={favs}
            onSelectGroup={setGroup}
            onSelectChannel={playChannel}
            onZap={zap}
            onPrevItem={() => stepVod(-1)}
            onNextItem={() => stepVod(1)}
            onToggleFav={toggleFav}
            onProgress={(pct) => {
              if (!play.itemId) return;
              const id = play.itemId;
              const epId = play.episodeId;
              setWatchHistory((prev) => {
                const itemProgress = { ...(prev.itemProgress || {}), [id]: pct };
                const episodeProgress = epId
                  ? { ...(prev.episodeProgress || {}), [epId]: pct }
                  : prev.episodeProgress;
                const recent = prev.recent.map((r) => (r.id === id ? { ...r, progress: pct } : r));
                const next = { ...prev, itemProgress, episodeProgress, recent };
                try {
                  localStorage.setItem('tivi_history_v1', JSON.stringify(next));
                } catch {}
                return next;
              });
            }}
            onEnded={() => {
              const epId = play.episodeId;
              if (epId) {
                setWatchHistory((prev) =>
                  prev.watchedEpisodes?.[epId] ? prev : toggleWatchedEpisode(prev, epId)
                );
                if (autoNext && hasNext) {
                  stepVod(1);
                }
              }
            }}
            onClose={() => setPlay(null)}
          />
        );
      })()}
    </div>
  );
}

