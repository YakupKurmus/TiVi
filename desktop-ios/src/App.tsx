import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  Bell,
  Bookmark,
  Check,
  CheckCircle2,
  Download,
  Film,
  Home,
  Palette,
  Play,
  Plus,
  Radio,
  RefreshCw,
  Search,
  Settings,
  Shield,
  SkipForward,
  Star,
  Tv,
  Upload
} from 'lucide-react';
import { VideoPlayer } from './components/VideoPlayer';
import { VirtualList } from './components/VirtualList';
import { HomeDashboard } from './components/HomeDashboard';
import { clearPlaylistCache, getStorageEstimate, loadPlaylistCache, savePlaylistCache } from './db';
import {
  WatchHistoryState,
  buildBackupPayload,
  clearWatchHistory,
  loadWatchHistory,
  recordWatchEntry,
  restoreBackupPayload,
  toggleWatchedEpisode
} from './history';
import { useSpatialNavigation } from './spatialNav';
import {
  attachEpgToChannels,
  fetchTextMaybeGzip,
  loadXtream,
  loadXtreamSeriesEpisodes,
  parseM3uWithMeta,
  parseXmltv,
  xtreamXmltvUrl
} from './parsers';
import { DEMO_CHANNELS, DEMO_VOD } from './sampleData';
import {
  AppTab,
  Channel,
  ColorThemeId,
  DEFAULT_DESIGN,
  DEFAULT_REMOTE_BINDINGS,
  DesignConfig,
  EpgDesignMode,
  EpgProgram,
  PlayerOverlayDesign,
  PlaylistConfig,
  PlaylistType,
  REMOTE_ACTIONS,
  RemoteBinding,
  RemoteContext,
  VodItem
} from './types';

const LiveIcon = Radio;

interface AppSettings {
  startTab: AppTab;
  autoLoad: boolean;
  rememberChannel: boolean;
  autoStartLastChannel: boolean;
  autoPlayNextEpisode: boolean;
  clock24: boolean;
  compact: boolean;
}
const DEFAULT_SETTINGS: AppSettings = {
  startTab: 'home',
  autoLoad: true,
  rememberChannel: true,
  autoStartLastChannel: false,
  autoPlayNextEpisode: true,
  clock24: true,
  compact: false
};

const EPG_DESIGN_OPTIONS: { id: EpgDesignMode; label: string; desc: string }[] = [
  { id: 'playlist_epg', label: 'Playlist mit EPG', desc: 'Live-Vorschau + voller horizontaler EPG-Zeitplan' },
  { id: 'epg_groups', label: 'Playlist mit EPG & Gruppen', desc: 'Icon-Leiste, Gruppenliste + EPG-Zeitplan' },
  { id: 'epg_groups_settings', label: 'EPG, Gruppen & Einstellungen', desc: 'Volles Seitenmenü, Gruppen + EPG' },
  { id: 'apple_glass', label: 'Apple TV Milchglas (Klassisch)', desc: 'Schwebende Top-Navigationsleiste im tvOS-Design' }
];

const OVERLAY_OPTIONS: { id: PlayerOverlayDesign; label: string; desc: string }[] = [
  { id: 'tivimate_split', label: 'TiviMate Overlay (1× ◀ Sender+EPG, 2× ◀ Gruppen)', desc: 'Transparenter Kanal- & EPG-Plan über Live-TV' },
  { id: 'apple_compact', label: 'Apple TV Glass (Kompakt)', desc: 'Abgerundetes Milchglas-Panel mit Gruppenleiste' }
];

const THEME_OPTIONS: { id: ColorThemeId; label: string; dot: string }[] = [
  { id: 'tivimate_midnight', label: 'TiviMate Midnight Blue', dot: '#4fa8ff' },
  { id: 'apple_obsidian', label: 'Apple TV Obsidian Glass', dot: '#ffffff' },
  { id: 'oled_pure', label: 'OLED Tiefschwarz', dot: '#a1a1aa' },
  { id: 'nordic_slate', label: 'Nordic Slate', dot: '#38d9f5' },
  { id: 'cinema_gold', label: 'Cinema Gold', dot: '#ffc145' }
];

const loadJson = <T extends object>(key: string, fallback: T): T => {
  try {
    const raw = localStorage.getItem(key);
    if (!raw) return fallback;
    const parsed = JSON.parse(raw);
    return parsed && typeof parsed === 'object' && !Array.isArray(parsed) ? { ...fallback, ...parsed } : fallback;
  } catch {
    return fallback;
  }
};

const loadRemoteBindings = (): Record<RemoteContext, RemoteBinding[]> => {
  try {
    const saved = localStorage.getItem('tivi_remote');
    if (!saved) return DEFAULT_REMOTE_BINDINGS;
    const parsed = JSON.parse(saved);
    if (!parsed || typeof parsed !== 'object') return DEFAULT_REMOTE_BINDINGS;
    return {
      Player: Array.isArray(parsed.Player) && parsed.Player.length ? parsed.Player : DEFAULT_REMOTE_BINDINGS.Player,
      'TV-Guide':
        Array.isArray(parsed['TV-Guide']) && parsed['TV-Guide'].length
          ? parsed['TV-Guide']
          : DEFAULT_REMOTE_BINDINGS['TV-Guide'],
      Allgemein:
        Array.isArray(parsed.Allgemein) && parsed.Allgemein.length
          ? parsed.Allgemein
          : DEFAULT_REMOTE_BINDINGS.Allgemein
    };
  } catch {
    return DEFAULT_REMOTE_BINDINGS;
  }
};

const SHORTCUTS: [string, string][] = [
  ['Strg/⌘ + 1 … 5', 'Zwischen Live TV, Filme, Serien, Suche, Einstellungen wechseln'],
  ['Strg/⌘ + K  oder  /', 'Suche öffnen'],
  ['1× ◀ (im Player)', 'Overlay: Senderliste + EPG-Zeitplan & Info-Karte'],
  ['2× ◀ (im Player)', 'Overlay: Gruppenliste + Senderliste'],
  ['Esc', 'Overlay/Detail schließen oder Player verlassen'],
  ['▲ ▼', 'Im Player: Sender wechseln'],
  ['F', 'Favorit setzen'],
  ['P', 'Bild-in-Bild'],
  ['M', 'Einstellungen öffnen']
];

const fmtTime = (ms: number) =>
  new Date(ms).toLocaleTimeString('de-DE', { hour: '2-digit', minute: '2-digit' });

