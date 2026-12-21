import React, { useEffect, useMemo, useState } from 'react';
import { Bookmark, Check, ChevronDown, Clock, Flame, Heart, Play, Plus, Radio, Sparkles, Star, Tv } from 'lucide-react';
import { Channel, VodItem } from '../types';
import {
  WatchHistoryState,
  buildContinueWatching,
  buildNewestItems,
  buildPopularItems,
  buildRecommendations,
  buildTop10Items
} from '../history';

interface HomeDashboardProps {
  channels: Channel[];
  vodItems: VodItem[];
  favorites: Set<string>;
  watchlist: Set<string>;
  history: WatchHistoryState;
  mobile?: boolean;
  onPlayChannel: (ch: Channel) => void;
  onOpenVod: (item: VodItem) => void;
  onToggleWatchlist: (id: string) => void;
  onToggleFavorite: (id: string) => void;
  onOpenChannelGroup?: (group: string) => void;
  onGoToTab?: (tab: 'live' | 'movies' | 'series' | 'search') => void;
}

const ShelfHeader: React.FC<{
  title: string;
  subtitle?: string;
  icon?: React.ReactNode;
  actionLabel?: string;
  onAction?: () => void;
  mobile?: boolean;
}> = ({ title, subtitle, icon, actionLabel, onAction, mobile }) => (
  <div className={`flex items-end justify-between gap-2 mb-2.5 ${mobile ? 'px-4' : ''}`}>
    <div className="min-w-0">
      <h2 className={`${mobile ? 'text-lg' : 'text-xl'} font-bold tracking-tight flex items-center gap-1.5`}>
        {icon && <span className="accent-text shrink-0">{icon}</span>}
        <span className="truncate">{title}</span>
        <span className="text-white/35 font-normal">›</span>
      </h2>
      {subtitle && <p className="text-xs text-white/55 truncate mt-0.5">{subtitle}</p>}
    </div>
    {actionLabel && onAction && (
      <button
        onClick={onAction}
        className="text-xs font-medium text-white/65 hover:text-white transition shrink-0 cursor-pointer"
      >
        {actionLabel}
      </button>
    )}
  </div>
);

