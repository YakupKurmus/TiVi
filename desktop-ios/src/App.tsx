import React, { useEffect, useMemo, useRef, useState } from 'react';
import { Bell, Film, Play, Plus, Radio, Search, Settings, Star, Tv } from 'lucide-react';
import { VideoPlayer } from './components/VideoPlayer';
import { loadXtream, parseM3u } from './parsers';
import { DEMO_CHANNELS, DEMO_VOD } from './sampleData';
import {
  AppTab,
  Channel,
  DEFAULT_REMOTE_BINDINGS,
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
  clock24: boolean;
  compact: boolean;
}
const DEFAULT_SETTINGS: AppSettings = { startTab: 'live', autoLoad: true, rememberChannel: true, clock24: true, compact: false };
const loadJson = <T,>(key: string, fallback: T): T => {
  try {
    const raw = localStorage.getItem(key);
    return raw ? { ...fallback, ...JSON.parse(raw) } : fallback;
  } catch {
    return fallback;
  }
};
const SHORTCUTS: [string, string][] = [
  ['Strg/⌘ + 1 … 5', 'Zwischen Live TV, Filme, Serien, Suche, Einstellungen wechseln'],
  ['Strg/⌘ + K  oder  /', 'Suche öffnen'],
  ['Esc', 'Detailseite schließen / Player verlassen'],
  ['Enter · Leertaste', 'Im Player: Senderliste (frei belegbar)'],
  ['▲ ▼', 'Im Player: Sender wechseln'],
  ['F', 'Favorit setzen'],
  ['P', 'Bild-in-Bild'],
  ['M', 'Einstellungen öffnen']
];