export function App() {
  const [settings, setSettings] = useState<AppSettings>(() => loadJson('tivi_settings', DEFAULT_SETTINGS));
  const [design, setDesign] = useState<DesignConfig>(() => loadJson('tivi_design', DEFAULT_DESIGN));
  const [tab, setTab] = useState<AppTab>(() => loadJson('tivi_settings', DEFAULT_SETTINGS).startTab);
  const searchRef = useRef<HTMLInputElement>(null);
  const [channels, setChannels] = useState<Channel[]>(DEMO_CHANNELS);
  const [epgByChannel, setEpgByChannel] = useState<Record<string, EpgProgram[]>>({});
  const [vodItems, setVodItems] = useState<VodItem[]>(DEMO_VOD);
  const [group, setGroup] = useState<string>('Deutschland');
  const [selectedChannel, setSelectedChannel] = useState<Channel | null>(DEMO_CHANNELS[0]);
  const [playerState, setPlayerState] = useState<{
    open: boolean;
    url: string;
    title: string;
    subtitle: string;
    live?: boolean;
    itemId?: string;
    episodeId?: string;
    startPosition?: number;
  }>({
    open: false,
    url: '',
    title: '',
    subtitle: '',
    live: true
  });
  const [favorites, setFavorites] = useState<Set<string>>(() => {
    try {
      const raw = localStorage.getItem('tivi_favs');
      const parsed = raw ? JSON.parse(raw) : null;
      return Array.isArray(parsed) ? new Set(parsed) : new Set(['ard', 'zdf', 'sport1']);
    } catch {
      return new Set(['ard', 'zdf', 'sport1']);
    }
  });
  const [watchlist, setWatchlist] = useState<Set<string>>(() => {
    try {
      const raw = localStorage.getItem('tivi_watchlist');
      const parsed = raw ? JSON.parse(raw) : null;
      return Array.isArray(parsed) ? new Set(parsed) : new Set();
    } catch {
      return new Set();
    }
  });
  const [vodGenre, setVodGenre] = useState<string>('Alle');
  const [vodDetail, setVodDetail] = useState<VodItem | null>(null);
  const [detailSeason, setDetailSeason] = useState<number>(1);
  const [loadingEps, setLoadingEps] = useState(false);
  const [search, setSearch] = useState<string>('');
  const [watchHistory, setWatchHistory] = useState<WatchHistoryState>(() => loadWatchHistory());
  const [cacheInfo, setCacheInfo] = useState<string>('IndexedDB bereit');
  const didAutoStartRef = useRef(false);
  const prevChannelRef = useRef<Channel | null>(null);
  const backupInputRef = useRef<HTMLInputElement | null>(null);
  const [backupStatus, setBackupStatus] = useState<string>('');
  const [settingsSection, setSettingsSection] = useState<'playlist' | 'playback' | 'design' | 'remote' | 'privacy' | 'about'>('playlist');
  const [remoteContext, setRemoteContext] = useState<RemoteContext>('Player');
  const [remoteBindings, setRemoteBindings] = useState<Record<RemoteContext, RemoteBinding[]>>(loadRemoteBindings);
  const [playlist, setPlaylist] = useState<PlaylistConfig>(() =>
    loadJson<PlaylistConfig>('tivi_playlist', {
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
    })
  );
  const [status, setStatus] = useState<string>('');
  const [loading, setLoading] = useState(false);
  const [showReminder, setShowReminder] = useState(false);
  const [clock, setClock] = useState(() =>
    new Date().toLocaleTimeString('de-DE', {
      hour: '2-digit',
      minute: '2-digit',
      hour12: !loadJson('tivi_settings', DEFAULT_SETTINGS).clock24
    })
  );

  // Dedicated 2D D-Pad Spatial Navigation when fullscreen player is closed
  useSpatialNavigation(!playerState.open, () => {
    if (vodDetail) setVodDetail(null);
    else if (tab !== 'home') setTab('home');
  });

  // Apply selected color theme globally
  useEffect(() => {
    document.documentElement.dataset.theme = design.colorTheme;
    localStorage.setItem('tivi_design', JSON.stringify(design));
  }, [design]);

  useEffect(() => {
    const id = setInterval(() => {
      setClock(
        new Date().toLocaleTimeString('de-DE', {
          hour: '2-digit',
          minute: '2-digit',
          hour12: !settings.clock24
        })
      );
    }, 15000);
    return () => clearInterval(id);
  }, [settings.clock24]);

  useEffect(() => {
    localStorage.setItem('tivi_settings', JSON.stringify(settings));
  }, [settings]);

  useEffect(() => {
    localStorage.setItem('tivi_playlist', JSON.stringify(playlist));
  }, [playlist]);

  const refreshCacheInfo = async (fallbackLabel?: string) => {
    const est = await getStorageEstimate();
    if (est) {
      setCacheInfo(`IndexedDB: ${est.usedMB} MB belegt (frei bis ~${Math.round(est.quotaMB)} MB)`);
    } else if (fallbackLabel) {
      setCacheInfo(fallbackLabel);
    }
  };

  useEffect(() => {
    let cancelled = false;
    (async () => {
      const cached = await loadPlaylistCache();
      let initialChannels = DEMO_CHANNELS;

      if (!cancelled && cached && cached.channels.length > 0 && playlist.type !== 'demo') {
        setChannels(cached.channels);
        if (cached.vod.length) setVodItems(cached.vod);
        setEpgByChannel(cached.epgByChannel);
        initialChannels = cached.channels;
        setStatus(
          `Aus IndexedDB geladen: ${cached.meta.channelCount} Sender` +
            (cached.meta.epgCount ? ` & ${cached.meta.epgCount} EPG-Einträge` : '')
        );
      }

      if (cancelled) return;

      const lastId = settings.rememberChannel || settings.autoStartLastChannel
        ? localStorage.getItem('tivi_last_channel')
        : null;
      const lastCh = lastId ? initialChannels.find((c) => c.id === lastId) : undefined;
      if (lastCh) {
        setGroup(lastCh.group);
        setSelectedChannel(lastCh);
        if (settings.autoStartLastChannel && !didAutoStartRef.current) {
          didAutoStartRef.current = true;
          setPlayerState({
            open: true,
            url: lastCh.streamUrl,
            title: lastCh.name,
            subtitle: lastCh.show ? `${lastCh.show} • ${lastCh.timeRange || 'Live'}` : lastCh.group
          });
        }
      } else if (cached && cached.channels.length > 0 && playlist.type !== 'demo') {
        setGroup(cached.channels[0].group);
        setSelectedChannel(cached.channels[0]);
      } else if (settings.autoStartLastChannel && !didAutoStartRef.current && initialChannels[0]) {
        didAutoStartRef.current = true;
        const first = initialChannels[0];
        setSelectedChannel(first);
        setPlayerState({
          open: true,
          url: first.streamUrl,
          title: first.name,
          subtitle: first.show ? `${first.show} • ${first.timeRange || 'Live'}` : first.group
        });
      }

      refreshCacheInfo();

      if ((settings.autoLoad || playlist.autoSyncOnStart) && playlist.type !== 'demo') {
        handleLoadPlaylist(playlist);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, []);

  useEffect(() => {
    if (playerState.open) return;
    const h = (e: KeyboardEvent) => {
      const el = e.target as HTMLElement | null;
      const typing = !!el && ['INPUT', 'TEXTAREA'].includes(el.tagName);
      const mod = e.ctrlKey || e.metaKey;
      const order: AppTab[] = ['home', 'live', 'movies', 'series', 'search', 'settings'];
      if (mod && /^[1-6]$/.test(e.key)) {
        e.preventDefault();
        setTab(order[Number(e.key) - 1]);
        setVodDetail(null);
      } else if ((mod && e.key.toLowerCase() === 'k') || (!typing && e.key === '/')) {
        e.preventDefault();
        setTab('search');
        setVodDetail(null);
        setTimeout(() => searchRef.current?.focus(), 30);
      } else if (!typing && !mod && e.key.toLowerCase() === 'm') {
        setTab('settings');
      }
    };
    window.addEventListener('keydown', h);
    return () => window.removeEventListener('keydown', h);
  }, [playerState.open]);

  useEffect(() => {
    localStorage.setItem('tivi_favs', JSON.stringify(Array.from(favorites)));
  }, [favorites]);

  useEffect(() => {
    localStorage.setItem('tivi_watchlist', JSON.stringify(Array.from(watchlist)));
  }, [watchlist]);

  useEffect(() => {
    localStorage.setItem('tivi_remote', JSON.stringify(remoteBindings));
  }, [remoteBindings]);

  const groups = useMemo(() => {
    const dynamic = Array.from(new Set(channels.map((c) => c.group)));
    return ['Favoriten', 'Alle Kanäle', ...dynamic];
  }, [channels]);

  const filteredChannels = useMemo(() => {
    if (group === 'Favoriten') return channels.filter((c) => favorites.has(c.id));
    if (group === 'Alle Kanäle' || group === 'Alle Sender') return channels;
    return channels.filter((c) => c.group === group);
  }, [channels, group, favorites]);

  const epgTotalCount = useMemo(
    () => Object.values(epgByChannel).reduce((a, b) => a + b.length, 0),
    [epgByChannel]
  );

  const detailSeasons = useMemo(
    () => Array.from(new Set((vodDetail?.episodes || []).map((e) => e.season))).sort((a, b) => a - b),
    [vodDetail]
  );

  const detailEpisodes = useMemo(
    () =>
      detailSeasons.length > 1
        ? (vodDetail?.episodes || []).filter((e) => e.season === detailSeason)
        : vodDetail?.episodes || [],
    [vodDetail, detailSeasons.length, detailSeason]
  );

  const toggleFav = (id: string) => {
    setFavorites((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  };

  const toggleWatchlist = (id: string) => {
    setWatchlist((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  };

  const openChannel = (ch: Channel) => {
    if (selectedChannel && selectedChannel.id !== ch.id) {
      prevChannelRef.current = selectedChannel;
    }
    setSelectedChannel(ch);
    localStorage.setItem('tivi_last_channel', ch.id);
    setWatchHistory((prev) =>
      recordWatchEntry(prev, {
        id: ch.id,
        kind: 'channel',
        title: ch.name,
        subtitle: ch.show || ch.group,
        genre: ch.group,
        progress: ch.progress ?? 0.5
      })
    );
    setPlayerState({
      open: true,
      url: ch.streamUrl,
      title: ch.name,
      subtitle: ch.show ? `${ch.show} • ${ch.timeRange || 'Live'}` : ch.group
    });
  };

  const jumpToChannelNumber = (num: number) => {
    const match = channels.find((c) => c.number === num) || channels[num - 1];
    if (match) openChannel(match);
  };

  const jumpPreviousChannel = () => {
    if (prevChannelRef.current) {
      openChannel(prevChannelRef.current);
      return;
    }
    const prevEntry = watchHistory.recent.find((r) => r.kind === 'channel' && r.id !== selectedChannel?.id);
    if (prevEntry) {
      const ch = channels.find((c) => c.id === prevEntry.id);
      if (ch) openChannel(ch);
    }
  };

  const recentChannels = useMemo(() => {
    const byId = new Map(channels.map((c) => [c.id, c]));
    return watchHistory.recent
      .filter((r) => r.kind === 'channel')
      .map((r) => byId.get(r.id))
      .filter((c): c is Channel => Boolean(c))
      .slice(0, 8);
  }, [channels, watchHistory.recent]);

  const openVodItem = async (item: VodItem) => {
    setVodDetail(item);
    setDetailSeason(item.episodes?.[0]?.season ?? 1);
    if (item.type === 'series' && (!item.episodes || !item.episodes.length) && playlist.type === 'xtream' && item.id.startsWith('ser_')) {
      setLoadingEps(true);
      try {
        const eps = await loadXtreamSeriesEpisodes(playlist, item.id.slice(4));
        if (eps.length) setDetailSeason(eps[0].season);
        setVodDetail((cur) => (cur?.id === item.id ? { ...cur, episodes: eps } : cur));
      } catch {
        // Ignore episode fetch failure
      } finally {
        setLoadingEps(false);
      }
    }
  };

  const zapChannel = (delta: number) => {
    const list = filteredChannels.length ? filteredChannels : channels;
    if (!list.length) return;
    const idx = Math.max(0, list.findIndex((c) => c.id === selectedChannel?.id));
    const next = list[(idx + delta + list.length) % list.length];
    openChannel(next);
  };

  const handleLoadPlaylist = async (cfg: PlaylistConfig = playlist) => {
    setLoading(true);
    setStatus('Verbinde & lade komplette Playlist…');
    try {
      const syncedAt = Date.now();
      const pickInitialSelection = (list: Channel[]) => {
        const lastId = settings.rememberChannel ? localStorage.getItem('tivi_last_channel') : null;
        const remembered = lastId ? list.find((c) => c.id === lastId) : undefined;
        if (remembered) {
          setGroup(remembered.group);
          setSelectedChannel(remembered);
          return;
        }
        const nextGroup =
          group === 'Favoriten' || group === 'Alle Kanäle' || list.some((c) => c.group === group)
            ? group
            : list[0].group;
        setGroup(nextGroup);
        setSelectedChannel(list.find((c) => c.group === nextGroup) || list[0]);
      };

      if (cfg.type === 'demo') {
        setChannels(DEMO_CHANNELS);
        setVodItems(DEMO_VOD);
        setEpgByChannel({});
        setGroup('Deutschland');
        setSelectedChannel(DEMO_CHANNELS[0]);
        setPlaylist((p) => ({ ...p, lastSyncedAt: syncedAt }));
        await clearPlaylistCache();
        refreshCacheInfo('IndexedDB: Demo-Modus');
        setStatus(`Demo-Inhalte geladen (${DEMO_CHANNELS.length} Sender)`);
      } else if (cfg.type === 'm3u') {
        if (!cfg.m3uUrl.trim()) throw new Error('Bitte gib eine M3U-URL ein');
        const text = await fetchTextMaybeGzip(cfg.m3uUrl.trim());
        const { channels: parsed, detectedEpgUrl } = parseM3uWithMeta(text);
        if (!parsed.length) throw new Error('Keine Sender in der M3U gefunden');

        let loadedChannels = parsed;
        let epgMap: Record<string, EpgProgram[]> = {};
        let epgCount = 0;
        const effectiveEpg = cfg.epgUrl.trim() || detectedEpgUrl || '';
        if (cfg.loadEpg !== false && effectiveEpg) {
          setStatus(`${parsed.length} Sender geladen • Lade kompletten EPG…`);
          try {
            const xml = await fetchTextMaybeGzip(effectiveEpg);
            const keys = new Set<string>();
            parsed.forEach((c) => {
              if (c.tvgId) keys.add(c.tvgId.toLowerCase());
              keys.add(c.name.toLowerCase());
            });
            epgMap = parseXmltv(xml, keys);
            epgCount = Object.values(epgMap).reduce((a, b) => a + b.length, 0);
            setEpgByChannel(epgMap);
            loadedChannels = attachEpgToChannels(parsed, epgMap);
          } catch {
            // Optional EPG may fail due to CORS or unavailable file
          }
        } else {
          setEpgByChannel({});
        }

        setChannels(loadedChannels);
        pickInitialSelection(loadedChannels);
        setPlaylist((p) => ({ ...p, epgUrl: effectiveEpg, lastSyncedAt: syncedAt }));
        await savePlaylistCache({
          playlistKey: cfg.m3uUrl.trim(),
          channels: loadedChannels,
          vod: vodItems,
          epgByChannel: epgMap
        });
        refreshCacheInfo(`IndexedDB: ${loadedChannels.length} Sender gespeichert`);
        setStatus(
          `${loadedChannels.length} Sender komplett geladen & in IndexedDB gespeichert` +
            (epgCount ? ` (${epgCount} EPG-Einträge)` : '')
        );
      } else {
        if (!cfg.xtreamHost.trim() || !cfg.xtreamUser.trim()) {
          throw new Error('Bitte Server-URL, Benutzername und Passwort eingeben');
        }
        const { channels: live, vod, movieCount, seriesCount } = await loadXtream(cfg, setStatus);
        if (!live.length) throw new Error('Keine Live-Sender vom Xtream-Server erhalten');

        let loadedChannels = live;
        let epgMap: Record<string, EpgProgram[]> = {};
        let epgCount = 0;
        const effectiveEpg = cfg.epgUrl.trim() || xtreamXmltvUrl(cfg);
        if (cfg.loadEpg !== false && effectiveEpg) {
          setStatus(`${live.length} Sender, ${movieCount} Filme, ${seriesCount} Serien • Lade EPG…`);
          try {
            const xml = await fetchTextMaybeGzip(effectiveEpg);
            const keys = new Set<string>();
            live.forEach((c) => {
              if (c.tvgId) keys.add(c.tvgId.toLowerCase());
              keys.add(c.name.toLowerCase());
            });
            epgMap = parseXmltv(xml, keys);
            epgCount = Object.values(epgMap).reduce((a, b) => a + b.length, 0);
            setEpgByChannel(epgMap);
            loadedChannels = attachEpgToChannels(live, epgMap);
          } catch {
            // Ignore EPG CORS errors
          }
        } else {
          setEpgByChannel({});
        }

        const nextVod = vod.length ? vod : DEMO_VOD;
        setChannels(loadedChannels);
        setVodItems(nextVod);
        pickInitialSelection(loadedChannels);
        setPlaylist((p) => ({ ...p, lastSyncedAt: syncedAt }));
        await savePlaylistCache({
          playlistKey: `${cfg.xtreamHost.trim()}:${cfg.xtreamUser.trim()}`,
          channels: loadedChannels,
          vod: nextVod,
          epgByChannel: epgMap
        });
        refreshCacheInfo(`IndexedDB: ${loadedChannels.length} Sender gespeichert`);
        setStatus(
          `${loadedChannels.length} Sender, ${movieCount} Filme, ${seriesCount} Serien` +
            (epgCount ? ` & ${epgCount} EPG-Einträge` : '') +
            ' in IndexedDB gespeichert'
        );
      }
    } catch (e: any) {
      setStatus(`Fehler: ${e?.message || 'Verbindung fehlgeschlagen'}`);
    } finally {
      setLoading(false);
    }
  };

  const cycleRemote = (idx: number) => {
    setRemoteBindings((prev) => {
      const list = [...prev[remoteContext]];
      const curIdx = REMOTE_ACTIONS.indexOf(list[idx].action);
      list[idx] = { ...list[idx], action: REMOTE_ACTIONS[(curIdx + 1) % REMOTE_ACTIONS.length] };
      return { ...prev, [remoteContext]: list };
    });
  };

  if (playerState.open) {
    const activeVod =
      playerState.live === false
        ? (vodDetail && vodDetail.id === playerState.itemId ? vodDetail : vodItems.find((v) => v.id === playerState.itemId)) || null
        : null;
    const seriesEps =
      activeVod?.type === 'series' && activeVod.episodes?.length ? activeVod.episodes : [];
    const curEpIdx =
      playerState.episodeId && seriesEps.length > 0
        ? seriesEps.findIndex((e) => e.id === playerState.episodeId)
        : -1;
    const movieQueue =
      playerState.live === false && seriesEps.length === 0
        ? vodItems.filter((v) => v.type === 'movie' && Boolean(v.streamUrl))
        : [];
    const curMovieIdx =
      movieQueue.length > 0 && playerState.itemId
        ? movieQueue.findIndex((m) => m.id === playerState.itemId)
        : -1;

    const hasPrevVod =
      seriesEps.length > 0 ? curEpIdx > 0 : movieQueue.length > 0 ? curMovieIdx > 0 : false;
    const hasNextVod =
      seriesEps.length > 0
        ? curEpIdx >= 0 && curEpIdx + 1 < seriesEps.length
        : movieQueue.length > 0
        ? curMovieIdx >= 0 && curMovieIdx + 1 < movieQueue.length
        : false;

    const stepVodBy = (delta: number) => {
      if (seriesEps.length > 0 && activeVod && curEpIdx >= 0) {
        const targetEp = seriesEps[curEpIdx + delta];
        if (!targetEp?.streamUrl) return;
        setDetailSeason(targetEp.season);
        setWatchHistory((prev) =>
          recordWatchEntry(prev, {
            id: activeVod.id,
            kind: 'series',
            title: activeVod.title,
            subtitle: activeVod.genre,
            genre: activeVod.genre,
            progress: 0.05,
            episodeId: targetEp.id,
            episodeLabel: `S${targetEp.season} E${targetEp.number} · ${targetEp.title}`
          })
        );
        setPlayerState({
          open: true,
          url: targetEp.streamUrl,
          title: activeVod.title,
          subtitle: `S${targetEp.season} E${targetEp.number} • ${targetEp.title}`,
          live: false,
          itemId: activeVod.id,
          episodeId: targetEp.id,
          startPosition: 0
        });
      } else if (movieQueue.length > 0 && curMovieIdx >= 0) {
        const targetMovie = movieQueue[curMovieIdx + delta];
        if (!targetMovie?.streamUrl) return;
        setVodDetail(targetMovie);
        const savedProg = watchHistory.itemProgress?.[targetMovie.id] ?? 0;
        const isResume = savedProg > 0.02 && savedProg < 0.95;
        setWatchHistory((prev) =>
          recordWatchEntry(prev, {
            id: targetMovie.id,
            kind: 'movie',
            title: targetMovie.title,
            subtitle: targetMovie.genre,
            genre: targetMovie.genre,
            progress: isResume ? savedProg : 0.05
          })
        );
        setPlayerState({
          open: true,
          url: targetMovie.streamUrl,
          title: targetMovie.title,
          subtitle: targetMovie.genre,
          live: false,
          itemId: targetMovie.id,
          startPosition: isResume ? savedProg : 0
        });
      }
    };

    return (
      <VideoPlayer
        streamUrl={playerState.url}
        title={playerState.title}
        subtitle={playerState.subtitle}
        groups={groups}
        selectedGroup={group}
        channels={filteredChannels}
        activeChannel={playerState.live === false ? null : selectedChannel}
        recentChannels={recentChannels}
        epgByChannel={epgByChannel}
        overlayDesign={design.playerOverlay}
        favorites={favorites}
        showReminder={showReminder}
        startPosition={playerState.startPosition ?? 0}
        hasPrevVod={hasPrevVod}
        hasNextVod={hasNextVod}
        onPrevVod={() => stepVodBy(-1)}
        onNextVod={() => stepVodBy(1)}
        onProgress={(pct) => {
          if (playerState.live === false && playerState.itemId) {
            const id = playerState.itemId;
            setWatchHistory((prev) => {
              const clamped = Math.max(0, Math.min(1, pct));
              const itemProgress = { ...(prev.itemProgress || {}), [id]: clamped };
              const recent = prev.recent.map((r) => (r.id === id ? { ...r, progress: clamped } : r));
              const next = { ...prev, itemProgress, recent };
              try {
                localStorage.setItem('tivi_history_v1', JSON.stringify(next));
              } catch {}
              return next;
            });
          }
        }}
        onEnded={() => {
          if (playerState.live !== false) return;
          const curEpId = playerState.episodeId;
          if (curEpId) {
            setWatchHistory((prev) => {
              const watchedEpisodes = { ...(prev.watchedEpisodes || {}), [curEpId]: true };
              const next = { ...prev, watchedEpisodes };
              try {
                localStorage.setItem('tivi_history_v1', JSON.stringify(next));
              } catch {}
              return next;
            });
          }
          if (settings.autoPlayNextEpisode && hasNextVod) {
            stepVodBy(1);
            return;
          }
          setPlayerState((p) => ({ ...p, open: false }));
        }}
        onSelectGroup={setGroup}
        onSelectChannel={openChannel}
        onZap={zapChannel}
        onJumpToNumber={jumpToChannelNumber}
        onJumpPreviousChannel={jumpPreviousChannel}
        onToggleFavorite={toggleFav}
        onSyncPlaylist={() => handleLoadPlaylist()}
        onDismissReminder={() => setShowReminder(false)}
        onClose={() => setPlayerState((p) => ({ ...p, open: false }))}
        bindings={remoteBindings.Player}
        onOpenSettings={() => {
          setPlayerState((p) => ({ ...p, open: false }));
          setTab('settings');
        }}
      />
    );
  }

  const activeCh = selectedChannel || filteredChannels[0] || channels[0];

  const tabs: { id: AppTab; label: string; icon: React.ReactNode }[] = [
    { id: 'home', label: 'Start', icon: <Home className="w-3.5 h-3.5" /> },
    { id: 'live', label: 'Live TV', icon: <LiveIcon className="w-3.5 h-3.5" /> },
    { id: 'movies', label: 'Filme', icon: <Film className="w-3.5 h-3.5" /> },
    { id: 'series', label: 'Serien', icon: <Tv className="w-3.5 h-3.5" /> },
    { id: 'search', label: 'Suche', icon: <Search className="w-3.5 h-3.5" /> },
    { id: 'settings', label: 'Einstellungen', icon: <Settings className="w-3.5 h-3.5" /> }
  ];

  // Time slots for IMG_5039 / 5040 / 5041 EPG timeline header
  const nowDate = new Date();
  const baseHalfHour = new Date(nowDate);
  baseHalfHour.setSeconds(0, 0);
  baseHalfHour.setMinutes(baseHalfHour.getMinutes() < 30 ? 0 : 30);
  const timeSlots = Array.from({ length: 5 }, (_, i) => fmtTime(baseHalfHour.getTime() + i * 30 * 60_000));
  const dateHeaderLabel = nowDate.toLocaleString('de-DE', {
    weekday: 'short',
    day: 'numeric',
    month: 'short',
    hour: '2-digit',
    minute: '2-digit'
  });

  const isTiviMateLiveMode = tab === 'live' && !vodDetail && design.epgDesign !== 'apple_glass';
  const showSideGroups = design.epgDesign === 'epg_groups' || design.epgDesign === 'epg_groups_settings';
  const showExpandedMenu = design.epgDesign === 'epg_groups_settings';
  const showIconRail = design.epgDesign === 'epg_groups';

  return (
    <div className="h-full flex flex-col overflow-hidden">
      {/* macOS Electron draggable titlebar clearance for native traffic lights (hidden on Windows/Web/iOS) */}
      <div className="mac-titlebar">
        <span className="text-[11px] font-medium text-white/45 tracking-wide">TiVi</span>
      </div>

      <div
        className={`flex-1 min-h-0 flex flex-col ${
          isTiviMateLiveMode ? 'p-0' : settings.compact ? 'gap-2 text-[13px] safe-pad' : 'gap-4 safe-pad'
        } overflow-hidden`}
      >
        {/* Top Apple TV floating glass pill nav bar (hidden in immersive TiviMate layouts IMG_5039-5041) */}
        {!isTiviMateLiveMode && (
          <header className="flex flex-wrap items-center justify-between gap-3 shrink-0">
            <div className="flex items-center gap-2.5">
              <div className="w-8 h-8 rounded-lg bg-white text-black flex items-center justify-center shadow">
                <Tv className="w-4 h-4" />
              </div>
              <span className="font-semibold text-lg tracking-tight">TiVi</span>
            </div>

            <nav className="glass rounded-full p-1 flex flex-wrap items-center gap-1">
              {tabs.map((t) => (
                <button
                  key={t.id}
                  data-nav-zone="header"
                  onClick={() => {
                    setTab(t.id);
                    setVodDetail(null);
                    setVodGenre('Alle');
                  }}
                  title={`Strg/⌘ + ${tabs.findIndex((x) => x.id === t.id) + 1}`}
                  className={`px-3.5 py-1.5 rounded-full text-xs font-medium flex items-center gap-1.5 transition cursor-pointer ${
                    tab === t.id ? 'pill-active font-semibold' : 'text-white/75 hover:text-white'
                  }`}
                >
                  {t.icon}
                  <span>{t.label}</span>
                </button>
              ))}
            </nav>

            <span className="text-sm font-medium text-white/75 tabular-nums" title="Strg/⌘+K = Suche">
              {clock}
            </span>
          </header>
        )}

        <main className="flex-1 min-h-0 flex flex-col overflow-hidden">
          {vodDetail ? (
            <div className={`glass rounded-3xl p-7 flex-1 flex flex-col justify-between bg-gradient-to-br ${vodDetail.gradient} overflow-y-auto relative`}>
              {vodDetail.posterUrl && (
                <>
                  <img
                    src={vodDetail.posterUrl}
                    alt=""
                    className="absolute inset-0 w-full h-full object-cover opacity-20 pointer-events-none rounded-3xl"
                  />
                  <div className="absolute inset-0 bg-gradient-to-r from-black/85 via-black/60 to-black/35 pointer-events-none rounded-3xl" />
                </>
              )}
              <div className="relative z-10 flex items-center gap-2.5">
                <button
                  onClick={() => setVodDetail(null)}
                  className="px-4 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-xs font-semibold transition cursor-pointer"
                >
                  ← Zurück
                </button>
                <span className="px-2 py-0.5 rounded bg-white/15 text-[11px] font-semibold">
                  {vodDetail.type === 'series' ? 'SERIE' : 'FILM'}
                </span>
                <span className="px-2 py-0.5 rounded bg-white/15 text-[11px] font-semibold">{vodDetail.quality}</span>
              </div>

              <div className="relative z-10 max-w-2xl space-y-3 my-6">
                <h1 className="text-4xl font-bold tracking-tight">{vodDetail.title}</h1>
                <p className="text-sm text-white/75">
                  {vodDetail.year} • {vodDetail.durationOrSeasons} • {vodDetail.genre} • ★ {vodDetail.rating}
                </p>
                {vodDetail.synopsis && (
                  <p className="text-sm text-white/80 leading-relaxed">{vodDetail.synopsis}</p>
                )}
                <div className="flex flex-wrap gap-3 pt-2">
                  {(() => {
                    const allEps = vodDetail.episodes || [];
                    const watchedMap = watchHistory.watchedEpisodes || {};
                    const nextUnwatched = allEps.find((e) => !watchedMap[e.id] && (e.progress || 0) < 0.95);
                    const epToPlay = nextUnwatched || detailEpisodes[0] || allEps[0];
                    const savedProg = watchHistory.itemProgress?.[vodDetail.id] ?? epToPlay?.progress ?? 0;
                    const isResume = savedProg > 0 && savedProg < 0.95;
                    return (
                      <>
                        <button
                          onClick={() => {
                            const url = epToPlay?.streamUrl || vodDetail.streamUrl;
                            if (url) {
                              setWatchHistory((prev) =>
                                recordWatchEntry(prev, {
                                  id: vodDetail.id,
                                  kind: vodDetail.type,
                                  title: vodDetail.title,
                                  subtitle: vodDetail.genre,
                                  genre: vodDetail.genre,
                                  progress: isResume ? savedProg : 0.35,
                                  episodeId: epToPlay?.id,
                                  episodeLabel: epToPlay ? `S${epToPlay.season} E${epToPlay.number} · ${epToPlay.title}` : undefined
                                })
                              );
                              setPlayerState({
                                open: true,
                                url,
                                title: vodDetail.title,
                                subtitle: epToPlay ? `S${epToPlay.season} E${epToPlay.number} • ${epToPlay.title}` : vodDetail.genre,
                                live: false,
                                itemId: vodDetail.id,
                                episodeId: epToPlay?.id,
                                startPosition: isResume ? savedProg : 0
                              });
                            }
                          }}
                          className="px-5 py-2.5 rounded-full bg-white text-black text-sm font-semibold flex items-center gap-1.5 cursor-pointer hover:scale-[1.02] transition"
                        >
                          <Play className="w-4 h-4 fill-black" />
                          {vodDetail.type === 'series' && epToPlay
                            ? isResume
                              ? `Fortsetzen · S${epToPlay.season} E${epToPlay.number}`
                              : `Abspielen · S${epToPlay.season} E${epToPlay.number}`
                            : isResume
                            ? 'Fortsetzen'
                            : 'Abspielen'}
                        </button>
                        {vodDetail.type === 'series' && nextUnwatched && (
                          <button
                            onClick={() => {
                              setDetailSeason(nextUnwatched.season);
                              if (nextUnwatched.streamUrl) {
                                setWatchHistory((prev) =>
                                  recordWatchEntry(prev, {
                                    id: vodDetail.id,
                                    kind: 'series',
                                    title: vodDetail.title,
                                    subtitle: vodDetail.genre,
                                    genre: vodDetail.genre,
                                    progress: 0.05,
                                    episodeId: nextUnwatched.id,
                                    episodeLabel: `S${nextUnwatched.season} E${nextUnwatched.number} · ${nextUnwatched.title}`
                                  })
                                );
                                setPlayerState({
                                  open: true,
                                  url: nextUnwatched.streamUrl,
                                  title: vodDetail.title,
                                  subtitle: `S${nextUnwatched.season} E${nextUnwatched.number} • ${nextUnwatched.title}`,
                                  live: false,
                                  itemId: vodDetail.id,
                                  episodeId: nextUnwatched.id,
                                  startPosition: 0
                                });
                              }
                            }}
                            className="px-4 py-2.5 rounded-full bg-white/15 hover:bg-white/25 text-sm font-semibold flex items-center gap-1.5 cursor-pointer transition"
                          >
                            <SkipForward className="w-4 h-4" /> Nächste Folge
                          </button>
                        )}
                      </>
                    );
                  })()}
                  <button
                    onClick={() => toggleWatchlist(vodDetail.id)}
                    className={`px-5 py-2.5 rounded-full text-sm font-semibold flex items-center gap-1.5 transition cursor-pointer ${
                      watchlist.has(vodDetail.id)
                        ? 'pill-active'
                        : 'bg-white/15 hover:bg-white/25'
                    }`}
                  >
                    {watchlist.has(vodDetail.id) ? <Check className="w-4 h-4" /> : <Plus className="w-4 h-4" />}
                    {watchlist.has(vodDetail.id) ? 'Auf Merkliste' : 'Merkliste'}
                  </button>
                </div>
                {(watchHistory.itemProgress?.[vodDetail.id] || 0) > 0 && (
                  <div className="max-w-sm space-y-1 pt-1">
                    <div className="h-1.5 rounded-full bg-white/20 overflow-hidden">
                      <div
                        className="h-full rounded-full accent-bg"
                        style={{ width: `${Math.round((watchHistory.itemProgress?.[vodDetail.id] || 0) * 100)}%` }}
                      />
                    </div>
                    <div className="text-[11px] text-white/60">
                      Fortschritt: {Math.round((watchHistory.itemProgress?.[vodDetail.id] || 0) * 100)}% angesehen
                    </div>
                  </div>
                )}
              </div>

              {vodDetail.type === 'series' && (
                <div className="relative z-10 space-y-3">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div className="flex flex-wrap items-center gap-2.5">
                      <div className="text-sm font-semibold">
                        Episoden ({detailEpisodes.length})
                      </div>
                      <button
                        onClick={() => setSettings((s) => ({ ...s, autoPlayNextEpisode: !s.autoPlayNextEpisode }))}
                        className={`px-3 py-1 rounded-full text-[11px] font-semibold cursor-pointer transition ${
                          settings.autoPlayNextEpisode
                            ? 'bg-emerald-500/25 text-emerald-200 border border-emerald-400/40'
                            : 'bg-white/10 text-white/65 border border-white/15'
                        }`}
                      >
                        Auto-Next: {settings.autoPlayNextEpisode ? 'An' : 'Aus'}
                      </button>
                    </div>
                    {detailSeasons.length > 1 && (
                      <div className="flex flex-wrap gap-1.5">
                        {detailSeasons.map((s) => (
                          <button
                            key={s}
                            onClick={() => setDetailSeason(s)}
                            className={`px-3 py-1 rounded-full text-xs font-medium cursor-pointer transition ${
                              detailSeason === s ? 'pill-active font-semibold' : 'bg-white/15 hover:bg-white/25 text-white/80'
                            }`}
                          >
                            Staffel {s}
                          </button>
                        ))}
                      </div>
                    )}
                  </div>
                  {loadingEps ? (
                    <div className="text-xs text-white/65 py-4">Lade Episoden …</div>
                  ) : detailEpisodes.length > 0 ? (
                    <div className="grid grid-cols-1 sm:grid-cols-2 md:grid-cols-4 gap-3">
                      {detailEpisodes.map((ep) => {
                        const isWatched = Boolean(watchHistory.watchedEpisodes?.[ep.id]);
                        const epProg = isWatched ? 1 : ep.progress || 0;
                        return (
                          <div
                            key={ep.id}
                            className="glass rounded-2xl overflow-hidden tv-tile transition flex flex-col"
                          >
                            <button
                              onClick={() => {
                                setWatchHistory((prev) =>
                                  recordWatchEntry(prev, {
                                    id: vodDetail.id,
                                    kind: 'series',
                                    title: vodDetail.title,
                                    subtitle: vodDetail.genre,
                                    genre: vodDetail.genre,
                                    progress: ep.progress > 0 && ep.progress < 0.95 ? ep.progress : 0.05,
                                    episodeId: ep.id,
                                    episodeLabel: `S${ep.season} E${ep.number} · ${ep.title}`
                                  })
                                );
                                setPlayerState({
                                  open: true,
                                  url: ep.streamUrl,
                                  title: vodDetail.title,
                                  subtitle: `S${ep.season} E${ep.number} • ${ep.title}`,
                                  live: false,
                                  itemId: vodDetail.id,
                                  episodeId: ep.id,
                                  startPosition: ep.progress > 0.02 && ep.progress < 0.94 ? ep.progress : 0
                                });
                              }}
                              className={`relative aspect-video w-full bg-gradient-to-br ${vodDetail.gradient} flex items-end p-2.5 text-left cursor-pointer`}
                            >
                              {vodDetail.posterUrl && (
                                <img
                                  src={vodDetail.posterUrl}
                                  alt=""
                                  className="absolute inset-0 w-full h-full object-cover opacity-55"
                                  loading="lazy"
                                />
                              )}
                              <div className="absolute inset-0 bg-gradient-to-t from-black/80 via-black/20 to-transparent" />
                              <div className="relative z-10 w-full flex items-center justify-between text-[11px]">
                                <span className="px-2 py-0.5 rounded bg-black/60 font-semibold">
                                  S{ep.season} E{ep.number}
                                </span>
                                <span className="text-white/80 font-medium">{ep.duration}</span>
                              </div>
                              {epProg > 0 && (
                                <div className="absolute bottom-0 left-0 right-0 h-1 bg-white/25">
                                  <div
                                    className={`h-full ${isWatched ? 'bg-emerald-400' : 'accent-bg'}`}
                                    style={{ width: `${Math.round(epProg * 100)}%` }}
                                  />
                                </div>
                              )}
                            </button>
                            <div className="p-3 flex items-center justify-between gap-2">
                              <div className="text-xs font-semibold truncate">{ep.title}</div>
                              <button
                                onClick={() => setWatchHistory((prev) => toggleWatchedEpisode(prev, ep.id))}
                                className={`shrink-0 p-1 rounded-full transition cursor-pointer ${
                                  isWatched
                                    ? 'text-emerald-300 bg-emerald-500/20'
                                    : 'text-white/45 hover:text-white hover:bg-white/15'
                                }`}
                                title={isWatched ? 'Als ungesehen markieren' : 'Als gesehen markieren'}
                                aria-label="Gesehen umschalten"
                              >
                                <CheckCircle2 className="w-4 h-4" />
                              </button>
                            </div>
                          </div>
                        );
                      })}
                    </div>
                  ) : (
                    <div className="text-xs text-white/55 py-2">Keine Episoden gefunden.</div>
                  )}
                </div>
              )}
            </div>
          ) : tab === 'home' ? (
            <HomeDashboard
              channels={channels}
              vodItems={vodItems}
              favorites={favorites}
              watchlist={watchlist}
              history={watchHistory}
              onPlayChannel={openChannel}
              onOpenVod={openVodItem}
              onToggleWatchlist={toggleWatchlist}
              onToggleFavorite={toggleFav}
              onGoToTab={(t) => {
                setTab(t);
                setVodDetail(null);
                setVodGenre('Alle');
              }}
            />
          ) : isTiviMateLiveMode ? (
          /* === IMG_5039 (playlist_epg), IMG_5040 (epg_groups), IMG_5041 (epg_groups_settings) === */
          <div className="flex-1 flex min-h-0 overflow-hidden">
            {/* Far-left Icon Rail (IMG_5040) OR Full Menu Sidebar (IMG_5041) */}
            {(showIconRail || showExpandedMenu) && (
              <aside
                className={`${
                  showExpandedMenu ? 'w-[195px] px-3' : 'w-[58px] px-2 items-center'
                } shrink-0 bg-black/35 border-r border-white/10 py-4 flex flex-col justify-between`}
              >
                <div className={`font-extrabold tracking-tight ${showExpandedMenu ? 'text-2xl px-2' : 'text-lg'}`}>
                  <span className="accent-text">{showExpandedMenu ? 'Ti' : 'tv'}</span>
                  {showExpandedMenu && <span className="font-light">Vi</span>}
                </div>

                <div className="flex flex-col gap-1.5 w-full">
                  {([
                    ['home', 'Start', <Home className="w-4 h-4" />],
                    ['search', 'Suchen', <Search className="w-4 h-4" />],
                    ['live', 'TV', <Tv className="w-4 h-4" />],
                    ['movies', 'Filme', <Film className="w-4 h-4" />],
                    ['series', 'Serien', <LiveIcon className="w-4 h-4" />]
                  ] as [AppTab, string, React.ReactNode][]).map(([id, label, icon]) => (
                    <button
                      key={id}
                      onClick={() => setTab(id)}
                      title={label}
                      className={`rounded-xl py-2.5 flex items-center gap-3 transition cursor-pointer ${
                        showExpandedMenu ? 'px-3 w-full' : 'justify-center w-10 h-10 mx-auto'
                      } ${tab === id ? 'pill-active font-semibold' : 'text-white/75 hover:bg-white/10'}`}
                    >
                      {icon}
                      {showExpandedMenu && <span className="text-sm truncate">{label}</span>}
                    </button>
                  ))}
                  <button
                    onClick={() => setGroup('Favoriten')}
                    title="Meine Liste"
                    className={`rounded-xl py-2.5 flex items-center gap-3 transition cursor-pointer ${
                      showExpandedMenu ? 'px-3 w-full' : 'justify-center w-10 h-10 mx-auto'
                    } ${group === 'Favoriten' ? 'bg-white/15 text-white' : 'text-white/75 hover:bg-white/10'}`}
                  >
                    <Bookmark className="w-4 h-4" />
                    {showExpandedMenu && <span className="text-sm truncate">Meine Liste</span>}
                  </button>
                </div>

                <button
                  onClick={() => setTab('settings')}
                  title="Einstellungen"
                  className={`rounded-xl py-2.5 flex items-center gap-3 text-white/80 hover:bg-white/10 transition cursor-pointer ${
                    showExpandedMenu ? 'px-3 w-full' : 'justify-center w-10 h-10 mx-auto'
                  }`}
                >
                  <Settings className="w-4 h-4" />
                  {showExpandedMenu && <span className="text-sm truncate">Einstellungen</span>}
                </button>
              </aside>
            )}

            {/* Groups Column (IMG_5040 & IMG_5041) */}
            {showSideGroups && (
              <aside className="w-[215px] shrink-0 bg-black/25 border-r border-white/10 p-2.5 flex flex-col gap-1 overflow-y-auto">
                {groups.map((g) => (
                  <button
                    key={g}
                    onClick={() => setGroup(g)}
                    className={`text-left px-3 py-2 rounded-lg text-xs font-medium truncate shrink-0 transition cursor-pointer ${
                      group === g ? 'pill-active font-semibold' : 'text-white/80 hover:bg-white/10'
                    }`}
                  >
                    {g}
                  </button>
                ))}
              </aside>
            )}

            {/* Right Area: Preview + Program Details + Horizontal EPG Timeline (IMG_5039–5041) */}
            <div className="flex-1 min-w-0 flex flex-col p-4 gap-3 overflow-hidden">
              <div className="flex gap-4 h-[180px] shrink-0">
                {/* 16:9 Live Preview Card */}
                <button
                  onClick={() => activeCh && openChannel(activeCh)}
                  className="aspect-video h-full rounded-xl border border-white/20 bg-gradient-to-br from-slate-800/80 to-black flex flex-col justify-between p-3 text-left hover:border-white transition cursor-pointer shrink-0 relative overflow-hidden"
                >
                  <div className="flex items-center gap-1.5 text-[10px] font-bold bg-black/60 self-start px-2 py-0.5 rounded">
                    <span className="w-1.5 h-1.5 rounded-full bg-red-500" />
                    LIVE
                  </div>
                  <div className="self-center flex flex-col items-center gap-1.5">
                    {activeCh?.logoUrl ? (
                      <img src={activeCh.logoUrl} alt="" className="w-12 h-12 object-contain" />
                    ) : (
                      <div className="w-11 h-11 rounded-full bg-white/90 text-black flex items-center justify-center">
                        <Play className="w-5 h-5 fill-black ml-0.5" />
                      </div>
                    )}
                  </div>
                  <div className="text-xs font-semibold truncate w-full">{activeCh?.name}</div>
                </button>

                {/* Program Details + Quick Design Switcher */}
                <div className="flex-1 min-w-0 flex flex-col justify-between">
                  <div>
                    <div className="flex items-start justify-between gap-2">
                      <h2 className="text-2xl font-semibold truncate">{activeCh?.show || activeCh?.name}</h2>
                      <div className="flex items-center gap-2 shrink-0">
                        <span className="text-xs text-white/65">{activeCh?.group || group}</span>
                        {activeCh && (
                          <button onClick={() => toggleFav(activeCh.id)} className="cursor-pointer" title="Favorit">
                            <Star
                              className={`w-4 h-4 ${
                                favorites.has(activeCh.id) ? 'fill-yellow-400 text-yellow-400' : 'text-white/40'
                              }`}
                            />
                          </button>
                        )}
                      </div>
                    </div>
                    <div className="flex items-center gap-3 text-xs text-white/70 mt-1">
                      <span>{activeCh?.timeRange || 'Live'}</span>
                      <div className="w-20 h-1 rounded-full bg-white/20 overflow-hidden">
                        <div
                          className="h-full bg-white"
                          style={{ width: `${Math.round((activeCh?.progress ?? 0.45) * 100)}%` }}
                        />
                      </div>
                    </div>
                    <p className="text-xs text-white/65 mt-2 line-clamp-3">
                      Klicke auf einen Sender oder drücke Enter für Vollbild. Im Vollbild öffnet 1× ◀ die Sender+EPG-Liste und 2× ◀ die Gruppenliste.
                    </p>
                  </div>

                  {/* Quick layout toggle pills */}
                  <div className="flex flex-wrap items-center gap-1.5">
                    {([
                      ['playlist_epg', 'EPG'],
                      ['epg_groups', 'EPG + Gruppen'],
                      ['epg_groups_settings', 'EPG + Gruppen + Menü']
                    ] as [EpgDesignMode, string][]).map(([m, lbl]) => (
                      <button
                        key={m}
                        onClick={() => setDesign((d) => ({ ...d, epgDesign: m }))}
                        className={`px-2.5 py-1 rounded-lg text-[11px] font-medium cursor-pointer transition ${
                          design.epgDesign === m ? 'pill-active' : 'bg-white/10 text-white/70 hover:bg-white/20'
                        }`}
                      >
                        {lbl}
                      </button>
                    ))}
                    <button
                      onClick={() => setTab('settings')}
                      className="px-2.5 py-1 rounded-lg text-[11px] font-medium bg-white/10 text-white/75 hover:bg-white/20 cursor-pointer flex items-center gap-1"
                    >
                      <Settings className="w-3 h-3" /> Optionen
                    </button>
                  </div>
                </div>
              </div>

              {/* Timeline Header */}
              <div className="flex items-center text-xs text-white/75 border-b border-white/10 pb-1.5 shrink-0">
                <div className="w-[235px] shrink-0 font-medium text-white">{dateHeaderLabel}</div>
                <div className="flex-1 grid grid-cols-5">
                  {timeSlots.map((slot) => (
                    <span key={slot} className="tabular-nums">
                      {slot}
                    </span>
                  ))}
                </div>
              </div>

              {/* Channel + Horizontal EPG Grid (Virtualized via TanStack Virtual for 50,000+ channels) */}
              <VirtualList
                items={filteredChannels}
                estimateSize={48}
                gap={4}
                className="flex-1 pr-1 min-h-0"
                getItemKey={(ch) => ch.id}
                empty={
                  <div className="py-12 text-center space-y-2.5">
                    <p className="text-sm text-white/60">Keine Sender in „{group}“.</p>
                    <button
                      onClick={() => setGroup('Alle Kanäle')}
                      className="px-4 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-xs font-semibold transition cursor-pointer"
                    >
                      Alle Kanäle anzeigen
                    </button>
                  </div>
                }
                renderItem={(ch) => {
                  const isActive = ch.id === activeCh?.id;
                  const progs =
                    (ch.tvgId && epgByChannel[ch.tvgId.toLowerCase()]) ||
                    epgByChannel[ch.name.toLowerCase()] ||
                    [];
                  const shownProgs = progs.filter((p) => p.endMs >= Date.now() - 15 * 60_000).slice(0, 5);
                  return (
                    <div className="flex items-center gap-2 h-full">
                      <button
                        data-nav-zone="channels"
                        data-nav-initial={isActive ? 'true' : undefined}
                        onClick={() => setSelectedChannel(ch)}
                        onDoubleClick={() => openChannel(ch)}
                        className="w-[230px] shrink-0 h-full px-2 rounded-lg flex items-center gap-2 text-left hover:bg-white/10 transition cursor-pointer"
                      >
                        <span className={`text-xs w-7 tabular-nums ${isActive ? 'accent-text font-semibold' : 'text-white/55'}`}>
                          {ch.number}
                        </span>
                        <div className="w-8 h-8 rounded bg-white/10 shrink-0 flex items-center justify-center overflow-hidden">
                          {ch.logoUrl ? (
                            <img src={ch.logoUrl} alt="" className="w-7 h-7 object-contain" loading="lazy" />
                          ) : (
                            <Tv className="w-3.5 h-3.5 opacity-60" />
                          )}
                        </div>
                        <span className={`text-xs font-semibold truncate flex-1 ${isActive ? 'accent-text' : ''}`}>
                          {ch.name}
                        </span>
                        {isActive && <Play className="w-3 h-3 fill-current accent-text shrink-0" />}
                      </button>

                      <div className="flex-1 flex gap-1.5 h-full overflow-x-auto no-scrollbar">
                        {shownProgs.length > 0 ? (
                          shownProgs.map((p, idx) => (
                            <button
                              key={p.id}
                              data-nav-zone="epg"
                              onClick={() => openChannel(ch)}
                              className={`min-w-[180px] flex-1 h-full px-3 rounded-lg text-left border border-white/10 truncate text-xs transition cursor-pointer ${
                                isActive && idx === 0
                                  ? 'pill-active font-semibold'
                                  : 'bg-white/[0.08] hover:bg-white/20 text-white/90'
                              }`}
                            >
                              {p.title}
                            </button>
                          ))
                        ) : (
                          <>
                            <button
                              data-nav-zone="epg"
                              onClick={() => openChannel(ch)}
                              className={`flex-[2] h-full px-3 rounded-lg text-left border border-white/10 truncate text-xs transition cursor-pointer ${
                                isActive ? 'pill-active font-semibold' : 'bg-white/[0.08] hover:bg-white/20 text-white/85'
                              }`}
                            >
                              {ch.show || 'Keine Information'}
                            </button>
                            {ch.nextShow && (
                              <div className="flex-1 h-full px-3 rounded-lg bg-white/[0.05] border border-white/10 flex items-center text-xs text-white/65 truncate">
                                {ch.nextShow}
                              </div>
                            )}
                          </>
                        )}
                      </div>
                    </div>
                  );
                }}
              />
            </div>
          </div>
        ) : tab === 'live' ? (
          /* === Classic Apple TV Milchglas Live TV Layout === */
          <div className="grid grid-cols-1 md:grid-cols-[210px_1fr] gap-4 flex-1 min-h-0">
            <aside className="glass rounded-3xl p-3 flex md:flex-col gap-1 overflow-auto">
              {groups.map((g) => (
                <button
                  key={g}
                  data-nav-zone="groups"
                  onClick={() => setGroup(g)}
                  className={`text-left px-3.5 py-2.5 rounded-2xl text-sm font-medium shrink-0 transition cursor-pointer ${
                    group === g ? 'pill-active' : 'text-white/75 tv-tile'
                  }`}
                >
                  {g}
                </button>
              ))}
            </aside>

            <div className="flex flex-col gap-4 min-h-0 min-w-0">
              <div className="grid grid-cols-1 lg:grid-cols-2 gap-4 shrink-0">
                <button
                  onClick={() => activeCh && openChannel(activeCh)}
                  className="rounded-3xl p-5 min-h-[168px] border border-white/20 bg-gradient-to-br from-[#192836] to-[#0d1219] flex flex-col justify-between text-left hover:border-white transition cursor-pointer"
                >
                  <div className="flex items-center gap-2 text-[11px] font-semibold">
                    <span className="w-2 h-2 rounded-full bg-red-500" />
                    <span>LIVE VORSCHAU</span>
                    {activeCh && <span className="px-1.5 py-0.5 rounded bg-white/15">{activeCh.badge}</span>}
                  </div>
                  <div className="self-center w-12 h-12 rounded-full bg-white/90 text-black flex items-center justify-center shadow-lg">
                    <Play className="w-6 h-6 fill-black ml-0.5" />
                  </div>
                  <div>
                    <div className="text-lg font-semibold">{activeCh?.name}</div>
                    <div className="text-xs text-white/70">{activeCh?.show || activeCh?.group}</div>
                  </div>
                </button>

                <div className="glass rounded-3xl p-5 flex flex-col justify-between">
                  <div>
                    <div className="text-[11px] font-semibold text-white/50">JETZT LÄUFT</div>
                    <div className="text-xl font-semibold mt-0.5">{activeCh?.show || activeCh?.name}</div>
                    <div className="text-xs text-white/70 mt-0.5">{activeCh?.timeRange}</div>
                    <div className="w-full h-1 rounded-full bg-white/20 mt-3 overflow-hidden">
                      <div className="h-full bg-white" style={{ width: `${Math.round((activeCh?.progress || 0.4) * 100)}%` }} />
                    </div>
                  </div>
                  <div className="flex gap-2 mt-4">
                    <button
                      onClick={() => activeCh && openChannel(activeCh)}
                      className="px-4 py-1.5 rounded-full bg-white text-black text-xs font-semibold flex items-center gap-1 cursor-pointer"
                    >
                      <Play className="w-3.5 h-3.5 fill-black" /> Vollbild
                    </button>
                    {activeCh && (
                      <button
                        onClick={() => toggleFav(activeCh.id)}
                        className="px-4 py-1.5 rounded-full bg-white/15 hover:bg-white/25 text-xs font-semibold flex items-center gap-1 cursor-pointer"
                      >
                        <Star className={`w-3.5 h-3.5 ${favorites.has(activeCh.id) ? 'fill-yellow-400 text-yellow-400' : ''}`} />
                        {favorites.has(activeCh.id) ? 'Favorit' : 'Merken'}
                      </button>
                    )}
                  </div>
                </div>
              </div>

              <div className="glass rounded-3xl p-3 flex-1 min-h-0 flex flex-col">
                <VirtualList
                  items={filteredChannels}
                  estimateSize={56}
                  gap={8}
                  className="flex-1 min-h-0 pr-1"
                  getItemKey={(ch) => ch.id}
                  empty={
                    <div className="py-12 text-center space-y-2.5">
                      <p className="text-sm text-white/60">Keine Sender in „{group}“.</p>
                      <button
                        onClick={() => setGroup('Alle Kanäle')}
                        className="px-4 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-xs font-semibold transition cursor-pointer"
                      >
                        Alle Kanäle anzeigen
                      </button>
                    </div>
                  }
                  renderItem={(ch) => (
                    <div className="flex items-center gap-2 h-full">
                      <button
                        data-nav-zone="channels"
                        onClick={() => setSelectedChannel(ch)}
                        className="w-[195px] h-full shrink-0 text-left px-3 rounded-2xl bg-white/10 border border-white/15 flex items-center gap-2 tv-tile transition cursor-pointer"
                      >
                        <span className="text-xs opacity-60 w-7 tabular-nums">{ch.number}</span>
                        <span className="text-xs font-semibold truncate flex-1">{ch.name}</span>
                        {favorites.has(ch.id) && <Star className="w-3 h-3 fill-yellow-400 text-yellow-400 shrink-0" />}
                      </button>
                      <button
                        data-nav-zone="epg"
                        onClick={() => openChannel(ch)}
                        className={`flex-1 h-full text-left px-4 rounded-2xl transition cursor-pointer flex flex-col justify-center ${
                          ch.id === activeCh?.id ? 'pill-active' : 'bg-white/10 border border-white/10 tv-tile'
                        }`}
                      >
                        <div className="text-xs font-semibold truncate">{ch.show || ch.name}</div>
                        <div className="text-[11px] opacity-65">{ch.timeRange || 'Live'}</div>
                      </button>
                    </div>
                  )}
                />
              </div>
            </div>
          </div>
        ) : tab === 'movies' || tab === 'series' ? (
          <VodView
            type={tab === 'movies' ? 'movie' : 'series'}
            items={vodItems}
            genre={vodGenre}
            watchlist={watchlist}
            progressMap={watchHistory.itemProgress}
            onGenre={setVodGenre}
            onOpen={openVodItem}
            onToggleWatchlist={toggleWatchlist}
          />
        ) : tab === 'search' ? (
          <div className="space-y-5 flex-1 overflow-y-auto pr-1 pb-4">
            <input
              ref={searchRef}
              autoFocus
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Sender, Filme oder Serien suchen…"
              className="w-full max-w-xl px-4 py-2.5 rounded-2xl glass text-sm outline-none focus:border-white sticky top-0 z-10"
            />
            {!search.trim() ? (
              <div className="space-y-3">
                <h3 className="text-sm font-semibold text-white/80">Entdecken</h3>
                <div className="grid grid-cols-2 sm:grid-cols-4 gap-3.5">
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
                      onClick={() => setSearch(qVal)}
                      className="poster-card h-28 rounded-2xl p-4 flex items-end text-left font-bold text-base text-white border border-white/15 cursor-pointer"
                      style={{ background: bg }}
                    >
                      {label}
                    </button>
                  ))}
                </div>
              </div>
            ) : (
              <>
                <div>
                  <h3 className="text-sm font-semibold mb-2 text-white/80">Live-Sender</h3>
                  <div className="flex flex-wrap gap-2.5">
                    {channels
                      .filter(
                        (c) =>
                          c.name.toLowerCase().includes(search.toLowerCase()) ||
                          c.group.toLowerCase().includes(search.toLowerCase()) ||
                          (c.show || '').toLowerCase().includes(search.toLowerCase())
                      )
                      .slice(0, 60)
                      .map((c) => (
                        <button
                          key={c.id}
                          onClick={() => openChannel(c)}
                          className="glass rounded-2xl px-4 py-3 text-left tv-tile transition cursor-pointer"
                        >
                          <div className="text-sm font-semibold">{c.name}</div>
                          <div className="text-xs opacity-65">
                            {c.group} • {c.badge}
                          </div>
                        </button>
                      ))}
                  </div>
                </div>
                <div>
                  <h3 className="text-sm font-semibold mb-2 text-white/80">Filme &amp; Serien</h3>
                  <div className="grid grid-cols-2 sm:grid-cols-4 md:grid-cols-5 gap-4">
                    {vodItems
                      .filter(
                        (v) =>
                          v.title.toLowerCase().includes(search.toLowerCase()) ||
                          v.genre.toLowerCase().includes(search.toLowerCase()) ||
                          v.quality.toLowerCase().includes(search.toLowerCase())
                      )
                      .slice(0, 60)
                      .map((v) => (
                        <button
                          key={v.id}
                          onClick={() => openVodItem(v)}
                          className={`poster-card rounded-2xl p-4 aspect-[2/3] border border-white/15 bg-gradient-to-b ${v.gradient} flex flex-col justify-between text-left cursor-pointer relative overflow-hidden`}
                        >
                          {v.posterUrl && (
                            <img src={v.posterUrl} alt="" className="absolute inset-0 w-full h-full object-cover opacity-80" loading="lazy" />
                          )}
                          <span className="relative text-[10px] px-2 py-0.5 rounded bg-black/55 font-semibold self-start">
                            {v.quality}
                          </span>
                          <div className="relative text-sm font-bold uppercase drop-shadow">{v.title}</div>
                        </button>
                      ))}
                  </div>
                </div>
              </>
            )}
          </div>
        ) : (
          <div className="grid grid-cols-1 md:grid-cols-[235px_1fr] gap-4 flex-1 min-h-0">
            <aside className="glass rounded-3xl p-3 flex md:flex-col gap-1 overflow-auto">
              <div className="hidden md:block text-[11px] font-semibold text-white/45 px-3 py-1">EINSTELLUNGEN</div>
              {([
                ['playlist', '1. Playlist & Verbindungen'],
                ['playback', '2. Wiedergabe & Player'],
                ['design', '3. Erscheinungsbild & Designs'],
                ['remote', '4. Fernbedienung & Tasten'],
                ['privacy', '5. Datenschutz & Speicher'],
                ['about', '6. Informationen & Updates']
              ] as const).map(([id, label]) => (
                <button
                  key={id}
                  onClick={() => setSettingsSection(id)}
                  className={`text-left px-3.5 py-2.5 rounded-2xl text-sm font-medium shrink-0 transition cursor-pointer ${
                    settingsSection === id ? 'pill-active' : 'text-white/75 tv-tile'
                  }`}
                >
                  {label}
                </button>
              ))}
            </aside>

            <section className="glass rounded-3xl p-6 overflow-y-auto">
              {settingsSection === 'playlist' && (
                <div className="space-y-4 max-w-2xl">
                  <h2 className="text-2xl font-semibold">Playlist anlegen, bearbeiten &amp; synchronisieren</h2>

                  {/* Active Playlist Summary + Sync Now */}
                  <div className="glass rounded-2xl p-4 flex flex-wrap items-center justify-between gap-3">
                    <div>
                      <div className="text-sm font-semibold">
                        Aktiv: {playlist.name || 'TiVi Playlist'} ({playlist.type.toUpperCase()})
                      </div>
                      <div className="text-xs text-white/65 mt-0.5">
                        {channels.length} Live-Sender • {Math.max(0, groups.length - 2)} Gruppen • {vodItems.length} Filme/Serien • {epgTotalCount} EPG
                      </div>
                      <div className="text-[11px] accent-text mt-0.5">{cacheInfo}</div>
                      {playlist.lastSyncedAt && (
                        <div className="text-[11px] text-white/45 mt-0.5">
                          Zuletzt synchronisiert: {new Date(playlist.lastSyncedAt).toLocaleString('de-DE')}
                        </div>
                      )}
                    </div>
                    <button
                      onClick={() => handleLoadPlaylist()}
                      disabled={loading}
                      className="px-4 py-2 rounded-full bg-white/15 hover:bg-white hover:text-black text-xs font-semibold flex items-center gap-1.5 transition cursor-pointer"
                    >
                      <RefreshCw className={`w-3.5 h-3.5 ${loading ? 'animate-spin' : ''}`} />
                      {loading ? 'Synchronisiert…' : 'Aktualisieren'}
                    </button>
                  </div>

                  <div className="flex flex-wrap gap-2">
                    {([
                      ['demo', 'Demo-Inhalte'],
                      ['m3u', 'M3U-Wiedergabeliste'],
                      ['xtream', 'Xtream Codes-Login']
                    ] as [PlaylistType, string][]).map(([id, label]) => (
                      <button
                        key={id}
                        onClick={() => setPlaylist((p) => ({ ...p, type: id }))}
                        className={`px-4 py-1.5 rounded-full text-xs font-medium cursor-pointer ${
                          playlist.type === id ? 'pill-active' : 'bg-white/10 text-white/75'
                        }`}
                      >
                        {label}
                      </button>
                    ))}
                  </div>

                  <input
                    value={playlist.name || ''}
                    onChange={(e) => setPlaylist((p) => ({ ...p, name: e.target.value }))}
                    placeholder="Playlist-Name (z. B. Meine IPTV-Liste)"
                    className="w-full px-4 py-2.5 rounded-2xl bg-white/10 border border-white/15 text-sm outline-none focus:border-white"
                  />

                  {playlist.type === 'm3u' && (
                    <div className="space-y-3">
                      <input
                        value={playlist.m3uUrl}
                        onChange={(e) => setPlaylist((p) => ({ ...p, m3uUrl: e.target.value }))}
                        placeholder="https://beispiel.de/playlist.m3u"
                        className="w-full px-4 py-2.5 rounded-2xl bg-white/10 border border-white/15 text-sm outline-none focus:border-white"
                      />
                      <input
                        value={playlist.epgUrl}
                        onChange={(e) => setPlaylist((p) => ({ ...p, epgUrl: e.target.value }))}
                        placeholder="XMLTV EPG-URL (optional – sonst automatisch aus M3U)"
                        className="w-full px-4 py-2.5 rounded-2xl bg-white/10 border border-white/15 text-sm outline-none focus:border-white"
                      />
                    </div>
                  )}

                  {playlist.type === 'xtream' && (
                    <div className="space-y-3">
                      <input
                        value={playlist.xtreamHost}
                        onChange={(e) => setPlaylist((p) => ({ ...p, xtreamHost: e.target.value }))}
                        placeholder="Server-URL (z. B. http://server:8080)"
                        className="w-full px-4 py-2.5 rounded-2xl bg-white/10 border border-white/15 text-sm outline-none focus:border-white"
                      />
                      <div className="grid grid-cols-2 gap-3">
                        <input
                          value={playlist.xtreamUser}
                          onChange={(e) => setPlaylist((p) => ({ ...p, xtreamUser: e.target.value }))}
                          placeholder="Benutzername"
                          className="w-full px-4 py-2.5 rounded-2xl bg-white/10 border border-white/15 text-sm outline-none focus:border-white"
                        />
                        <input
                          type="password"
                          value={playlist.xtreamPass}
                          onChange={(e) => setPlaylist((p) => ({ ...p, xtreamPass: e.target.value }))}
                          placeholder="Passwort"
                          className="w-full px-4 py-2.5 rounded-2xl bg-white/10 border border-white/15 text-sm outline-none focus:border-white"
                        />
                      </div>
                      <input
                        value={playlist.epgUrl}
                        onChange={(e) => setPlaylist((p) => ({ ...p, epgUrl: e.target.value }))}
                        placeholder="Eigene XMLTV EPG-URL (leer lassen für Server-EPG)"
                        className="w-full px-4 py-2.5 rounded-2xl bg-white/10 border border-white/15 text-sm outline-none focus:border-white"
                      />
                      <div className="flex items-center gap-2 text-xs">
                        <span className="text-white/65">Stream-Format:</span>
                        {(['m3u8', 'ts'] as const).map((fmt) => (
                          <button
                            key={fmt}
                            onClick={() => setPlaylist((p) => ({ ...p, xtreamFormat: fmt }))}
                            className={`px-3 py-1 rounded-full cursor-pointer ${
                              (playlist.xtreamFormat || 'm3u8') === fmt ? 'pill-active font-semibold' : 'bg-white/10 text-white/75'
                            }`}
                          >
                            {fmt === 'm3u8' ? 'HLS (.m3u8)' : 'MPEG-TS (.ts)'}
                          </button>
                        ))}
                      </div>
                    </div>
                  )}

                  {/* Sync & EPG Option Toggles */}
                  <div className="flex flex-wrap gap-2">
                    <button
                      onClick={() => setPlaylist((p) => ({ ...p, autoSyncOnStart: !(p.autoSyncOnStart ?? true) }))}
                      className={`px-3.5 py-1.5 rounded-full text-xs font-medium cursor-pointer ${
                        playlist.autoSyncOnStart !== false ? 'pill-active' : 'bg-white/10 text-white/70'
                      }`}
                    >
                      {playlist.autoSyncOnStart !== false ? '✓ Auto-Sync beim Start' : 'Auto-Sync beim Start: Aus'}
                    </button>
                    <button
                      onClick={() => setPlaylist((p) => ({ ...p, loadEpg: !(p.loadEpg ?? true) }))}
                      className={`px-3.5 py-1.5 rounded-full text-xs font-medium cursor-pointer ${
                        playlist.loadEpg !== false ? 'pill-active' : 'bg-white/10 text-white/70'
                      }`}
                    >
                      {playlist.loadEpg !== false ? '✓ EPG komplett laden' : 'EPG laden: Aus'}
                    </button>
                  </div>

                  <div className="flex flex-wrap items-center gap-3 pt-1">
                    <button
                      onClick={() => handleLoadPlaylist()}
                      disabled={loading}
                      className="px-5 py-2 rounded-full bg-white text-black text-sm font-semibold cursor-pointer"
                    >
                      {loading ? 'Lädt komplette Playlist…' : 'Speichern & Komplett laden'}
                    </button>
                    <button
                      onClick={() => {
                        setShowReminder(true);
                        if (activeCh) openChannel(activeCh);
                      }}
                      className="px-4 py-2 rounded-full bg-white/15 hover:bg-white/25 text-xs font-semibold flex items-center gap-1.5 cursor-pointer"
                    >
                      <Bell className="w-3.5 h-3.5" /> Erinnerungs-Overlay testen
                    </button>
                  </div>
                  {status && <div className="text-xs text-white/90 font-medium">{status}</div>}
                </div>
              )}

              {settingsSection === 'design' && (
                <div className="space-y-5 max-w-2xl">
                  <div className="flex items-center gap-2">
                    <Palette className="w-6 h-6 accent-text" />
                    <h2 className="text-2xl font-semibold">Design &amp; Layout</h2>
                  </div>

                  <div className="space-y-2">
                    <div className="text-[11px] font-semibold text-white/50 uppercase tracking-wider">
                      Playlist- &amp; TV-Guide-Design
                    </div>
                    {EPG_DESIGN_OPTIONS.map((opt) => (
                      <button
                        key={opt.id}
                        onClick={() => setDesign((d) => ({ ...d, epgDesign: opt.id }))}
                        className={`w-full text-left px-4 py-3 rounded-2xl flex items-center justify-between gap-3 transition cursor-pointer ${
                          design.epgDesign === opt.id ? 'pill-active' : 'bg-white/10 hover:bg-white/15'
                        }`}
                      >
                        <div>
                          <div className="text-sm font-semibold">{opt.label}</div>
                          <div className="text-xs opacity-70">{opt.desc}</div>
                        </div>
                        {design.epgDesign === opt.id && <Check className="w-4 h-4 shrink-0" />}
                      </button>
                    ))}
                  </div>

                  <div className="space-y-2">
                    <div className="text-[11px] font-semibold text-white/50 uppercase tracking-wider">
                      Player-Overlay (1× / 2× ◀ Links)
                    </div>
                    {OVERLAY_OPTIONS.map((opt) => (
                      <button
                        key={opt.id}
                        onClick={() => setDesign((d) => ({ ...d, playerOverlay: opt.id }))}
                        className={`w-full text-left px-4 py-3 rounded-2xl flex items-center justify-between gap-3 transition cursor-pointer ${
                          design.playerOverlay === opt.id ? 'pill-active' : 'bg-white/10 hover:bg-white/15'
                        }`}
                      >
                        <div>
                          <div className="text-sm font-semibold">{opt.label}</div>
                          <div className="text-xs opacity-70">{opt.desc}</div>
                        </div>
                        {design.playerOverlay === opt.id && <Check className="w-4 h-4 shrink-0" />}
                      </button>
                    ))}
                  </div>

                  <div className="space-y-2">
                    <div className="text-[11px] font-semibold text-white/50 uppercase tracking-wider">Farbschema</div>
                    <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                      {THEME_OPTIONS.map((th) => (
                        <button
                          key={th.id}
                          onClick={() => setDesign((d) => ({ ...d, colorTheme: th.id }))}
                          className={`text-left px-4 py-3 rounded-2xl flex items-center gap-3 transition cursor-pointer ${
                            design.colorTheme === th.id ? 'pill-active' : 'bg-white/10 hover:bg-white/15'
                          }`}
                        >
                          <span className="w-4 h-4 rounded-full shrink-0 border border-black/30" style={{ background: th.dot }} />
                          <span className="text-sm font-semibold flex-1 truncate">{th.label}</span>
                          {design.colorTheme === th.id && <Check className="w-4 h-4 shrink-0" />}
                        </button>
                      ))}
                    </div>
                  </div>
                </div>
              )}

              {settingsSection === 'playback' && (
                <div className="space-y-3 max-w-2xl">
                  <h2 className="text-2xl font-semibold">Wiedergabe und Player</h2>
                  <p className="text-xs text-white/60">
                    Startverhalten, automatisches Fortsetzen und Darstellung während der Wiedergabe.
                  </p>
                  <div className="glass rounded-2xl p-4 flex items-center justify-between gap-3">
                    <span className="text-sm font-medium">Start-Bereich beim Öffnen</span>
                    <select
                      value={settings.startTab}
                      onChange={(e) => setSettings((v) => ({ ...v, startTab: e.target.value as AppTab }))}
                      className="bg-white/10 rounded-full px-3 py-1.5 text-xs outline-none"
                    >
                      {tabs.map((t) => (
                        <option key={t.id} value={t.id} className="text-black">
                          {t.label}
                        </option>
                      ))}
                    </select>
                  </div>
                  {([
                    ['autoStartLastChannel', 'TV-Autostart: Zuletzt gesehenen Sender direkt im Vollbild öffnen'],
                    ['autoPlayNextEpisode', 'Serien: Automatisch nächste Episode starten (Auto-Next)'],
                    ['autoLoad', 'Letzte Playlist beim Start automatisch synchronisieren'],
                    ['rememberChannel', 'Zuletzt gesehenen Sender & Fortschritt speichern'],
                    ['clock24', '24-Stunden-Uhr anzeigen'],
                    ['compact', 'Kompakte Darstellung (mehr Inhalt, kleinere Abstände)']
                  ] as [keyof AppSettings, string][]).map(([key, label]) => (
                    <button
                      key={key}
                      onClick={() => setSettings((v) => ({ ...v, [key]: !v[key] }))}
                      className="w-full glass rounded-2xl p-4 flex items-center justify-between text-left tv-tile transition cursor-pointer"
                    >
                      <span className="text-sm font-medium">{label}</span>
                      <span className={`w-11 h-6 rounded-full p-0.5 transition shrink-0 ml-3 ${settings[key] ? 'bg-white' : 'bg-white/20'}`}>
                        <span className={`block w-5 h-5 rounded-full transition ${settings[key] ? 'translate-x-5 bg-black' : 'bg-white'}`} />
                      </span>
                    </button>
                  ))}
                  {status && <div className="text-xs text-white/70">{status}</div>}
                </div>
              )}

              {settingsSection === 'remote' && (
                <div className="space-y-5">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div>
                      <h2 className="text-2xl font-semibold">Fernbedienung und Tastenbelegung</h2>
                      <p className="text-xs text-white/60">
                        Empfohlenes Live-TV-Schema: OK = Senderliste · 1× ◀ = Ohne EPG · 2× ◀ = Gruppen · ▶ = Info · ▲▼ = Zappen · 0–9 = Direkteingabe
                      </p>
                    </div>
                    <div className="flex gap-1.5">
                      {(['Player', 'TV-Guide', 'Allgemein'] as RemoteContext[]).map((ctx) => (
                        <button
                          key={ctx}
                          onClick={() => setRemoteContext(ctx)}
                          className={`px-3.5 py-1 rounded-full text-xs font-medium cursor-pointer ${
                            remoteContext === ctx ? 'pill-active' : 'bg-white/10 text-white/75'
                          }`}
                        >
                          {ctx}
                        </button>
                      ))}
                    </div>
                  </div>
                  <button
                    onClick={() => setRemoteBindings(DEFAULT_REMOTE_BINDINGS)}
                    className="px-4 py-1.5 rounded-full bg-white/15 hover:bg-white/25 text-xs font-semibold cursor-pointer"
                  >
                    Auf Standard zurücksetzen
                  </button>
                  <div className="space-y-2">
                    {remoteBindings[remoteContext].map((row, idx) => (
                      <button
                        key={row.button}
                        onClick={() => cycleRemote(idx)}
                        className="w-full flex items-center justify-between px-4 py-3 rounded-2xl bg-white/10 border border-white/10 tv-tile transition cursor-pointer"
                      >
                        <div className="flex items-center gap-3">
                          <span className="w-12 text-center py-0.5 rounded-lg bg-white/15 text-xs font-bold">{row.badge}</span>
                          <span className="text-sm font-semibold">{row.button}</span>
                        </div>
                        <span className="text-xs opacity-75">{row.action}</span>
                      </button>
                    ))}
                  </div>
                  <div className="pt-3 border-t border-white/10 space-y-2 max-w-2xl">
                    <h3 className="text-sm font-semibold text-white/85">Tastenkürzel (Desktop)</h3>
                    {SHORTCUTS.map(([k, d]) => (
                      <div key={k} className="glass rounded-2xl px-4 py-2.5 flex items-center justify-between gap-4">
                        <span className="text-xs font-bold px-2.5 py-1 rounded-lg bg-white/15 whitespace-nowrap">{k}</span>
                        <span className="text-xs text-white/80 text-right">{d}</span>
                      </div>
                    ))}
                    <div className="glass rounded-2xl px-4 py-2.5 flex items-center justify-between gap-4">
                      <span className="text-xs font-bold px-2.5 py-1 rounded-lg bg-white/15 whitespace-nowrap">0–9</span>
                      <span className="text-xs text-white/80 text-right">Sendernummer direkt eingeben</span>
                    </div>
                    <div className="glass rounded-2xl px-4 py-2.5 flex items-center justify-between gap-4">
                      <span className="text-xs font-bold px-2.5 py-1 rounded-lg bg-white/15 whitespace-nowrap">Rücktaste</span>
                      <span className="text-xs text-white/80 text-right">Schnell zum vorherigen Sender wechseln</span>
                    </div>
                  </div>
                </div>
              )}

              {settingsSection === 'privacy' && (
                <div className="space-y-4 max-w-2xl">
                  <div className="flex items-center gap-2.5">
                    <Shield className="w-6 h-6 text-sky-300" />
                    <h2 className="text-2xl font-semibold">Datenschutz und Speicher</h2>
                  </div>
                  <div className="glass rounded-2xl p-4 space-y-3">
                    <div>
                      <div className="text-sm font-semibold">Einstellungen sichern &amp; wiederherstellen</div>
                      <p className="text-xs text-white/65 mt-0.5">
                        Exportiere Playlists, Favoriten, Merkliste, Wiedergabefortschritt, Designs und Tastenbelegung als JSON-Backup – oder importiere eine Sicherung auf einem anderen Gerät.
                      </p>
                    </div>
                    <div className="flex flex-wrap gap-2">
                      <button
                        onClick={() => {
                          const json = buildBackupPayload();
                          const blob = new Blob([json], { type: 'application/json' });
                          const url = URL.createObjectURL(blob);
                          const a = document.createElement('a');
                          a.href = url;
                          a.download = `tivi-backup-${new Date().toISOString().slice(0, 10)}.json`;
                          a.click();
                          URL.revokeObjectURL(url);
                          setBackupStatus('Backup als JSON-Datei heruntergeladen.');
                        }}
                        className="px-4 py-2 rounded-full bg-white text-black text-xs font-semibold flex items-center gap-1.5 cursor-pointer"
                      >
                        <Download className="w-3.5 h-3.5" /> Einstellungen exportieren
                      </button>
                      <button
                        onClick={() => backupInputRef.current?.click()}
                        className="px-4 py-2 rounded-full bg-white/15 hover:bg-white/25 text-xs font-semibold flex items-center gap-1.5 cursor-pointer"
                      >
                        <Upload className="w-3.5 h-3.5" /> Einstellungen importieren
                      </button>
                      <input
                        ref={backupInputRef}
                        type="file"
                        accept=".json,application/json"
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
                    {backupStatus && <div className="text-xs text-sky-300">{backupStatus}</div>}
                  </div>

                  <div className="glass rounded-2xl p-4 space-y-2">
                    <div className="text-sm font-semibold">Lokaler Speicher &amp; Cache</div>
                    <div className="text-xs text-white/65">{cacheInfo}</div>
                    <div className="flex flex-wrap gap-2 pt-1">
                      <button
                        onClick={() => {
                          setWatchHistory(clearWatchHistory());
                          setStatus('Wiedergabeverlauf gelöscht');
                        }}
                        className="px-4 py-2 rounded-full bg-white/15 hover:bg-white/25 text-xs font-semibold cursor-pointer"
                      >
                        Verlauf löschen
                      </button>
                      <button
                        onClick={() => {
                          setFavorites(new Set());
                          setStatus('Favoriten gelöscht');
                        }}
                        className="px-4 py-2 rounded-full bg-white/15 hover:bg-white/25 text-xs font-semibold cursor-pointer"
                      >
                        Favoriten löschen
                      </button>
                      <button
                        onClick={async () => {
                          await clearPlaylistCache();
                          refreshCacheInfo('IndexedDB: geleert');
                          setStatus('IndexedDB-Cache geleert');
                        }}
                        className="px-4 py-2 rounded-full bg-white/15 hover:bg-white/25 text-xs font-semibold cursor-pointer"
                      >
                        Cache leeren
                      </button>
                      <button
                        onClick={async () => {
                          if (!confirm('Alle Einstellungen & IndexedDB-Cache zurücksetzen?')) return;
                          [
                            'tivi_settings',
                            'tivi_design',
                            'tivi_playlist',
                            'tivi_remote',
                            'tivi_favs',
                            'tivi_watchlist',
                            'tivi_last_channel',
                            'tivi_history_v1'
                          ].forEach((k) => localStorage.removeItem(k));
                          await clearPlaylistCache();
                          location.reload();
                        }}
                        className="px-4 py-2 rounded-full bg-red-500/30 hover:bg-red-500/50 text-xs font-semibold cursor-pointer"
                      >
                        Alles zurücksetzen
                      </button>
                    </div>
                  </div>
                  {status && <div className="text-xs text-white/70">{status}</div>}
                </div>
              )}

              {settingsSection === 'about' && (
                <div className="space-y-3 max-w-2xl">
                  <h2 className="text-2xl font-semibold">Informationen und Updates (v1.8.1)</h2>
                  <p className="text-sm text-white/75 leading-relaxed">
                    TiVi läuft mit einheitlicher Ausstattung auf <strong>Android TV &amp; Fire TV</strong>, <strong>Windows</strong>, <strong>macOS</strong> und <strong>iPhone / iPad (iOS)</strong>. Neu in <strong>v1.8.1</strong>: vollständige Player-Steuerung in <strong>MobileVLCKit</strong> &amp; allen Plattformen (Play/Pause, Vor/Zurück ±10s &amp; ±30s, Vorherige/Nächste, Sender-/Episodenliste, Stumm/Ton, Tonspur, Untertitel, Geschwindigkeit, Bildformat-Zoom, AirPlay &amp; Touch-Sperre).
                  </p>
                  <div className="glass rounded-2xl p-4 text-xs text-white/70 space-y-1">
                    <div>Installierte Version: <strong className="text-white">v1.8.1 (Build 181)</strong></div>
                    <div>Releases: <span className="underline">github.com/YakupKurmus/TiVi/releases</span></div>
                  </div>
                </div>
              )}
            </section>
          </div>
        )}
      </main>
      </div>
    </div>
  );
}

const DesktopPosterCard: React.FC<{
  item: VodItem;
  rank?: number;
  onOpen: (v: VodItem) => void;
}> = ({ item, rank, onOpen }) => (
  <button onClick={() => onOpen(item)} className="text-left shrink-0 w-[160px] cursor-pointer group">
    <div
      className={`poster-card aspect-[2/3] rounded-2xl border border-white/15 bg-gradient-to-b ${item.gradient} overflow-hidden relative`}
    >
      {item.posterUrl && (
        <img
          src={item.posterUrl}
          alt=""
          className="absolute inset-0 w-full h-full object-cover group-hover:scale-105 transition-transform duration-300"
          loading="lazy"
        />
      )}
      <div
        className="absolute inset-0"
        style={{
          background:
            rank != null
              ? 'linear-gradient(180deg, rgba(0,0,0,0.6) 0%, rgba(0,0,0,0) 35%, rgba(0,0,0,0) 70%, rgba(0,0,0,0.85) 100%)'
              : 'linear-gradient(180deg, rgba(0,0,0,0.1) 0%, rgba(0,0,0,0) 50%, rgba(0,0,0,0.75) 100%)'
        }}
      />
      {rank != null && (
        <span className="absolute top-1.5 left-3 text-3xl font-black text-white drop-shadow-lg leading-none">
          {rank}
        </span>
      )}
      <div className="absolute inset-x-2.5 bottom-2.5 text-center">
        {!item.posterUrl && (
          <div className="text-sm font-bold uppercase leading-snug drop-shadow mb-0.5">{item.title}</div>
        )}
        {rank != null && <div className="text-[11px] text-white/80 truncate">{item.genre}</div>}
      </div>
    </div>
    {rank == null && (
      <>
        <div className="mt-1.5 text-xs font-semibold truncate">{item.title}</div>
        <div className="text-[11px] text-white/55 truncate">
          ★ {item.rating} · {item.year}
        </div>
      </>
    )}
  </button>
);

const VodView: React.FC<{
  type: 'movie' | 'series';
  items: VodItem[];
  genre: string;
  watchlist: Set<string>;
  progressMap?: Record<string, number>;
  onGenre: (g: string) => void;
  onOpen: (v: VodItem) => void;
  onToggleWatchlist: (id: string) => void;
}> = ({ type, items, genre, watchlist, progressMap = {}, onGenre, onOpen, onToggleWatchlist }) => {
  const [sortBy, setSortBy] = useState<'default' | 'title' | 'year' | 'recent' | 'rating'>('default');
  const byType = useMemo(() => items.filter((v) => v.type === type), [items, type]);
  const genres = useMemo(() => {
    const core = ['Action', 'Komödie', 'Drama', 'Thriller', 'Dokumentation'];
    const present = Array.from(new Set(byType.map((v) => v.genre).filter(Boolean)));
    const extras = core.filter((g) => !present.some((p) => p.toLowerCase() === g.toLowerCase()));
    return ['Alle', 'Merkliste', ...present, ...extras];
  }, [byType]);
  const shown = useMemo(() => {
    const base =
      genre === 'Alle'
        ? byType
        : genre === 'Merkliste'
        ? byType.filter((v) => watchlist.has(v.id))
        : byType.filter((v) => v.genre.toLowerCase().includes(genre.toLowerCase()));
    const copy = [...base];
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
  }, [byType, genre, watchlist, sortBy]);
  const heroItems = useMemo(() => byType.slice(0, 6), [byType]);
  const [heroIdx, setHeroIdx] = useState(0);

  useEffect(() => {
    setHeroIdx(0);
  }, [type]);

  useEffect(() => {
    if (genre !== 'Alle' || heroItems.length <= 1) return;
    const id = setInterval(() => setHeroIdx((i) => (i + 1) % heroItems.length), 7000);
    return () => clearInterval(id);
  }, [genre, heroItems.length]);

  const top10 = useMemo(
    () => [...byType].sort((a, b) => (parseFloat(b.rating) || 0) - (parseFloat(a.rating) || 0)).slice(0, 10),
    [byType]
  );
  const newest = useMemo(
    () => [...byType].sort((a, b) => (parseInt(b.year, 10) || 0) - (parseInt(a.year, 10) || 0)).slice(0, 20),
    [byType]
  );
  const plural = type === 'series' ? 'Serien' : 'Filme';
  const singular = type === 'series' ? 'Serie' : 'Film';
  const hero = heroItems[heroIdx % Math.max(1, heroItems.length)];

  return (
    <div className="flex flex-col gap-5 flex-1 min-h-0 overflow-y-auto pr-1 pb-6">
      {/* Apple TV Hero Showcase Banner (IMG_5048, IMG_5049, IMG_5050) */}
      {genre === 'Alle' && hero && (
        <div
          className={`relative rounded-3xl overflow-hidden border border-white/15 shrink-0 min-h-[280px] flex flex-col items-center justify-center text-center px-6 py-8 bg-gradient-to-br ${hero.gradient}`}
        >
          {hero.posterUrl && (
            <img
              src={hero.posterUrl}
              alt=""
              className="absolute inset-0 w-full h-full object-cover opacity-40"
            />
          )}
          <div
            className="absolute inset-0"
            style={{
              background:
                'linear-gradient(180deg, rgba(10,10,13,0.25) 0%, rgba(10,10,13,0.68) 55%, rgba(10,10,13,0.94) 100%)'
            }}
          />
          <div className="relative z-10 max-w-2xl flex flex-col items-center gap-2.5">
            <span className="text-[11px] font-semibold px-3 py-0.5 rounded-full bg-white/15 border border-white/25 backdrop-blur-md">
              {type === 'series' ? 'Neue Folgen' : 'Neu'}
            </span>
            <h1 className="text-4xl md:text-5xl font-black tracking-tight uppercase drop-shadow">
              {hero.title}
            </h1>
            <div className="text-xs text-white/80 font-medium">
              {singular} · {hero.genre} · {hero.year} · ★ {hero.rating}
            </div>
            {hero.synopsis && (
              <p className="text-xs text-white/75 line-clamp-2 max-w-lg leading-relaxed">{hero.synopsis}</p>
            )}
            <div className="flex items-center gap-3 mt-2">
              <button
                onClick={() => onOpen(hero)}
                className="px-6 py-2.5 rounded-full bg-white text-black text-sm font-semibold flex items-center gap-2 shadow-xl hover:scale-105 transition cursor-pointer"
              >
                <Play className="w-4 h-4 fill-black" />
                {type === 'series' ? 'Wiedergeben' : 'Weitere Infos'}
              </button>
              <button
                onClick={() => onToggleWatchlist(hero.id)}
                className={`w-10 h-10 rounded-full border flex items-center justify-center transition cursor-pointer ${
                  watchlist.has(hero.id)
                    ? 'bg-white text-black border-white'
                    : 'bg-white/20 border-white/25 hover:bg-white hover:text-black'
                }`}
                title={watchlist.has(hero.id) ? 'Von Merkliste entfernen' : 'Auf Merkliste setzen'}
              >
                {watchlist.has(hero.id) ? <Check className="w-5 h-5" /> : <Plus className="w-5 h-5" />}
              </button>
            </div>
            {heroItems.length > 1 && (
              <div className="flex items-center gap-1.5 mt-2">
                {heroItems.map((_, idx) => (
                  <button
                    key={idx}
                    onClick={() => setHeroIdx(idx)}
                    className={`h-1.5 rounded-full transition-all cursor-pointer ${
                      idx === heroIdx ? 'w-5 bg-white' : 'w-1.5 bg-white/35 hover:bg-white/60'
                    }`}
                    aria-label={`Banner ${idx + 1}`}
                  />
                ))}
              </div>
            )}
          </div>
        </div>
      )}

      {/* Genre Chips + Sortierung */}
      <div className="flex flex-wrap items-center justify-between gap-2 shrink-0 pb-1">
        <div className="flex gap-2 overflow-x-auto no-scrollbar pb-1 flex-1 min-w-0">
          {genres.map((g) => (
            <button
              key={g}
              onClick={() => onGenre(g)}
              className={`px-4 py-1.5 rounded-full text-xs font-medium shrink-0 cursor-pointer ${
                genre === g ? 'pill-active' : 'glass text-white/75 hover:text-white'
              }`}
            >
              {g}
            </button>
          ))}
        </div>
        <select
          value={sortBy}
          onChange={(e) => setSortBy(e.target.value as 'default' | 'title' | 'year' | 'recent' | 'rating')}
          className="glass rounded-full px-3.5 py-1.5 text-xs font-medium outline-none cursor-pointer shrink-0"
          aria-label="Sortierung"
        >
          <option value="default" className="text-black">Sortierung: Standard</option>
          <option value="title" className="text-black">Titel (A–Z)</option>
          <option value="year" className="text-black">Erscheinungsjahr</option>
          <option value="recent" className="text-black">Zuletzt hinzugefügt</option>
          <option value="rating" className="text-black">Bewertung</option>
        </select>
      </div>

      {genre === 'Alle' && sortBy === 'default' ? (
        <div className="space-y-6">
          {/* Shelf 1: Must-See Hits / Highlights */}
          <section>
            <div className="mb-2.5">
              <h3 className="text-lg font-bold flex items-center gap-1">
                {type === 'series' ? 'Must-See Serien' : 'Highlights'}
                <span className="text-white/40 font-normal">›</span>
              </h3>
              <p className="text-xs text-white/50">
                {type === 'series' ? 'Beliebte Serien in deiner Mediathek' : 'Empfohlene Filme für dich'}
              </p>
            </div>
            <div className="flex gap-4 overflow-x-auto no-scrollbar pb-2">
              {byType.slice(0, 20).map((item) => (
                <DesktopPosterCard key={`hl_${item.id}`} item={item} onOpen={onOpen} />
              ))}
            </div>
          </section>

          {/* Shelf 2: Top 10 Ranked */}
          <section>
            <div className="mb-2.5">
              <h3 className="text-lg font-bold flex items-center gap-1">
                Top 10 {plural}
                <span className="text-white/40 font-normal">›</span>
              </h3>
            </div>
            <div className="flex gap-4 overflow-x-auto no-scrollbar pb-2">
              {top10.map((item, idx) => (
                <DesktopPosterCard key={`top_${item.id}`} item={item} rank={idx + 1} onOpen={onOpen} />
              ))}
            </div>
          </section>

          {/* Shelf 3: New Releases */}
          <section>
            <div className="mb-2.5">
              <h3 className="text-lg font-bold flex items-center gap-1">
                Neue {plural}
                <span className="text-white/40 font-normal">›</span>
              </h3>
            </div>
            <div className="flex gap-4 overflow-x-auto no-scrollbar pb-2">
              {newest.map((item) => (
                <DesktopPosterCard key={`new_${item.id}`} item={item} onOpen={onOpen} />
              ))}
            </div>
          </section>
        </div>
      ) : shown.length === 0 ? (
        <div className="py-12 text-center text-sm text-white/55">
          {genre === 'Merkliste' ? 'Noch keine Titel auf deiner Merkliste.' : `Keine ${plural} in „${genre}“.`}
        </div>
      ) : (
        <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-5 gap-4">
          {shown.slice(0, 300).map((item) => {
            const prog = progressMap[item.id] ?? item.episodes?.find((e) => e.progress > 0)?.progress ?? 0;
            return (
              <button key={item.id} onClick={() => onOpen(item)} className="text-left cursor-pointer">
                <div className={`poster-card aspect-[2/3] rounded-2xl border border-white/15 bg-gradient-to-b ${item.gradient} p-4 flex flex-col justify-between overflow-hidden relative`}>
                  {item.posterUrl && (
                    <img src={item.posterUrl} alt="" className="absolute inset-0 w-full h-full object-cover opacity-80" loading="lazy" />
                  )}
                  <span className="relative self-start text-[10px] px-2 py-0.5 rounded bg-black/55 font-semibold">{item.quality}</span>
                  {!item.posterUrl && (
                    <div className="relative text-base font-bold uppercase leading-snug drop-shadow">{item.title}</div>
                  )}
                  {prog > 0 && (
                    <div className="absolute bottom-0 left-0 right-0 h-1 bg-black/45">
                      <div className="h-full accent-bg" style={{ width: `${Math.min(100, Math.round(prog * 100))}%` }} />
                    </div>
                  )}
                </div>
                <div className="mt-2 text-sm font-semibold truncate">{item.title}</div>
                <div className="text-xs text-white/55">
                  ★ {item.rating} • {item.year} • {item.genre}
                </div>
              </button>
            );
          })}
        </div>
      )}
    </div>
  );
};

export default App;

