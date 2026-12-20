import { filterChannels } from './tv-rules';
import { deviceStorage, initialSnapshot, cachedPlaylist, savePlaylist, clearPlaylists, flushStorage } from './storage';
import { VirtualList } from './components/VirtualList';
import { useSpatialNavigation, nextChannel } from './navigation';
import React, { useEffect, useMemo, useState } from 'react';
import { ChevronLeft, Clapperboard, Film, Play, Radio, RefreshCw, Search, Settings, Star, Tv } from 'lucide-react';
import { MobilePlayer } from './components/MobilePlayer';
import { attachEpgToChannels, loadXtream, loadXtreamSeriesEpisodes, parseM3uWithMeta, parseXmltv, xtreamXmltvUrl } from './parsers';
import { DEMO_CHANNELS, DEMO_VOD } from './sampleData';
import { AppTab, Channel, ColorThemeId, PlaylistConfig, PlaylistType, VodItem } from './types';
import { useClock } from './hooks';

const TABS: { id: AppTab; label: string; icon: React.ReactNode }[] = [
  { id: 'live', label: 'Live TV', icon: <Radio size={24} /> },
  { id: 'movies', label: 'Filme', icon: <Film size={24} /> },
  { id: 'series', label: 'Serien', icon: <Clapperboard size={24} /> },
  { id: 'search', label: 'Suche', icon: <Search size={24} /> },
  { id: 'settings', label: 'Mehr', icon: <Settings size={24} /> },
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
}