export function App() {
  const [settings, setSettings] = useState<AppSettings>(() => loadJson('tivi_settings', DEFAULT_SETTINGS));
  const [tab, setTab] = useState<AppTab>(() => loadJson('tivi_settings', DEFAULT_SETTINGS).startTab);
  const searchRef = useRef<HTMLInputElement>(null);
  const [channels, setChannels] = useState<Channel[]>(DEMO_CHANNELS);
  const [vodItems, setVodItems] = useState<VodItem[]>(DEMO_VOD);
  const [group, setGroup] = useState<string>('Deutschland');
  const [selectedChannel, setSelectedChannel] = useState<Channel | null>(DEMO_CHANNELS[0]);
  const [playerState, setPlayerState] = useState<{ open: boolean; url: string; title: string; subtitle: string }>({
    open: false,
    url: '',
    title: '',
    subtitle: ''
  });
  const [favorites, setFavorites] = useState<Set<string>>(() => {
    try {
      const raw = localStorage.getItem('tivi_favs');
      return raw ? new Set(JSON.parse(raw)) : new Set(['ard', 'zdf', 'sport1']);
    } catch {
      return new Set(['ard', 'zdf', 'sport1']);
    }
  });
  const [vodGenre, setVodGenre] = useState<string>('Alle');
  const [vodDetail, setVodDetail] = useState<VodItem | null>(null);
  const [search, setSearch] = useState<string>('');
  const [settingsSection, setSettingsSection] = useState<'playlist' | 'general' | 'remote' | 'keys' | 'about'>('playlist');
  const [remoteContext, setRemoteContext] = useState<RemoteContext>('Player');
  const [remoteBindings, setRemoteBindings] = useState<Record<RemoteContext, RemoteBinding[]>>(() => {
    try {
      const saved = localStorage.getItem('tivi_remote');
      return saved ? JSON.parse(saved) : DEFAULT_REMOTE_BINDINGS;
    } catch {
      return DEFAULT_REMOTE_BINDINGS;
    }
  });
  const [playlist, setPlaylist] = useState<PlaylistConfig>(() =>
    loadJson<PlaylistConfig>('tivi_playlist', { type: 'demo', m3uUrl: '', epgUrl: '', xtreamHost: '', xtreamUser: '', xtreamPass: '' })
  );
  const [status, setStatus] = useState<string>('');
  const [loading, setLoading] = useState(false);
  const [showReminder, setShowReminder] = useState(false);
  const [clock, setClock] = useState(() => new Date().toLocaleTimeString('de-DE', { hour: '2-digit', minute: '2-digit', hour12: !loadJson('tivi_settings', DEFAULT_SETTINGS).clock24 }));

  useEffect(() => {
    const id = setInterval(() => {
      setClock(new Date().toLocaleTimeString('de-DE', { hour: '2-digit', minute: '2-digit', hour12: !loadJson('tivi_settings', DEFAULT_SETTINGS).clock24 }));
    }, 15000);
    return () => clearInterval(id);
  }, []);

  useEffect(() => {
    localStorage.setItem('tivi_settings', JSON.stringify(settings));
  }, [settings]);

  useEffect(() => {
    localStorage.setItem('tivi_playlist', JSON.stringify(playlist));
  }, [playlist]);

  // Auto-load last playlist + last channel on start
  useEffect(() => {
    if (settings.autoLoad && playlist.type !== 'demo') handleLoadPlaylist();
    if (settings.rememberChannel) {
      const last = localStorage.getItem('tivi_last_channel');
      const found = DEMO_CHANNELS.find((c) => c.id === last);
      if (found) setSelectedChannel(found);
    }
  }, []);

  // Global keyboard shortcuts (Desktop)
  useEffect(() => {
    if (playerState.open) return;
    const h = (e: KeyboardEvent) => {
      const el = e.target as HTMLElement | null;
      const typing = !!el && ['INPUT', 'TEXTAREA'].includes(el.tagName);
      const mod = e.ctrlKey || e.metaKey;
      const order: AppTab[] = ['live', 'movies', 'series', 'search', 'settings'];
      if (mod && /^[1-5]$/.test(e.key)) {
        e.preventDefault();
        setTab(order[Number(e.key) - 1]);
        setVodDetail(null);
      } else if ((mod && e.key.toLowerCase() === 'k') || (!typing && e.key === '/')) {
        e.preventDefault();
        setTab('search');
        setVodDetail(null);
        setTimeout(() => searchRef.current?.focus(), 30);
      } else if (e.key === 'Escape') {
        if (typing) el?.blur();
        else setVodDetail(null);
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
    localStorage.setItem('tivi_remote', JSON.stringify(remoteBindings));
  }, [remoteBindings]);

  const groups = useMemo(() => {
    const dynamic = Array.from(new Set(channels.map((c) => c.group)));
    return ['Favoriten', 'Alle Sender', ...dynamic];
  }, [channels]);

  const filteredChannels = useMemo(() => {
    if (group === 'Favoriten') return channels.filter((c) => favorites.has(c.id));
    if (group === 'Alle Sender') return channels;
    return channels.filter((c) => c.group === group);
  }, [channels, group, favorites]);

  const toggleFav = (id: string) => {
    setFavorites((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  };

  const openChannel = (ch: Channel) => {
    setSelectedChannel(ch);
    localStorage.setItem('tivi_last_channel', ch.id);
    setPlayerState({
      open: true,
      url: ch.streamUrl,
      title: ch.name,
      subtitle: ch.show ? `${ch.show} • ${ch.timeRange || 'Live'}` : ch.group
    });
  };

  const zapChannel = (delta: number) => {
    const list = filteredChannels.length ? filteredChannels : channels;
    if (!list.length) return;
    const idx = Math.max(0, list.findIndex((c) => c.id === selectedChannel?.id));
    const next = list[(idx + delta + list.length) % list.length];
    openChannel(next);
  };

  const handleLoadPlaylist = async () => {
    setLoading(true);
    setStatus('');
    try {
      if (playlist.type === 'demo') {
        setChannels(DEMO_CHANNELS);
        setVodItems(DEMO_VOD);
        setGroup('Deutschland');
        setStatus('Demo-Inhalte geladen');
      } else if (playlist.type === 'm3u') {
        const res = await fetch(playlist.m3uUrl.trim());
        const text = await res.text();
        const parsed = parseM3u(text);
        if (!parsed.length) throw new Error('Keine Sender in der M3U gefunden');
        setChannels(parsed);
        setGroup(parsed[0].group);
        setSelectedChannel(parsed[0]);
        setStatus(`${parsed.length} Sender aus M3U geladen`);
      } else {
        const { channels: live, vod } = await loadXtream(playlist);
        setChannels(live);
        setVodItems(vod.length ? vod : DEMO_VOD);
        if (live[0]) {
          setGroup(live[0].group);
          setSelectedChannel(live[0]);
        }
        setStatus(`${live.length} Sender & ${vod.length} Filme geladen`);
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
    return (
      <VideoPlayer
        streamUrl={playerState.url}
        title={playerState.title}
        subtitle={playerState.subtitle}
        groups={groups}
        selectedGroup={group}
        channels={filteredChannels}
        activeChannel={selectedChannel}
        favorites={favorites}
        showReminder={showReminder}
        onSelectGroup={setGroup}
        onSelectChannel={openChannel}
        onZap={zapChannel}
        onToggleFavorite={toggleFav}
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
    { id: 'live', label: 'Live TV', icon: <LiveIcon className="w-3.5 h-3.5" /> },
    { id: 'movies', label: 'Filme', icon: <Film className="w-3.5 h-3.5" /> },
    { id: 'series', label: 'Serien', icon: <Tv className="w-3.5 h-3.5" /> },
    { id: 'search', label: 'Suche', icon: <Search className="w-3.5 h-3.5" /> },
    { id: 'settings', label: 'Einstellungen', icon: <Settings className="w-3.5 h-3.5" /> }
  ];

  return (
    <div className={`h-full flex flex-col ${settings.compact ? 'gap-2 text-[13px]' : 'gap-4'} safe-pad overflow-hidden`}>
      {/* Top Apple TV floating glass pill nav bar */}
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

        <span className="text-sm font-medium text-white/75 tabular-nums" title="Strg/⌘+K = Suche">{clock}</span>
      </header>

      <main className="flex-1 min-h-0 flex flex-col overflow-hidden">
        {vodDetail ? (
          <div className={`glass rounded-3xl p-7 flex-1 flex flex-col justify-between bg-gradient-to-br ${vodDetail.gradient} overflow-y-auto`}>
            <div className="flex items-center gap-2.5">
              <button onClick={() => setVodDetail(null)} className="px-4 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-xs font-semibold transition cursor-pointer">
                ← Zurück
              </button>
              <span className="px-2 py-0.5 rounded bg-white/15 text-[11px] font-semibold">
                {vodDetail.type === 'series' ? 'SERIE' : 'FILM'}
              </span>
              <span className="px-2 py-0.5 rounded bg-white/15 text-[11px] font-semibold">{vodDetail.quality}</span>
            </div>

            <div className="max-w-2xl space-y-3 my-6">
              <h1 className="text-4xl font-bold tracking-tight">{vodDetail.title}</h1>
              <p className="text-sm text-white/75">{vodDetail.year} • {vodDetail.durationOrSeasons} • {vodDetail.genre} • ★ {vodDetail.rating}</p>
              <p className="text-sm text-white/80 leading-relaxed">{vodDetail.synopsis}</p>
              <div className="flex gap-3 pt-2">
                <button
                  onClick={() => {
                    const ep = vodDetail.episodes?.[0];
                    const url = ep?.streamUrl || vodDetail.streamUrl;
                    if (url) {
                      setPlayerState({
                        open: true,
                        url,
                        title: vodDetail.title,
                        subtitle: ep ? `S${ep.season} E${ep.number} • ${ep.title}` : vodDetail.genre
                      });
                    }
                  }}
                  className="px-5 py-2 rounded-full bg-white text-black text-sm font-semibold flex items-center gap-1.5 cursor-pointer"
                >
                  <Play className="w-4 h-4 fill-black" /> Abspielen
                </button>
                <button className="px-5 py-2 rounded-full bg-white/15 hover:bg-white/25 text-sm font-semibold flex items-center gap-1.5 cursor-pointer">
                  <Plus className="w-4 h-4" /> Merkliste
                </button>
              </div>
            </div>

            {vodDetail.episodes && (
              <div>
                <div className="text-sm font-semibold mb-2">Staffel 1</div>
                <div className="grid grid-cols-2 md:grid-cols-4 gap-3">
                  {vodDetail.episodes.map((ep) => (
                    <button
                      key={ep.id}
                      onClick={() =>
                        setPlayerState({
                          open: true,
                          url: ep.streamUrl,
                          title: vodDetail.title,
                          subtitle: `S${ep.season} E${ep.number} • ${ep.title}`
                        })
                      }
                      className="glass rounded-2xl p-3.5 text-left tv-tile transition cursor-pointer"
                    >
                      <div className="flex justify-between text-[11px] mb-1.5">
                        <span className="px-1.5 py-0.5 rounded bg-white/15 font-semibold">E{ep.number}</span>
                        <span className="opacity-70">{ep.duration}</span>
                      </div>
                      <div className="text-sm font-semibold truncate">{ep.title}</div>
                      {ep.progress > 0 && (
                        <div className="w-full h-1 rounded-full bg-white/20 mt-2 overflow-hidden">
                          <div className="h-full bg-white" style={{ width: `${Math.round(ep.progress * 100)}%` }} />
                        </div>
                      )}
                    </button>
                  ))}
                </div>
              </div>
            )}
          </div>
        ) : tab === 'live' ? (
          <div className="grid grid-cols-1 md:grid-cols-[210px_1fr] gap-4 flex-1 min-h-0">
            <aside className="glass rounded-3xl p-3 flex md:flex-col gap-1 overflow-auto">
              {groups.map((g) => (
                <button
                  key={g}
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
                    <div className="text-xs text-white/70">{activeCh?.show}</div>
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
                    <button onClick={() => activeCh && openChannel(activeCh)} className="px-4 py-1.5 rounded-full bg-white text-black text-xs font-semibold flex items-center gap-1 cursor-pointer">
                      <Play className="w-3.5 h-3.5 fill-black" /> Vollbild
                    </button>
                    {activeCh && (
                      <button onClick={() => toggleFav(activeCh.id)} className="px-4 py-1.5 rounded-full bg-white/15 hover:bg-white/25 text-xs font-semibold flex items-center gap-1 cursor-pointer">
                        <Star className={`w-3.5 h-3.5 ${favorites.has(activeCh.id) ? 'fill-yellow-400 text-yellow-400' : ''}`} />
                        {favorites.has(activeCh.id) ? 'Favorit' : 'Merken'}
                      </button>
                    )}
                  </div>
                </div>
              </div>

              <div className="glass rounded-3xl p-3 space-y-2 flex-1 overflow-y-auto min-h-0">
                {filteredChannels.map((ch) => (
                  <div key={ch.id} className="flex items-center gap-2">
                    <button
                      onClick={() => setSelectedChannel(ch)}
                      className="w-[180px] shrink-0 text-left px-3 py-2.5 rounded-2xl bg-white/10 border border-white/15 flex items-center gap-2 tv-tile transition cursor-pointer"
                    >
                      <span className="text-xs opacity-60 w-5">{ch.number}</span>
                      <span className="text-xs font-semibold truncate flex-1">{ch.name}</span>
                      {favorites.has(ch.id) && <Star className="w-3 h-3 fill-yellow-400 text-yellow-400 shrink-0" />}
                    </button>
                    <button
                      onClick={() => openChannel(ch)}
                      className={`flex-1 text-left px-4 py-2 rounded-2xl transition cursor-pointer ${
                        ch.id === activeCh?.id ? 'pill-active' : 'bg-white/10 border border-white/10 tv-tile'
                      }`}
                    >
                      <div className="text-xs font-semibold truncate">{ch.show || ch.name}</div>
                      <div className="text-[11px] opacity-65">{ch.timeRange || 'Live'}</div>
                    </button>
                    {ch.nextShow && (
                      <div className="hidden lg:block w-48 px-3 py-2 rounded-2xl bg-white/5 border border-white/10">
                        <div className="text-xs text-white/80 truncate">{ch.nextShow}</div>
                        <div className="text-[11px] text-white/45">{ch.nextTime}</div>
                      </div>
                    )}
                  </div>
                ))}
              </div>
            </div>
          </div>
        ) : tab === 'movies' || tab === 'series' ? (
          <VodView
            type={tab === 'movies' ? 'movie' : 'series'}
            items={vodItems}
            genre={vodGenre}
            onGenre={setVodGenre}
            onOpen={setVodDetail}
          />
        ) : tab === 'search' ? (
          <div className="space-y-4 flex-1 overflow-y-auto">
            <input
              ref={searchRef}
              autoFocus
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Sender, Filme oder Serien suchen…"
              className="w-full max-w-xl px-4 py-2.5 rounded-2xl glass text-sm outline-none focus:border-white sticky top-0 z-10"
            />
            <div>
              <h3 className="text-sm font-semibold mb-2 text-white/80">Live-Sender</h3>
              <div className="flex flex-wrap gap-2.5">
                {channels.filter((c) => !search || c.name.toLowerCase().includes(search.toLowerCase())).slice(0, 40).map((c) => (
                  <button key={c.id} onClick={() => openChannel(c)} className="glass rounded-2xl px-4 py-3 text-left tv-tile transition cursor-pointer">
                    <div className="text-sm font-semibold">{c.name}</div>
                    <div className="text-xs opacity-65">{c.group} • {c.badge}</div>
                  </button>
                ))}
              </div>
            </div>
            <div>
              <h3 className="text-sm font-semibold mb-2 text-white/80">Filme & Serien</h3>
              <div className="grid grid-cols-2 sm:grid-cols-4 md:grid-cols-5 gap-4">
                {vodItems.filter((v) => !search || v.title.toLowerCase().includes(search.toLowerCase())).map((v) => (
                  <button key={v.id} onClick={() => setVodDetail(v)} className={`poster-card rounded-2xl p-4 aspect-[2/3] border border-white/15 bg-gradient-to-b ${v.gradient} flex flex-col justify-between text-left cursor-pointer`}>
                    <span className="text-[10px] px-2 py-0.5 rounded bg-white/15 font-semibold self-start">{v.quality}</span>
                    <div className="text-sm font-bold uppercase">{v.title}</div>
                  </button>
                ))}
              </div>
            </div>
          </div>
        ) : (
          <div className="grid grid-cols-1 md:grid-cols-[230px_1fr] gap-4 flex-1 min-h-0">
            <aside className="glass rounded-3xl p-3 flex md:flex-col gap-1">
              <div className="hidden md:block text-[11px] font-semibold text-white/45 px-3 py-1">EINSTELLUNGEN</div>
              {([
                ['playlist', 'Wiedergabelisten'],
                ['general', 'Allgemein'],
                ['remote', 'Fernbedienung'],
                ['keys', 'Tastenkürzel'],
                ['about', 'Über TiVi']
              ] as const).map(([id, label]) => (
                <button
                  key={id}
                  onClick={() => setSettingsSection(id)}
                  className={`text-left px-3.5 py-2.5 rounded-2xl text-sm font-medium transition cursor-pointer ${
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
                  <h2 className="text-2xl font-semibold">Playlist hinzufügen</h2>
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

                  {playlist.type === 'm3u' && (
                    <div className="space-y-3">
                      <input
                        value={playlist.m3uUrl}
                        onChange={(e) => setPlaylist((p) => ({ ...p, m3uUrl: e.target.value }))}
                        placeholder="https://beispiel.de/playlist.m3u"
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
                    </div>
                  )}

                  <div className="flex flex-wrap items-center gap-3 pt-1">
                    <button onClick={handleLoadPlaylist} disabled={loading} className="px-5 py-2 rounded-full bg-white text-black text-sm font-semibold cursor-pointer">
                      {loading ? 'Lädt…' : 'Speichern & Laden'}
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
                  {status && <div className="text-xs text-white/85">{status}</div>}
                </div>
              )}

              {settingsSection === 'general' && (
                <div className="space-y-3 max-w-2xl">
                  <h2 className="text-2xl font-semibold">Allgemein</h2>
                  <div className="glass rounded-2xl p-4 flex items-center justify-between gap-3">
                    <span className="text-sm font-medium">Start-Bereich</span>
                    <select
                      value={settings.startTab}
                      onChange={(e) => setSettings((v) => ({ ...v, startTab: e.target.value as AppTab }))}
                      className="bg-white/10 rounded-full px-3 py-1.5 text-xs outline-none"
                    >
                      {tabs.map((t) => (
                        <option key={t.id} value={t.id} className="text-black">{t.label}</option>
                      ))}
                    </select>
                  </div>
                  {([
                    ['autoLoad', 'Letzte Playlist beim Start automatisch laden'],
                    ['rememberChannel', 'Zuletzt gesehenen Sender merken'],
                    ['clock24', '24-Stunden-Uhr'],
                    ['compact', 'Kompakte Darstellung (mehr Inhalt, kleinere Abstände)']
                  ] as [keyof AppSettings, string][]).map(([key, label]) => (
                    <button
                      key={key}
                      onClick={() => setSettings((v) => ({ ...v, [key]: !v[key] }))}
                      className="w-full glass rounded-2xl p-4 flex items-center justify-between text-left tv-tile transition cursor-pointer"
                    >
                      <span className="text-sm font-medium">{label}</span>
                      <span className={`w-11 h-6 rounded-full p-0.5 transition ${settings[key] ? 'bg-white' : 'bg-white/20'}`}>
                        <span className={`block w-5 h-5 rounded-full transition ${settings[key] ? 'translate-x-5 bg-black' : 'bg-white'}`} />
                      </span>
                    </button>
                  ))}
                  <div className="flex flex-wrap gap-2 pt-2">
                    <button
                      onClick={() => { setFavorites(new Set()); setStatus('Favoriten gelöscht'); }}
                      className="px-4 py-2 rounded-full bg-white/15 hover:bg-white/25 text-xs font-semibold cursor-pointer"
                    >
                      Favoriten löschen
                    </button>
                    <button
                      onClick={() => {
                        if (!confirm('Alle Einstellungen zurücksetzen?')) return;
                        ['tivi_settings', 'tivi_playlist', 'tivi_remote', 'tivi_favs', 'tivi_last_channel'].forEach((k) => localStorage.removeItem(k));
                        location.reload();
                      }}
                      className="px-4 py-2 rounded-full bg-red-500/30 hover:bg-red-500/50 text-xs font-semibold cursor-pointer"
                    >
                      Alles zurücksetzen
                    </button>
                  </div>
                  {status && <div className="text-xs text-white/70">{status}</div>}
                </div>
              )}

              {settingsSection === 'keys' && (
                <div className="space-y-3 max-w-2xl">
                  <h2 className="text-2xl font-semibold">Tastenkürzel</h2>
                  {SHORTCUTS.map(([k, d]) => (
                    <div key={k} className="glass rounded-2xl px-4 py-3 flex items-center justify-between gap-4">
                      <span className="text-xs font-bold px-2.5 py-1 rounded-lg bg-white/15 whitespace-nowrap">{k}</span>
                      <span className="text-sm text-white/80 text-right">{d}</span>
                    </div>
                  ))}
                </div>
              )}

              {settingsSection === 'remote' && (
                <div className="space-y-4">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div>
                      <h2 className="text-2xl font-semibold">Fernbedienung / Tastenbelegung</h2>
                      <p className="text-xs text-white/60">Klicke auf eine Taste, um die Aktion zu wechseln (wird lokal gespeichert)</p>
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
                </div>
              )}

              {settingsSection === 'about' && (
                <div className="space-y-3 max-w-2xl">
                  <h2 className="text-2xl font-semibold">TiVi Multi-Plattform (v1.0.0)</h2>
                  <p className="text-sm text-white/75 leading-relaxed">
                    Läuft nativ auf <strong>Windows</strong> &amp; <strong>macOS</strong> (Electron Desktop-App) sowie auf <strong>iPhone &amp; iPad (iOS)</strong> als installierbare Web-App (Safari → Teilen → Zum Home-Bildschirm) – im identischen Apple-TV-(tvOS)-Milchglas-Design wie die Android-TV-Version.
                  </p>
                </div>
              )}
            </section>
          </div>
        )}
      </main>
    </div>
  );
}

const VodView: React.FC<{
  type: 'movie' | 'series';
  items: VodItem[];
  genre: string;
  onGenre: (g: string) => void;
  onOpen: (v: VodItem) => void;
}> = ({ type, items, genre, onGenre, onOpen }) => {
  const byType = useMemo(() => items.filter((v) => v.type === type), [items, type]);
  const genres = useMemo(() => ['Alle', ...Array.from(new Set(byType.map((v) => v.genre)))], [byType]);
  const shown = genre === 'Alle' ? byType : byType.filter((v) => v.genre === genre);

  return (
    <div className="flex flex-col gap-4 flex-1 min-h-0">
      <div className="flex flex-wrap gap-2 shrink-0">
        {genres.map((g) => (
          <button
            key={g}
            onClick={() => onGenre(g)}
            className={`px-4 py-1.5 rounded-full text-xs font-medium cursor-pointer ${
              genre === g ? 'pill-active' : 'glass text-white/75 hover:text-white'
            }`}
          >
            {g}
          </button>
        ))}
      </div>
      <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-5 gap-4 overflow-y-auto pr-1 pb-4">
        {shown.map((item) => (
          <button key={item.id} onClick={() => onOpen(item)} className="text-left cursor-pointer">
            <div className={`poster-card aspect-[2/3] rounded-2xl border border-white/15 bg-gradient-to-b ${item.gradient} p-4 flex flex-col justify-between`}>
              <span className="self-start text-[10px] px-2 py-0.5 rounded bg-white/15 font-semibold">{item.quality}</span>
              <div className="text-base font-bold uppercase leading-snug">{item.title}</div>
            </div>
            <div className="mt-2 text-sm font-semibold truncate">{item.title}</div>
            <div className="text-xs text-white/55">★ {item.rating} • {item.year} • {item.genre}</div>
          </button>
        ))}
      </div>
    </div>
  );
};

export default App;
