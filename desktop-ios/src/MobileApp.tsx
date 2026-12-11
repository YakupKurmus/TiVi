import React, { useMemo, useState } from 'react';
import { ChevronLeft, Clapperboard, Film, Play, Radio, Search, Settings, Star, Tv } from 'lucide-react';
import { MobilePlayer } from './components/MobilePlayer';
import { loadXtream, parseM3u } from './parsers';
import { DEMO_CHANNELS, DEMO_VOD } from './sampleData';
import { AppTab, Channel, PlaylistConfig, PlaylistType, VodItem } from './types';
import { useClock } from './hooks';

const TABS: { id: AppTab; label: string; icon: React.ReactNode }[] = [
  { id: 'live', label: 'Live TV', icon: <Radio size={24} /> },
  { id: 'movies', label: 'Filme', icon: <Film size={24} /> },
  { id: 'series', label: 'Serien', icon: <Clapperboard size={24} /> },
  { id: 'search', label: 'Suche', icon: <Search size={24} /> },
  { id: 'settings', label: 'Mehr', icon: <Settings size={24} /> },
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
  const [channels, setChannels] = useState<Channel[]>(DEMO_CHANNELS);
  const [vod, setVod] = useState<VodItem[]>(DEMO_VOD);
  const [group, setGroup] = useState('Alle');
  const [genre, setGenre] = useState('Alle');
  const [query, setQuery] = useState('');
  const [favs, setFavs] = useState<Set<string>>(() => {
    try {
      return new Set(JSON.parse(localStorage.getItem('tivi_favs') || '[]'));
    } catch {
      return new Set();
    }
  });
  const [play, setPlay] = useState<PlayState | null>(null);
  const [activeCh, setActiveCh] = useState<Channel | null>(null);
  const [detail, setDetail] = useState<VodItem | null>(null);
  const [cfg, setCfg] = useState<PlaylistConfig>({
    type: 'demo',
    m3uUrl: '',
    epgUrl: '',
    xtreamHost: '',
    xtreamUser: '',
    xtreamPass: '',
  } as PlaylistConfig);
  const [status, setStatus] = useState('');
  const [loading, setLoading] = useState(false);

  const groups = useMemo(() => ['Alle', 'Favoriten', ...Array.from(new Set(channels.map((c) => c.group)))], [channels]);
  const list = useMemo(
    () =>
      channels.filter((c) =>
        group === 'Alle' ? true : group === 'Favoriten' ? favs.has(c.id) : c.group === group
      ),
    [channels, group, favs]
  );

  const toggleFav = (id: string) => {
    setFavs((prev) => {
      const n = new Set(prev);
      n.has(id) ? n.delete(id) : n.add(id);
      localStorage.setItem('tivi_favs', JSON.stringify([...n]));
      return n;
    });
  };

  const playChannel = (c: Channel) => {
    setActiveCh(c);
    setPlay({ url: c.streamUrl, title: c.name, subtitle: c.show ?? '', live: true });
  };

  const zap = (d: number) => {
    const l = list.length ? list : channels;
    const i = Math.max(0, l.findIndex((c) => c.id === activeCh?.id));
    playChannel(l[(i + d + l.length) % l.length]);
  };

  const playVod = (title: string, subtitle: string, url: string) => {
    setActiveCh(null);
    setPlay({ url, title, subtitle, live: false });
  };

  const loadPlaylist = async () => {
    setLoading(true);
    setStatus('Lade …');
    try {
      if (cfg.type === 'demo') {
        setChannels(DEMO_CHANNELS);
        setVod(DEMO_VOD);
        setStatus('Demo-Daten geladen');
      } else if (cfg.type === 'm3u') {
        const res = await fetch(cfg.m3uUrl.trim());
        const parsed = parseM3u(await res.text());
        if (!parsed.length) throw new Error('Keine Sender gefunden');
        setChannels(parsed);
        setStatus(`${parsed.length} Sender geladen`);
      } else {
        const r = await loadXtream(cfg);
        setChannels(r.channels);
        setVod(r.vod.length ? r.vod : DEMO_VOD);
        setStatus(`${r.channels.length} Sender & ${r.vod.length} Titel geladen`);
      }
      setGroup('Alle');
    } catch (e) {
      setStatus('Fehler: ' + (e as Error).message + ' (evtl. CORS – Server muss Browser-Zugriff erlauben)');
    }
    setLoading(false);
  };

  const vodOfType = (t: 'movie' | 'series') => vod.filter((v) => v.type === t);
  const genres = (t: 'movie' | 'series') => ['Alle', ...Array.from(new Set(vodOfType(t).map((v) => v.genre)))];

  const Poster = ({ v }: { v: VodItem }) => (
    <button onClick={() => setDetail(v)} className="poster-card text-left active:scale-95 transition-transform">
      <div
        className="aspect-[2/3] rounded-2xl p-3 flex flex-col justify-end"
        style={{ background: v.gradient || 'linear-gradient(160deg,#3a3a4a,#15151c)' }}
      >
        <div className="font-bold leading-tight text-[17px] drop-shadow">{v.title}</div>
      </div>
      <div className="mt-1.5 text-xs text-white/60 px-0.5">
        {v.year} · ★ {v.rating}
      </div>
    </button>
  );

  const VodTab = ({ t }: { t: 'movie' | 'series' }) => (
    <>
      <div className="flex gap-2 overflow-x-auto no-scrollbar px-4 pb-3">
        {genres(t).map((g) => (
          <button key={g} onClick={() => setGenre(g)} className={`chip ${genre === g ? 'pill-active' : ''}`}>
            {g}
          </button>
        ))}
      </div>
      <div className="grid grid-cols-2 gap-x-3 gap-y-4 px-4">
        {vodOfType(t)
          .filter((v) => genre === 'Alle' || v.genre === genre)
          .map((v) => (
            <Poster key={v.id} v={v} />
          ))}
      </div>
    </>
  );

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
            <ul className="px-4 space-y-2">
              {list.map((c) => (
                <li key={c.id} className="glass rounded-2xl flex items-stretch overflow-hidden">
                  <button onClick={() => playChannel(c)} className="flex-1 min-h-[64px] flex items-center gap-3 p-3 text-left active:bg-white/10 min-w-0">
                    <span className="w-9 text-center text-white/50 tabular-nums font-semibold">{c.number}</span>
                    <span className="min-w-0 flex-1">
                      <span className="block font-semibold truncate">{c.name}</span>
                      <span className="block text-sm text-white/60 truncate">{c.show}</span>
                      <span className="block h-1 mt-1.5 rounded-full bg-white/15 overflow-hidden">
                        <span className="block h-full bg-white" style={{ width: `${c.progress}%` }} />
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
                </li>
              ))}
              {!list.length && <li className="text-center text-white/50 py-10">Keine Sender in dieser Gruppe.</li>}
            </ul>
          </>
        )}

        {tab === 'movies' && <VodTab t="movie" />}
        {tab === 'series' && <VodTab t="series" />}

        {tab === 'search' && (
          <div className="px-4">
            <input
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Sender, Filme, Serien …"
              className="glass w-full rounded-2xl px-4 py-3 outline-none"
              type="search"
              enterKeyHint="search"
            />
            {results && (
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
              <h2 className="font-semibold text-lg">Playlist</h2>
              <div className="flex gap-2">
                {(['demo', 'm3u', 'xtream'] as PlaylistType[]).map((t) => (
                  <button key={t} onClick={() => setCfg({ ...cfg, type: t })} className={`chip flex-1 justify-center ${cfg.type === t ? 'pill-active' : ''}`}>
                    {t === 'demo' ? 'Demo' : t === 'm3u' ? 'M3U' : 'Xtream'}
                  </button>
                ))}
              </div>
              {cfg.type === 'm3u' && (
                <input className="field" inputMode="url" autoCapitalize="none" autoCorrect="off" placeholder="M3U-URL" value={cfg.m3uUrl} onChange={(e) => setCfg({ ...cfg, m3uUrl: e.target.value })} />
              )}
              {cfg.type === 'xtream' && (
                <>
                  <input className="field" inputMode="url" autoCapitalize="none" autoCorrect="off" placeholder="Server (http://host:port)" value={cfg.xtreamHost} onChange={(e) => setCfg({ ...cfg, xtreamHost: e.target.value })} />
                  <input className="field" autoCapitalize="none" autoCorrect="off" placeholder="Benutzername" value={cfg.xtreamUser} onChange={(e) => setCfg({ ...cfg, xtreamUser: e.target.value })} />
                  <input className="field" type="password" placeholder="Passwort" value={cfg.xtreamPass} onChange={(e) => setCfg({ ...cfg, xtreamPass: e.target.value })} />
                </>
              )}
              <button onClick={loadPlaylist} disabled={loading} className="btn-pill pill-active w-full font-semibold">
                {loading ? 'Lade …' : 'Playlist laden'}
              </button>
              {status && <p className="text-sm text-white/70">{status}</p>}
            </section>

            <section className="glass rounded-3xl p-4">
              <h2 className="font-semibold text-lg mb-2">Gesten & Bedienung</h2>
              <ul className="text-sm text-white/70 space-y-2">
                <li>👆 Tippen im Player: Steuerung ein/aus</li>
                <li>↕️ Im Live-Player nach oben/unten wischen: Sender wechseln</li>
                <li>📋 Listen-Symbol: Senderliste als Sheet</li>
                <li>⭐ Stern: Favorit (Gruppe „Favoriten“)</li>
                <li>🖼 PiP-Symbol: Bild-im-Bild</li>
              </ul>
            </section>

            <p className="text-center text-xs text-white/40 py-2 flex items-center justify-center gap-1">
              <Tv size={14} /> TiVi v1.0.0 · Apple-TV-Design für iPhone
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