export const HomeDashboard: React.FC<HomeDashboardProps> = ({
  channels,
  vodItems,
  favorites,
  watchlist,
  history,
  mobile = false,
  onPlayChannel,
  onOpenVod,
  onToggleWatchlist,
  onToggleFavorite,
  onOpenChannelGroup,
  onGoToTab
}) => {
  const heroItems = useMemo(() => {
    const featured = [...vodItems].sort(
      (a, b) => (parseFloat(b.rating) || 0) - (parseFloat(a.rating) || 0)
    );
    return featured.slice(0, 8);
  }, [vodItems]);

  const [heroIdx, setHeroIdx] = useState(0);
  const [liveFilter, setLiveFilter] = useState<'recent' | 'favorites' | 'all'>('recent');
  const [recentVodFilter, setRecentVodFilter] = useState<'movie' | 'series'>('movie');

  useEffect(() => {
    if (mobile || heroItems.length <= 1) return;
    const id = setInterval(() => setHeroIdx((i) => (i + 1) % heroItems.length), 7000);
    return () => clearInterval(id);
  }, [heroItems.length, mobile]);

  const hero = heroItems[heroIdx % Math.max(1, heroItems.length)];

  const favoriteChannels = useMemo(
    () => channels.filter((c) => favorites.has(c.id)),
    [channels, favorites]
  );

  const favoriteGroups = useMemo(() => {
    const counts = new Map<string, number>();
    const favCounts = new Map<string, number>();
    for (const ch of channels) {
      const g = ch.group || 'Allgemein';
      counts.set(g, (counts.get(g) || 0) + 1);
      if (favorites.has(ch.id)) {
        favCounts.set(g, (favCounts.get(g) || 0) + 1);
      }
    }
    const entries = Array.from(counts.entries());
    entries.sort((a, b) => {
      const fa = favCounts.get(a[0]) || 0;
      const fb = favCounts.get(b[0]) || 0;
      if (fa !== fb) return fb - fa;
      return b[1] - a[1];
    });
    return entries.slice(0, 6).map(([name, count]) => ({
      name,
      count,
      hasFav: (favCounts.get(name) || 0) > 0
    }));
  }, [channels, favorites]);

  const watchlistItems = useMemo(
    () => vodItems.filter((v) => watchlist.has(v.id)),
    [vodItems, watchlist]
  );

  const continueItems = useMemo(
    () => buildContinueWatching(vodItems, history),
    [vodItems, history]
  );

  const recentEntries = useMemo(() => {
    const chMap = new Map(channels.map((c) => [c.id, c]));
    const vMap = new Map(vodItems.map((v) => [v.id, v]));
    return history.recent
      .map((r) => ({
        entry: r,
        channel: r.kind === 'channel' ? chMap.get(r.id) : undefined,
        vod: r.kind !== 'channel' ? vMap.get(r.id) : undefined
      }))
      .filter((x) => x.channel || x.vod)
      .slice(0, 12);
  }, [channels, vodItems, history.recent]);

  const recentLiveChannels = useMemo(() => {
    const fromHistory = recentEntries.map((x) => x.channel).filter((c): c is Channel => Boolean(c));
    if (liveFilter === 'favorites') {
      return favoriteChannels.length ? favoriteChannels.slice(0, 16) : channels.slice(0, 12);
    }
    if (liveFilter === 'all') {
      return channels.slice(0, 16);
    }
    return fromHistory.length ? fromHistory : favoriteChannels.length ? favoriteChannels.slice(0, 12) : channels.slice(0, 12);
  }, [liveFilter, recentEntries, favoriteChannels, channels]);

  const top10 = useMemo(() => buildTop10Items(vodItems, history).slice(0, 10), [vodItems, history]);
  const popularItems = useMemo(() => buildPopularItems(vodItems, history).slice(0, 12), [vodItems, history]);
  const popularSeries = useMemo(() => vodItems.filter((v) => v.type === 'series').slice(0, 12), [vodItems]);
  const newestByKind = useMemo(
    () => buildNewestItems(vodItems.filter((v) => v.type === recentVodFilter)).slice(0, 12),
    [vodItems, recentVodFilter]
  );
  const newestItems = useMemo(() => buildNewestItems(vodItems).slice(0, 12), [vodItems]);
  const recommended = useMemo(
    () => buildRecommendations(vodItems, history, favoriteChannels).items.slice(0, 12),
    [vodItems, history, favoriteChannels]
  );

  // Mobile ("Start") Swiptv-inspired Apple TV layout
  if (mobile) {
    return (
      <div className="space-y-6 pb-6">
        {/* 1. Empfohlen (Featured) Large Poster Carousel */}
        {heroItems.length > 0 && (
          <section className="space-y-2.5">
            <h2 className="px-4 text-xl font-bold tracking-tight">Empfohlen</h2>
            <div className="flex gap-3.5 overflow-x-auto no-scrollbar px-4 snap-x snap-mandatory">
              {heroItems.map((item) => (
                <button
                  key={`feat_${item.id}`}
                  onClick={() => onOpenVod(item)}
                  className="w-[74vw] max-w-[295px] shrink-0 snap-start text-left group active:scale-[0.98] transition-transform"
                >
                  <div
                    className={`aspect-[2/3] rounded-[22px] overflow-hidden relative bg-[#161618] border border-white/10 bg-gradient-to-br ${
                      item.gradient || 'from-slate-800/70 to-zinc-950'
                    }`}
                  >
                    {item.posterUrl && (
                      <img src={item.posterUrl} alt="" loading="lazy" className="w-full h-full object-cover" />
                    )}
                    <div className="absolute inset-0 bg-gradient-to-b from-black/15 via-transparent to-black/60" />
                    {item.rating && item.rating !== '—' && (
                      <span className="absolute top-2.5 left-2.5 px-2.5 py-0.5 rounded-full bg-black/65 backdrop-blur-md text-xs font-bold text-white flex items-center gap-1">
                        <Star size={11} className="text-amber-400 fill-amber-400" />
                        {item.rating}
                      </span>
                    )}
                  </div>
                  <p className="text-[13px] font-medium text-white/95 truncate mt-2">
                    {item.type === 'series' ? 'Serie' : 'Film'} · {item.genre} · {item.year} · {item.durationOrSeasons}
                  </p>
                  {item.synopsis ? (
                    <p className="text-xs text-white/55 line-clamp-2 mt-0.5 leading-snug">{item.synopsis}</p>
                  ) : (
                    <p className="text-xs font-semibold text-white/80 truncate mt-0.5">{item.title}</p>
                  )}
                </button>
              ))}
            </div>
          </section>
        )}

        {/* 2. Deine Favoriten (Gruppen-Karten) */}
        {favoriteGroups.length > 0 && (
          <section className="space-y-2.5">
            <h2 className="px-4 text-xl font-bold tracking-tight">Deine Favoriten</h2>
            <div className="flex gap-3 overflow-x-auto no-scrollbar px-4">
              {favoriteGroups.map((grp) => (
                <button
                  key={`favgrp_${grp.name}`}
                  onClick={() => (onOpenChannelGroup ? onOpenChannelGroup(grp.name) : onGoToTab?.('live'))}
                  className="w-[46vw] max-w-[190px] shrink-0 rounded-2xl bg-[#161618] border border-white/10 p-3.5 text-left active:scale-[0.97] transition-transform"
                >
                  <div className="w-8 h-8 rounded-xl bg-white/8 flex items-center justify-center mb-2.5">
                    {grp.hasFav ? (
                      <Star size={18} className="text-amber-400 fill-amber-400" />
                    ) : (
                      <Radio size={18} className="text-white/80" />
                    )}
                  </div>
                  <div className="text-sm font-semibold text-white truncate">{grp.name}</div>
                  <div className="text-xs text-white/50 mt-0.5">{grp.count} Sender</div>
                </button>
              ))}
            </div>
          </section>
        )}

        {/* 3. Live: Zuletzt gesehen (with inline filter dropdown) */}
        {recentLiveChannels.length > 0 && (
          <section className="space-y-2.5">
            <div className="px-4 flex items-center gap-1.5">
              <span className="text-xl font-bold tracking-tight text-white">Live:</span>
              <div className="relative inline-flex items-center">
                <select
                  value={liveFilter}
                  onChange={(e) => setLiveFilter(e.target.value as 'recent' | 'favorites' | 'all')}
                  aria-label="Live-Ansicht wählen"
                  className="appearance-none bg-transparent text-xl font-bold text-white/55 pr-6 outline-none cursor-pointer"
                >
                  <option value="recent" className="text-black">Zuletzt gesehen</option>
                  <option value="favorites" className="text-black">Favoriten</option>
                  <option value="all" className="text-black">Alle Sender</option>
                </select>
                <ChevronDown size={16} className="text-white/55 pointer-events-none -ml-5" />
              </div>
            </div>
            <div className="flex gap-3 overflow-x-auto no-scrollbar px-4">
              {recentLiveChannels.map((ch) => {
                const isFav = favorites.has(ch.id);
                return (
                  <div key={`livecard_${ch.id}`} className="w-[54vw] max-w-[220px] shrink-0">
                    <div
                      onClick={() => onPlayChannel(ch)}
                      className="aspect-[16/10] rounded-2xl bg-[#161618] border border-white/10 relative flex items-center justify-center p-4 cursor-pointer active:scale-[0.97] transition-transform"
                    >
                      {ch.logoUrl ? (
                        <img src={ch.logoUrl} alt={ch.name} loading="lazy" className="max-h-14 max-w-[75%] object-contain" />
                      ) : (
                        <span className="text-lg font-extrabold tracking-tight text-white/85 text-center line-clamp-2">
                          {ch.name}
                        </span>
                      )}
                      <button
                        onClick={(e) => {
                          e.stopPropagation();
                          onToggleFavorite(ch.id);
                        }}
                        aria-label="Favorit"
                        className="absolute top-2.5 right-2.5 w-7 h-7 rounded-full bg-black/55 border border-white/15 flex items-center justify-center"
                      >
                        <Heart size={13} className={isFav ? 'text-amber-400 fill-amber-400' : 'text-white/60'} />
                      </button>
                    </div>
                    <p className="text-xs font-medium text-white/90 truncate mt-1.5">
                      {ch.name} • {ch.badge || 'HD'}
                    </p>
                  </div>
                );
              })}
            </div>
          </section>
        )}

        {/* 4. Weiter ansehen (if VOD progress exists) */}
        {continueItems.length > 0 && (
          <section className="space-y-2.5">
            <h2 className="px-4 text-xl font-bold tracking-tight">Weiter ansehen</h2>
            <div className="flex gap-3 overflow-x-auto no-scrollbar px-4">
              {continueItems.map((cw) => (
                <button
                  key={`mcont_${cw.item.id}`}
                  onClick={() => onOpenVod(cw.item)}
                  className="w-[118px] shrink-0 text-left active:scale-95 transition-transform"
                >
                  <div className={`aspect-[2/3] rounded-2xl overflow-hidden relative bg-[#161618] border border-white/10 bg-gradient-to-br ${cw.item.gradient || 'from-slate-800/70 to-zinc-950'}`}>
                    {cw.item.posterUrl && <img src={cw.item.posterUrl} alt="" loading="lazy" className="w-full h-full object-cover" />}
                    <div className="absolute inset-x-0 bottom-0 h-1 bg-white/25">
                      <div className="h-full bg-amber-400" style={{ width: `${Math.round(cw.progress * 100)}%` }} />
                    </div>
                  </div>
                  <p className="text-xs font-medium text-white/90 truncate mt-1.5">{cw.item.title}</p>
                </button>
              ))}
            </div>
          </section>
        )}

        {/* 5. Beliebte Serien */}
        {popularSeries.length > 0 && (
          <section className="space-y-2.5">
            <h2 className="px-4 text-xl font-bold tracking-tight">Beliebte Serien</h2>
            <div className="flex gap-3 overflow-x-auto no-scrollbar px-4">
              {popularSeries.map((item) => (
                <button
                  key={`mser_${item.id}`}
                  onClick={() => onOpenVod(item)}
                  className="w-[56vw] max-w-[230px] shrink-0 text-left active:scale-[0.97] transition-transform"
                >
                  <div className={`aspect-[16/10] rounded-2xl overflow-hidden relative bg-[#161618] border border-white/10 bg-gradient-to-br ${item.gradient || 'from-indigo-900/50 to-zinc-950'}`}>
                    {item.posterUrl && <img src={item.posterUrl} alt="" loading="lazy" className="w-full h-full object-cover" />}
                    {item.rating && item.rating !== '—' && (
                      <span className="absolute top-2 left-2 px-2 py-0.5 rounded-full bg-black/65 backdrop-blur-md text-[11px] font-bold text-white flex items-center gap-1">
                        <Star size={10} className="text-amber-400 fill-amber-400" />
                        {item.rating}
                      </span>
                    )}
                  </div>
                  <p className="text-xs font-semibold text-white/90 truncate mt-1.5">{item.title}</p>
                </button>
              ))}
            </div>
          </section>
        )}

        {/* 6. Zuletzt hinzugefügt: Filme / Serien (with inline dropdown) */}
        {newestByKind.length > 0 && (
          <section className="space-y-2.5">
            <div className="px-4 flex items-center gap-1.5">
              <span className="text-xl font-bold tracking-tight text-white">Zuletzt hinzugefügt:</span>
              <div className="relative inline-flex items-center">
                <select
                  value={recentVodFilter}
                  onChange={(e) => setRecentVodFilter(e.target.value as 'movie' | 'series')}
                  aria-label="Kategorie wählen"
                  className="appearance-none bg-transparent text-xl font-bold text-white/55 pr-6 outline-none cursor-pointer"
                >
                  <option value="movie" className="text-black">Filme</option>
                  <option value="series" className="text-black">Serien</option>
                </select>
                <ChevronDown size={16} className="text-white/55 pointer-events-none -ml-5" />
              </div>
            </div>
            <div className="flex gap-2.5 overflow-x-auto no-scrollbar px-4">
              {newestByKind.map((item) => (
                <button
                  key={`mnewk_${item.id}`}
                  onClick={() => onOpenVod(item)}
                  className="w-[114px] shrink-0 text-left active:scale-95 transition-transform"
                >
                  <div className={`aspect-[2/3] rounded-2xl overflow-hidden relative bg-[#161618] border border-white/10 bg-gradient-to-br ${item.gradient || 'from-slate-800/70 to-zinc-950'}`}>
                    {item.posterUrl && <img src={item.posterUrl} alt="" loading="lazy" className="w-full h-full object-cover" />}
                    {item.rating && item.rating !== '—' && (
                      <span className="absolute top-2 left-2 px-2 py-0.5 rounded-full bg-black/65 backdrop-blur-md text-[10px] font-bold text-white flex items-center gap-1">
                        <Star size={9} className="text-amber-400 fill-amber-400" />
                        {item.rating}
                      </span>
                    )}
                  </div>
                  <p className="text-xs font-medium text-white/85 truncate mt-1.5">{item.title}</p>
                </button>
              ))}
            </div>
          </section>
        )}

        {/* 7. Perfekt zum Einstieg */}
        {recommended.length > 0 && (
          <section className="space-y-2.5">
            <h2 className="px-4 text-xl font-bold tracking-tight">Perfekt zum Einstieg</h2>
            <div className="flex gap-2.5 overflow-x-auto no-scrollbar px-4">
              {recommended.map((item) => (
                <button
                  key={`mrec_${item.id}`}
                  onClick={() => onOpenVod(item)}
                  className="w-[114px] shrink-0 text-left active:scale-95 transition-transform"
                >
                  <div className={`aspect-[2/3] rounded-2xl overflow-hidden relative bg-[#161618] border border-white/10 bg-gradient-to-br ${item.gradient || 'from-slate-800/70 to-zinc-950'}`}>
                    {item.posterUrl && <img src={item.posterUrl} alt="" loading="lazy" className="w-full h-full object-cover" />}
                    {item.rating && item.rating !== '—' && (
                      <span className="absolute top-2 left-2 px-2 py-0.5 rounded-full bg-black/65 backdrop-blur-md text-[10px] font-bold text-white flex items-center gap-1">
                        <Star size={9} className="text-amber-400 fill-amber-400" />
                        {item.rating}
                      </span>
                    )}
                  </div>
                  <p className="text-xs font-medium text-white/85 truncate mt-1.5">{item.title}</p>
                </button>
              ))}
            </div>
          </section>
        )}

        {/* 8. Neue Releases */}
        {popularItems.length > 0 && (
          <section className="space-y-2.5">
            <h2 className="px-4 text-xl font-bold tracking-tight">Neue Releases</h2>
            <div className="flex gap-2.5 overflow-x-auto no-scrollbar px-4">
              {popularItems.map((item) => (
                <button
                  key={`mpop_${item.id}`}
                  onClick={() => onOpenVod(item)}
                  className="w-[114px] shrink-0 text-left active:scale-95 transition-transform"
                >
                  <div className={`aspect-[2/3] rounded-2xl overflow-hidden relative bg-[#161618] border border-white/10 bg-gradient-to-br ${item.gradient || 'from-slate-800/70 to-zinc-950'}`}>
                    {item.posterUrl && <img src={item.posterUrl} alt="" loading="lazy" className="w-full h-full object-cover" />}
                    {item.rating && item.rating !== '—' && (
                      <span className="absolute top-2 left-2 px-2 py-0.5 rounded-full bg-black/65 backdrop-blur-md text-[10px] font-bold text-white flex items-center gap-1">
                        <Star size={9} className="text-amber-400 fill-amber-400" />
                        {item.rating}
                      </span>
                    )}
                  </div>
                  <p className="text-xs font-medium text-white/85 truncate mt-1.5">{item.title}</p>
                </button>
              ))}
            </div>
          </section>
        )}
      </div>
    );
  }

  return (
    <div className="space-y-6 pb-8">
      {hero && (
        <section className={mobile ? 'px-4' : ''}>
          <div
            className={`relative rounded-[28px] overflow-hidden border border-white/15 bg-gradient-to-br ${
              hero.gradient || 'from-slate-700/60 to-zinc-950'
            } ${mobile ? 'min-h-[340px]' : 'min-h-[360px]'} flex flex-col justify-end`}
          >
            {hero.posterUrl && (
              <img
                src={hero.posterUrl}
                alt={hero.title}
                className="absolute inset-0 w-full h-full object-cover opacity-50 transition-opacity duration-700"
              />
            )}
            <div className="absolute inset-0 bg-gradient-to-t from-black/95 via-black/45 to-black/15" />

            <div className="relative z-10 p-6 md:p-8 max-w-2xl space-y-2.5">
              <div className="flex items-center gap-2 text-[11px] font-semibold uppercase tracking-wider text-white/85">
                <span className="px-2.5 py-0.5 rounded-full bg-white/15 border border-white/20 backdrop-blur-md">
                  {hero.type === 'series' ? 'Serie · Highlight' : 'Film · Highlight'}
                </span>
                <span className="text-white/70">{hero.genre}</span>
                {hero.year !== '—' && <span className="text-white/70">· {hero.year}</span>}
                {hero.rating !== '—' && <span className="text-amber-300">· ★ {hero.rating}</span>}
              </div>
              <h1 className={`${mobile ? 'text-3xl' : 'text-4xl'} font-black tracking-tight leading-none`}>
                {hero.title}
              </h1>
              {hero.synopsis && (
                <p className="text-xs md:text-sm text-white/75 line-clamp-2">{hero.synopsis}</p>
              )}
              <div className="flex flex-wrap items-center gap-2.5 pt-1">
                <button
                  onClick={() => onOpenVod(hero)}
                  className="px-5 py-2.5 rounded-full bg-white text-black text-sm font-semibold flex items-center gap-1.5 hover:bg-white/90 active:scale-95 transition cursor-pointer"
                >
                  <Play size={16} fill="currentColor" /> Jetzt ansehen
                </button>
                <button
                  onClick={() => onToggleWatchlist(hero.id)}
                  className={`px-4 py-2.5 rounded-full border text-sm font-medium flex items-center gap-1.5 active:scale-95 transition cursor-pointer ${
                    watchlist.has(hero.id)
                      ? 'bg-white text-black border-white'
                      : 'bg-white/15 border-white/25 text-white hover:bg-white/25'
                  }`}
                >
                  {watchlist.has(hero.id) ? <Check size={15} /> : <Plus size={15} />}
                  Merkliste
                </button>
              </div>
              {heroItems.length > 1 && (
                <div className="flex items-center gap-1.5 pt-1">
                  {heroItems.map((h, i) => (
                    <button
                      key={h.id}
                      onClick={() => setHeroIdx(i)}
                      aria-label={`Highlight ${i + 1}`}
                      className={`h-1.5 rounded-full transition-all cursor-pointer ${
                        i === heroIdx % heroItems.length ? 'w-6 bg-white' : 'w-1.5 bg-white/35'
                      }`}
                    />
                  ))}
                </div>
              )}
            </div>
          </div>
        </section>
      )}

      {/* Weiter ansehen (Watch History) */}
      {continueItems.length > 0 && (
        <section>
          <ShelfHeader
            title="Weiter ansehen"
            subtitle="Dort weitermachen, wo du aufgehört hast"
            icon={<Clock size={18} />}
            mobile={mobile}
          />
          <div className={`flex gap-3 overflow-x-auto no-scrollbar pb-1 ${mobile ? 'px-4' : ''}`}>
            {continueItems.map((cw) => {
              const prog = cw.progress;
              const item = cw.item;
              return (
                <button
                  key={`cont_${item.id}`}
                  onClick={() => onOpenVod(item)}
                  className="w-[150px] shrink-0 text-left group cursor-pointer active:scale-95 transition-transform"
                >
                  <div
                    className={`aspect-[2/3] rounded-2xl overflow-hidden relative bg-gradient-to-br ${
                      item.gradient || 'from-slate-700/60 to-zinc-950'
                    } border border-white/10`}
                  >
                    {item.posterUrl && (
                      <img src={item.posterUrl} alt="" loading="lazy" className="w-full h-full object-cover" />
                    )}
                    <div className="absolute inset-0 bg-gradient-to-t from-black/85 via-transparent to-transparent" />
                    <div className="absolute inset-x-2 bottom-2.5">
                      <div className="h-1 rounded-full bg-white/25 overflow-hidden">
                        <div className="h-full accent-bg" style={{ width: `${Math.round(prog * 100)}%` }} />
                      </div>
                    </div>
                  </div>
                  <div className="text-xs font-semibold truncate mt-1.5">{item.title}</div>
                  <div className="text-[11px] text-white/50 truncate">{Math.round(prog * 100)}% angesehen</div>
                </button>
              );
            })}
          </div>
        </section>
      )}

      {/* Zuletzt gesehen (Live & VOD combined) */}
      {recentEntries.length > 0 && (
        <section>
          <ShelfHeader
            title="Zuletzt gesehen"
            icon={<Tv size={18} />}
            mobile={mobile}
          />
          <div className={`flex gap-3 overflow-x-auto no-scrollbar pb-1 ${mobile ? 'px-4' : ''}`}>
            {recentEntries.map(({ entry, channel, vod }) => (
              <button
                key={`rec_${entry.kind}_${entry.id}`}
                onClick={() => (channel ? onPlayChannel(channel) : vod && onOpenVod(vod))}
                className="w-[210px] shrink-0 glass rounded-2xl p-3 text-left flex items-center gap-3 hover:bg-white/10 active:scale-[0.98] transition cursor-pointer"
              >
                <div className="w-11 h-11 rounded-xl bg-white/10 flex items-center justify-center shrink-0 overflow-hidden">
                  {(channel?.logoUrl || vod?.posterUrl) ? (
                    <img src={channel?.logoUrl || vod?.posterUrl} alt="" loading="lazy" className="w-full h-full object-cover" />
                  ) : (
                    <Tv size={18} className="text-white/60" />
                  )}
                </div>
                <div className="min-w-0 flex-1">
                  <div className="text-xs font-semibold truncate">{entry.title}</div>
                  <div className="text-[11px] text-white/55 truncate">{entry.subtitle || entry.genre}</div>
                </div>
              </button>
            ))}
          </div>
        </section>
      )}

      {/* Top 10 Ranked Shelf */}
      {top10.length > 0 && (
        <section>
          <ShelfHeader
            title="Top 10 Heute"
            subtitle="Am besten bewertete Filme & Serien"
            icon={<Flame size={18} />}
            mobile={mobile}
          />
          <div className={`flex gap-4 overflow-x-auto no-scrollbar pb-1 ${mobile ? 'px-4' : ''}`}>
            {top10.map((item, idx) => (
              <button
                key={`top10_${item.id}`}
                onClick={() => onOpenVod(item)}
                className="flex items-end shrink-0 group cursor-pointer active:scale-95 transition-transform"
              >
                <span className="text-[76px] font-black leading-[0.82] tracking-tighter text-white/15 group-hover:text-white/30 select-none -mr-3 z-0 transition-colors">
                  {idx + 1}
                </span>
                <div
                  className={`w-[116px] aspect-[2/3] rounded-2xl overflow-hidden relative z-10 border border-white/15 bg-gradient-to-br ${
                    item.gradient || 'from-slate-700/60 to-zinc-950'
                  }`}
                >
                  {item.posterUrl && (
                    <img src={item.posterUrl} alt="" loading="lazy" className="w-full h-full object-cover" />
                  )}
                  <div className="absolute inset-0 bg-gradient-to-t from-black/85 via-transparent to-transparent" />
                  <div className="absolute inset-x-2 bottom-2 text-left">
                    <div className="text-[11px] font-semibold leading-tight line-clamp-2">{item.title}</div>
                  </div>
                </div>
              </button>
            ))}
          </div>
        </section>
      )}

      {/* Favoriten (Live TV) */}
      {favoriteChannels.length > 0 && (
        <section>
          <ShelfHeader
            title="Lieblingssender"
            icon={<Star size={18} />}
            actionLabel="Alle Live-TV"
            onAction={() => onGoToTab?.('live')}
            mobile={mobile}
          />
          <div className={`flex gap-3 overflow-x-auto no-scrollbar pb-1 ${mobile ? 'px-4' : ''}`}>
            {favoriteChannels.slice(0, 16).map((ch) => (
              <button
                key={`fav_${ch.id}`}
                onClick={() => onPlayChannel(ch)}
                className="w-[180px] shrink-0 glass rounded-2xl p-3 text-left flex items-center gap-2.5 hover:bg-white/10 active:scale-[0.98] transition cursor-pointer"
              >
                <div className="w-10 h-10 rounded-xl bg-white/10 flex items-center justify-center shrink-0 overflow-hidden">
                  {ch.logoUrl ? (
                    <img src={ch.logoUrl} alt="" loading="lazy" className="w-full h-full object-contain p-1" />
                  ) : (
                    <Radio size={16} className="text-white/60" />
                  )}
                </div>
                <div className="min-w-0 flex-1">
                  <div className="text-xs font-semibold truncate">{ch.name}</div>
                  <div className="text-[11px] text-white/55 truncate">{ch.show || ch.group}</div>
                </div>
              </button>
            ))}
          </div>
        </section>
      )}

      {/* Merkliste */}
      {watchlistItems.length > 0 && (
        <section>
          <ShelfHeader
            title="Deine Merkliste"
            icon={<Bookmark size={18} />}
            mobile={mobile}
          />
          <div className={`flex gap-3 overflow-x-auto no-scrollbar pb-1 ${mobile ? 'px-4' : ''}`}>
            {watchlistItems.map((item) => (
              <button
                key={`wl_${item.id}`}
                onClick={() => onOpenVod(item)}
                className="w-[126px] shrink-0 text-left cursor-pointer active:scale-95 transition-transform"
              >
                <div
                  className={`aspect-[2/3] rounded-2xl overflow-hidden relative border border-white/10 bg-gradient-to-br ${
                    item.gradient || 'from-slate-700/60 to-zinc-950'
                  }`}
                >
                  {item.posterUrl && (
                    <img src={item.posterUrl} alt="" loading="lazy" className="w-full h-full object-cover" />
                  )}
                  <div className="absolute inset-0 bg-gradient-to-t from-black/80 via-transparent to-transparent" />
                </div>
                <div className="text-xs font-semibold truncate mt-1.5">{item.title}</div>
                <div className="text-[11px] text-white/50 truncate">{item.genre}</div>
              </button>
            ))}
          </div>
        </section>
      )}

      {/* Beliebt / Empfohlen für dich */}
      {recommended.length > 0 && (
        <section>
          <ShelfHeader
            title="Empfohlen für dich"
            subtitle="Passend zu deinen zuletzt gesehenen Genres"
            icon={<Sparkles size={18} />}
            mobile={mobile}
          />
          <div className={`flex gap-3 overflow-x-auto no-scrollbar pb-1 ${mobile ? 'px-4' : ''}`}>
            {recommended.map((item) => (
              <button
                key={`rec_vod_${item.id}`}
                onClick={() => onOpenVod(item)}
                className="w-[126px] shrink-0 text-left cursor-pointer active:scale-95 transition-transform"
              >
                <div
                  className={`aspect-[2/3] rounded-2xl overflow-hidden relative border border-white/10 bg-gradient-to-br ${
                    item.gradient || 'from-slate-700/60 to-zinc-950'
                  }`}
                >
                  {item.posterUrl && (
                    <img src={item.posterUrl} alt="" loading="lazy" className="w-full h-full object-cover" />
                  )}
                </div>
                <div className="text-xs font-semibold truncate mt-1.5">{item.title}</div>
                <div className="text-[11px] text-white/50 truncate">★ {item.rating} · {item.year}</div>
              </button>
            ))}
          </div>
        </section>
      )}

      {/* Neu hinzugefügt */}
      {newestItems.length > 0 && (
        <section>
          <ShelfHeader
            title="Neu hinzugefügt"
            actionLabel="Alle Filme"
            onAction={() => onGoToTab?.('movies')}
            mobile={mobile}
          />
          <div className={`flex gap-3 overflow-x-auto no-scrollbar pb-1 ${mobile ? 'px-4' : ''}`}>
            {newestItems.map((item) => (
              <button
                key={`new_${item.id}`}
                onClick={() => onOpenVod(item)}
                className="w-[126px] shrink-0 text-left cursor-pointer active:scale-95 transition-transform"
              >
                <div
                  className={`aspect-[2/3] rounded-2xl overflow-hidden relative border border-white/10 bg-gradient-to-br ${
                    item.gradient || 'from-slate-700/60 to-zinc-950'
                  }`}
                >
                  {item.posterUrl && (
                    <img src={item.posterUrl} alt="" loading="lazy" className="w-full h-full object-cover" />
                  )}
                </div>
                <div className="text-xs font-semibold truncate mt-1.5">{item.title}</div>
                <div className="text-[11px] text-white/50 truncate">{item.genre} · {item.year}</div>
              </button>
            ))}
          </div>
        </section>
      )}

      {/* Beliebt */}
      {popularItems.length > 0 && (
        <section>
          <ShelfHeader
            title="Beliebt auf TiVi"
            actionLabel="Alle Serien"
            onAction={() => onGoToTab?.('series')}
            mobile={mobile}
          />
          <div className={`flex gap-3 overflow-x-auto no-scrollbar pb-1 ${mobile ? 'px-4' : ''}`}>
            {popularItems.map((item) => (
              <button
                key={`pop_${item.id}`}
                onClick={() => onOpenVod(item)}
                className="w-[126px] shrink-0 text-left cursor-pointer active:scale-95 transition-transform"
              >
                <div
                  className={`aspect-[2/3] rounded-2xl overflow-hidden relative border border-white/10 bg-gradient-to-br ${
                    item.gradient || 'from-slate-700/60 to-zinc-950'
                  }`}
                >
                  {item.posterUrl && (
                    <img src={item.posterUrl} alt="" loading="lazy" className="w-full h-full object-cover" />
                  )}
                </div>
                <div className="text-xs font-semibold truncate mt-1.5">{item.title}</div>
                <div className="text-[11px] text-white/50 truncate">★ {item.rating} · {item.quality}</div>
              </button>
            ))}
          </div>
        </section>
      )}
    </div>
  );
};