export default function MobileApp() {
  const clock = useClock();
  const [tab, setTab] = useState<AppTab>('live');
  const [channels, setChannels] = useState<Channel[]>(() => initialSnapshot()?.channels ?? DEMO_CHANNELS);
  const [vod, setVod] = useState<VodItem[]>(() => initialSnapshot()?.vod ?? DEMO_VOD);
  const [group, setGroup] = useState('Alle');
  const [genre, setGenre] = useState('Alle');
  const [query, setQuery] = useState('');
  const [channelQuery, setChannelQuery] = useState('');
  const [theme, setTheme] = useState<ColorThemeId>(() => {
    try {
      return JSON.parse(deviceStorage.getItem('tivi_design') || '{}').colorTheme || 'tivimate_midnight';
    } catch {
      return 'tivimate_midnight';
    }
  });
  const [favs, setFavs] = useState<Set<string>>(() => {
    try {
      return new Set(JSON.parse(deviceStorage.getItem('tivi_favs') || '[]'));
    } catch {
      return new Set();
    }
  });
  const [play, setPlay] = useState<PlayState | null>(null);
  const [activeCh, setActiveCh] = useState<Channel | null>(null);
  const [detail, setDetail] = useState<VodItem | null>(null);
  const [cfg, setCfg] = useState<PlaylistConfig>(() => {
    const def: PlaylistConfig = {
      type: 'demo',
      name: 'TiVi Demo',
      m3uUrl: '',
      epgUrl: '',
      xtreamHost: '',
      xtreamUser: '',
      xtreamPass: '',
      xtreamFormat: 'm3u8',
      autoSyncOnStart: true,
      loadEpg: true,
    };
    try {
      return { ...def, ...JSON.parse(deviceStorage.getItem('tivi_playlist') || '{}') };
    } catch {
      return def;
    }
  });
  const [status, setStatus] = useState('');
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    document.documentElement.dataset['theme'] = theme;
    try {
      const prev = JSON.parse(deviceStorage.getItem('tivi_design') || '{}');
      deviceStorage.setItem('tivi_design', JSON.stringify({ ...prev, colorTheme: theme }));
    } catch {}
  }, [theme]);

  useEffect(() => {
    deviceStorage.setItem('tivi_playlist', JSON.stringify(cfg));
  }, [cfg]);

  useEffect(() => {
    if (cfg.type !== 'demo' && cfg.autoSyncOnStart !== false) {
      loadPlaylist(cfg);
    }
  }, []);

  const groups = useMemo(() => ['Alle', 'Favoriten', ...Array.from(new Set(channels.map((c) => c.group)))], [channels]);
  const list = useMemo(() => filterChannels(channels, group, favs, channelQuery), [channels, group, favs, channelQuery]);

  const toggleFav = (id: string) => {
    setFavs((prev) => {
      const n = new Set(prev);
      n.has(id) ? n.delete(id) : n.add(id);
      deviceStorage.setItem('tivi_favs', JSON.stringify([...n]));
      return n;
    });
  };

  const playChannel = (c: Channel) => {
    deviceStorage.setItem('tivi_last_channel', c.id);
    setActiveCh(c);
    setPlay({ url: c.streamUrl, title: c.name, subtitle: c.show ?? '', live: true });
  };

  const zap = (d: number) => {
    const l = list.length ? list : channels;
    const ch = l[nextChannel(l, activeCh?.id, d)];
    if (ch) playChannel(ch);
  };

  const playVod = (title: string, subtitle: string, url: string) => {
    setActiveCh(null);
    setPlay({ url, title, subtitle, live: false });
  };

  const openDetail = async (item: VodItem) => {
    setDetail(item);
    if (item.type === 'series' && (!item.episodes || !item.episodes.length) && cfg.type === 'xtream' && item.id.startsWith('ser_')) {
      try {
        const eps = await loadXtreamSeriesEpisodes(cfg, item.id.slice(4));
        setDetail((cur) => (cur?.id === item.id ? { ...cur, episodes: eps } : cur));
      } catch {}
    }
  };

  const loadPlaylist = async (target: PlaylistConfig = cfg) => {
    setLoading(true);
    setStatus('Lade komplette Playlist …');
    try {
      const syncedAt = Date.now();
      let epg: Record<string, import('./types').EpgProgram[]> = {};
      if (target.type === 'demo') {
        setChannels(DEMO_CHANNELS);
        setVod(DEMO_VOD);
        setCfg((p) => ({ ...p, lastSyncedAt: syncedAt }));
        setStatus(`Demo-Daten geladen (${DEMO_CHANNELS.length} Sender)`);
      } else if (target.type === 'm3u') {
        const res = await fetch(target.m3uUrl.trim());
        const { channels: parsed, detectedEpgUrl } = parseM3uWithMeta(await res.text());
        if (!parsed.length) throw new Error('Keine Sender gefunden');
        let loaded = parsed;
        const epgUrl = target.epgUrl.trim() || detectedEpgUrl || '';
        if (target.loadEpg !== false && epgUrl) {
          try {
            const eRes = await fetch(epgUrl);
            if (eRes.ok) {
              const keys = new Set<string>();
              parsed.forEach((c) => {
                if (c.tvgId) keys.add(c.tvgId.toLowerCase());
                keys.add(c.name.toLowerCase());
              });
              epg = parseXmltv(await eRes.text(), keys);
              loaded = attachEpgToChannels(parsed, epg);
            }
          } catch {}
        }
        await savePlaylist({ ...target, epgUrl }, { channels: loaded, vod: [], epg, savedAt: syncedAt }).catch(() => window.dispatchEvent(new Event('tivi-storage-error')));
        setVod([]);
        setChannels(loaded);
        setCfg((p) => ({ ...p, epgUrl, lastSyncedAt: syncedAt }));
        setStatus(`${loaded.length} Sender komplett geladen`);
      } else {
        const r = await loadXtream(target, setStatus);
        let loaded = r.channels;
        const epgUrl = target.epgUrl.trim() || xtreamXmltvUrl(target);
        if (target.loadEpg !== false && epgUrl) {
          try {
            const eRes = await fetch(epgUrl);
            if (eRes.ok) {
              const keys = new Set<string>();
              r.channels.forEach((c) => {
                if (c.tvgId) keys.add(c.tvgId.toLowerCase());
                keys.add(c.name.toLowerCase());
              });
              epg = parseXmltv(await eRes.text(), keys);
              loaded = attachEpgToChannels(r.channels, epg);
            }
          } catch {}
        }
        await savePlaylist({ ...target, epgUrl }, { channels: loaded, vod: r.vod, epg, savedAt: syncedAt }).catch(() => window.dispatchEvent(new Event('tivi-storage-error')));
        setChannels(loaded);
        setVod(r.vod.length ? r.vod : DEMO_VOD);
        setCfg((p) => ({ ...p, lastSyncedAt: syncedAt }));
        setStatus(`${loaded.length} Sender, ${r.movieCount} Filme & ${r.seriesCount} Serien komplett geladen`);
      }
      setGroup('Alle');
    } catch (e) {
      setStatus('Fehler: ' + (e as Error).message + ' (evtl. CORS – Server muss Browser-Zugriff erlauben)');
    }
    setLoading(false);
  };

  const vodOfType = (t: 'movie' | 'series') => vod.filter((v) => v.type === t);
  const genres = (t: 'movie' | 'series') => ['Alle', ...Array.from(new Set(vodOfType(t).map((v) => v.genre)))];

  const [heroIdx, setHeroIdx] = useState(0);

  const Poster = ({ v, rank }: { v: VodItem; rank?: number }) => (
    <button onClick={() => openDetail(v)} className={`poster-card text-left active:scale-95 transition-transform ${rank != null ? 'w-[126px] shrink-0' : ''}`}>
      <div
        className="aspect-[2/3] rounded-2xl overflow-hidden relative flex flex-col justify-end p-2.5"
        style={{ background: v.gradient || 'linear-gradient(160deg,#3a3a4a,#15151c)' }}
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
      </div>
      {rank == null && (
        <div className="mt-1.5 text-xs text-white/75 truncate px-0.5 font-medium">{v.title}</div>
      )}
    </button>
  );

  const VodTab = ({ t }: { t: 'movie' | 'series' }) => {
    const items = vodOfType(t);
    const heroList = items.slice(0, 6);
    const heroItem = heroList[heroIdx % Math.max(1, heroList.length)];
    const top10 = [...items].sort((a, b) => (parseFloat(b.rating) || 0) - (parseFloat(a.rating) || 0)).slice(0, 10);
    const plural = t === 'series' ? 'Serien' : 'Filme';
    const singular = t === 'series' ? 'Serie' : 'Film';

    return (
      <div className="space-y-5 pb-4">
        {/* Hero Showcase Banner (IMG_5048–5050) */}
        {genre === 'Alle' && heroItem && (
          <div
            className="relative mx-4 rounded-3xl overflow-hidden border border-white/15 px-5 py-7 flex flex-col items-center text-center gap-2"
            style={{ background: heroItem.gradient || 'linear-gradient(160deg,#2d2d3d,#0a0a0d)' }}
          >
            {heroItem.posterUrl && (
              <img src={heroItem.posterUrl} alt="" className="absolute inset-0 w-full h-full object-cover opacity-40" />
            )}
            <div className="absolute inset-0 bg-linear-to-b from-black/25 via-black/60 to-black/95" />
            <div className="relative z-10 flex flex-col items-center gap-2 w-full">
              <span className="text-[10px] font-semibold px-2.5 py-0.5 rounded-full bg-white/15 border border-white/25">
                {t === 'series' ? 'Neue Folge' : 'Neu'}
              </span>
              <h2 className="text-3xl font-black uppercase tracking-tight leading-none">{heroItem.title}</h2>
              <p className="text-xs text-white/75">{singular} · {heroItem.genre} · {heroItem.year}</p>
              {heroItem.synopsis && (
                <p className="text-xs text-white/70 line-clamp-2 max-w-xs">{heroItem.synopsis}</p>
              )}
              <div className="flex items-center gap-2.5 mt-1.5">
                <button
                  onClick={() => openDetail(heroItem)}
                  className="px-5 py-2.5 rounded-full bg-white text-black text-sm font-semibold flex items-center gap-1.5 active:scale-95 transition-transform"
                >
                  <Play size={16} fill="currentColor" /> {t === 'series' ? 'Wiedergeben' : 'Weitere Infos'}
                </button>
                <button
                  onClick={() => openDetail(heroItem)}
                  className="w-10 h-10 rounded-full bg-white/20 border border-white/25 flex items-center justify-center text-xl font-light"
                >
                  +
                </button>
              </div>
              {heroList.length > 1 && (
                <div className="flex items-center gap-1.5 mt-1.5">
                  {heroList.map((_, i) => (
                    <button
                      key={i}
                      onClick={() => setHeroIdx(i)}
                      className={`h-1.5 rounded-full transition-all ${i === heroIdx % heroList.length ? 'w-5 bg-white' : 'w-1.5 bg-white/35'}`}
                    />
                  ))}
                </div>
              )}
            </div>
          </div>
        )}

        {/* Genre Chips */}
        <div className="flex gap-2 overflow-x-auto no-scrollbar px-4">
          {genres(t).map((g) => (
            <button key={g} onClick={() => setGenre(g)} className={`chip ${genre === g ? 'pill-active' : ''}`}>
              {g}
            </button>
          ))}
        </div>

        {genre === 'Alle' ? (
          <>
            <section className="space-y-2.5">
              <div className="px-4">
                <h3 className="text-lg font-bold">{t === 'series' ? 'Must-See Serien ›' : 'Highlights ›'}</h3>
              </div>
              <div className="flex gap-3 overflow-x-auto no-scrollbar px-4 pb-1">
                {items.slice(0, 15).map((v) => (
                  <div key={`mhl_${v.id}`} className="w-[122px] shrink-0">
                    <Poster v={v} />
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
                  <Poster key={`mtop_${v.id}`} v={v} rank={i + 1} />
                ))}
              </div>
            </section>

            <section className="space-y-2.5">
              <div className="px-4">
                <h3 className="text-lg font-bold">Neue {plural} ›</h3>
              </div>
              <div className="flex gap-3 overflow-x-auto no-scrollbar px-4 pb-1">
                {[...items].sort((a, b) => (parseInt(b.year, 10) || 0) - (parseInt(a.year, 10) || 0)).slice(0, 15).map((v) => (
                  <div key={`mnew_${v.id}`} className="w-[122px] shrink-0">
                    <Poster v={v} />
                  </div>
                ))}
              </div>
            </section>
          </>
        ) : (
          <div className="grid grid-cols-2 gap-x-3 gap-y-4 px-4">
            {items
              .filter((v) => v.genre === genre)
              .map((v) => (
                <Poster key={v.id} v={v} />
              ))}
          </div>
        )}
      </div>
    );
  };

  const q = query.trim().toLowerCase();
  const results = q
    ? {
        ch: channels.filter((c) => c.name.toLowerCase().includes(q) || (c.show ?? '').toLowerCase().includes(q)),
        vod: vod.filter((v) => v.title.toLowerCase().includes(q)),
      }
    : null;

  const titles: Record<AppTab, string> = {
    live: 'Live TV',
    movies: 'Filme',
    series: 'Serien',
    search: 'Suche',
    settings: 'Mehr',
  };

  const hero = list[0];

  return (
    <div className="h-[100dvh] flex flex-col overflow-hidden">
      <header className="shrink-0 px-5 pb-2 flex items-end justify-between" style={{ paddingTop: 'max(14px, env(safe-area-inset-top))' }}>
        <h1 className="text-[34px] font-bold tracking-tight leading-none">{titles[tab]}</h1>
        <span className="text-white/60 text-sm pb-1 tabular-nums">{clock}</span>
      </header>

      <main className="flex-1 overflow-y-auto overscroll-contain pt-2" style={{ paddingBottom: 'calc(84px + env(safe-area-inset-bottom))' }}>
        {tab === 'live' && (
          <>
            <div className="sticky top-0 z-10 flex gap-2 overflow-x-auto no-scrollbar px-4 py-2 bg-[#0a0a0d]/80 backdrop-blur-xl">
              {groups.map((g) => (
                <button key={g} onClick={() => setGroup(g)} className={`chip ${group === g ? 'pill-active' : ''}`}>
                  {g}
                </button>
              ))}
            </div>
            <div className="px-4 py-2"><input aria-label="Sender filtern" className="field" placeholder="Sender filtern…" value={channelQuery} onChange={e => setChannelQuery(e.target.value)} /></div>
            {hero && (
              <button
                onClick={() => playChannel(hero)}
                className="glass mx-4 mt-2 mb-3 rounded-3xl p-5 w-[calc(100%-2rem)] text-left active:scale-[0.98] transition-transform"
              >
                <div className="text-[11px] uppercase tracking-widest text-white/60 mb-1">Jetzt live · {hero.name}</div>
                <div className="text-2xl font-bold leading-tight">{hero.show}</div>
                <div className="text-sm text-white/60 mt-1">{hero.timeRange}</div>
                <div className="btn-pill pill-active mt-4 w-full font-semibold">
                  <Play size={18} fill="currentColor" /> Ansehen
                </div>
              </button>
            )}
            <VirtualList items={list} rowHeight={92} listKey={group + channelQuery} className="px-4 h-[60dvh]" render={(c) => (
                <div className="glass rounded-2xl h-full flex items-stretch overflow-hidden">
                  <button onClick={() => playChannel(c)} className="flex-1 min-h-[64px] flex items-center gap-3 p-3 text-left active:bg-white/10 min-w-0">
                    <span className="w-9 text-center text-white/50 tabular-nums font-semibold">{c.number}</span>
                    <span className="min-w-0 flex-1">
                      <span className="block font-semibold truncate">{c.name}</span>
                      <span className="block text-sm text-white/60 truncate">{c.show}</span>
                      <span className="block h-1 mt-1.5 rounded-full bg-white/15 overflow-hidden">
                        <span className="block h-full bg-white" style={{ width: `${Math.max(0, Math.min(100, (c.progress ?? 0) * 100))}%` }} />
                      </span>
                    </span>
                  </button>
                  <button
                    aria-label="Favorit"
                    onClick={() => toggleFav(c.id)}
                    className="w-14 flex items-center justify-center active:bg-white/10"
                  >
                    <Star size={22} className={favs.has(c.id) ? 'text-yellow-300' : 'text-white/40'} fill={favs.has(c.id) ? 'currentColor' : 'none'} />
                  </button>
                </div>
              )} />
              {!list.length && <div className="text-center text-white/50 py-10">Keine Sender in dieser Gruppe.</div>}
          </>
        )}

        {tab === 'movies' && <VodTab t="movie" />}
        {tab === 'series' && <VodTab t="series" />}

        {tab === 'search' && (
          <div className="px-4">
            <input
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Sendungen, Filme und mehr"
              className="glass w-full rounded-2xl px-4 py-3 outline-hidden"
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
                          <button onClick={() => playChannel(c)} className="glass rounded-2xl w-full min-h-[56px] px-4 text-left active:bg-white/10">
                            <span className="font-semibold">{c.name}</span>
                            <span className="block text-sm text-white/60 truncate">{c.show}</span>
                          </button>
                        </li>
                      ))}
                    </ul>
                  </section>
                )}
                {results.vod.length > 0 && (
                  <section>
                    <h2 className="text-sm text-white/60 mb-2">Filme & Serien</h2>
                    <div className="grid grid-cols-2 gap-3">
                      {results.vod.map((v) => (
                        <Poster key={v.id} v={v} />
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
                <div>
                  <h2 className="font-semibold text-lg">Playlist bearbeiten &amp; Sync</h2>
                  <p className="text-xs text-white/60">
                    {channels.length} Sender · {vod.length} Filme/Serien
                  </p>
                </div>
                <button
                  onClick={() => loadPlaylist()}
                  disabled={loading}
                  className="chip text-xs font-semibold gap-1.5"
                >
                  <RefreshCw size={14} className={loading ? 'animate-spin' : ''} /> Sync
                </button>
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
                  <input className="field" inputMode="url" autoCapitalize="none" autoCorrect="off" placeholder="M3U-URL" value={cfg.m3uUrl} onChange={(e) => setCfg({ ...cfg, m3uUrl: e.target.value })} />
                  <input className="field" inputMode="url" autoCapitalize="none" autoCorrect="off" placeholder="EPG-URL (optional)" value={cfg.epgUrl} onChange={(e) => setCfg({ ...cfg, epgUrl: e.target.value })} />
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
              <button onClick={() => loadPlaylist()} disabled={loading} className="btn-pill pill-active w-full font-semibold">
                {loading ? 'Lädt komplette Playlist …' : 'Speichern & Komplett laden'}
              </button>
              {status && <p className="text-sm text-white/80">{status}</p>}
            </section>

            <section className="glass rounded-3xl p-4 space-y-3">
              <h2 className="font-semibold text-lg">Design &amp; Farbschema</h2>
              <div className="flex flex-wrap gap-2">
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

            <section className="glass rounded-3xl p-4">
              <h2 className="font-semibold text-lg mb-2">Gesten &amp; Bedienung</h2>
              <ul className="text-sm text-white/70 space-y-2">
                <li>👆 Tippen im Player: Steuerung ein/aus</li>
                <li>↕️ Im Live-Player nach oben/unten wischen: Sender wechseln</li>
                <li>📋 Listen-Symbol: Senderliste als Sheet</li>
                <li>⭐ Stern: Favorit (Gruppe „Favoriten“)</li>
                <li>🖼 PiP-Symbol: Bild-im-Bild</li>
              </ul>
            </section>

            <p className="text-center text-xs text-white/40 py-2 flex items-center justify-center gap-1">
              <Tv size={14} /> TiVi v1.1.0 · Multi-Design für iPhone
            </p>
          </div>
        )}
      </main>

      <nav
        className="glass-strong fixed bottom-0 inset-x-0 z-20 grid grid-cols-5 rounded-t-3xl"
        style={{ paddingBottom: 'env(safe-area-inset-bottom)' }}
      >
        {TABS.map((t) => (
          <button
            key={t.id}
            onClick={() => {
              setTab(t.id);
              setGenre('Alle');
            }}
            className={`min-h-[56px] flex flex-col items-center justify-center gap-0.5 text-[11px] ${tab === t.id ? 'text-white' : 'text-white/45'}`}
          >
            {t.icon}
            {t.label}
          </button>
        ))}
      </nav>

      {detail && (
        <div className="fixed inset-0 z-30 bg-[#0a0a0d] overflow-y-auto overscroll-contain" style={{ paddingBottom: 'env(safe-area-inset-bottom)' }}>
          <div className="h-56 relative" style={{ background: detail.gradient || 'linear-gradient(160deg,#3a3a4a,#15151c)' }}>
            <button aria-label="Zurück" onClick={() => setDetail(null)} className="btn-round glass absolute left-4" style={{ top: 'max(14px, env(safe-area-inset-top))' }}>
              <ChevronLeft size={24} />
            </button>
          </div>
          <div className="px-5 -mt-8 relative pb-10">
            <h2 className="text-3xl font-bold">{detail.title}</h2>
            <p className="text-white/60 text-sm mt-1">
              {detail.year} · {detail.genre} · {detail.quality} · {detail.durationOrSeasons}
            </p>
            <p className="text-white/80 mt-3 leading-relaxed">{detail.synopsis}</p>
            {detail.type === 'movie' ? (
              <button onClick={() => playVod(detail.title, detail.genre, detail.streamUrl ?? '')} className="btn-pill pill-active w-full mt-5 font-semibold">
                <Play size={18} fill="currentColor" /> Film abspielen
              </button>
            ) : (
              <ul className="mt-5 space-y-2">
                {(detail.episodes || []).map((e) => (
                  <li key={e.id}>
                    <button
                      onClick={() => playVod(`${detail.title} S${e.season}E${e.number}`, e.title, e.streamUrl || detail.streamUrl || '')}
                      className="glass rounded-2xl w-full min-h-[60px] px-4 flex items-center gap-3 text-left active:bg-white/10"
                    >
                      <Play size={18} />
                      <span className="flex-1 min-w-0">
                        <span className="block font-semibold truncate">
                          S{e.season}E{e.number} · {e.title}
                        </span>
                        <span className="text-sm text-white/60">{e.duration}</span>
                      </span>
                    </button>
                  </li>
                ))}
              </ul>
            )}
          </div>
        </div>
      )}

      {play && (
        <MobilePlayer
          {...play}
          groups={groups}
          group={group}
          channels={list}
          active={activeCh}
          favorites={favs}
          onSelectGroup={setGroup}
          onSelectChannel={playChannel}
          onZap={zap}
          onToggleFav={toggleFav}
          onClose={() => setPlay(null)}
        />
      )}
    </div>
  );
}
