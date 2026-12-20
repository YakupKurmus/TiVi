import React, { useEffect, useMemo, useState } from 'react';
import { Bookmark, Check, Clock, Flame, Play, Plus, Radio, Sparkles, Star, Tv } from 'lucide-react';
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
  onGoToTab
}) => {
  const heroItems = useMemo(() => {
    const featured = [...vodItems].sort(
      (a, b) => (parseFloat(b.rating) || 0) - (parseFloat(a.rating) || 0)
    );
    return featured.slice(0, 6);
  }, [vodItems]);

  const [heroIdx, setHeroIdx] = useState(0);

  useEffect(() => {
    if (heroItems.length <= 1) return;
    const id = setInterval(() => setHeroIdx((i) => (i + 1) % heroItems.length), 7000);
    return () => clearInterval(id);
  }, [heroItems.length]);

  const hero = heroItems[heroIdx % Math.max(1, heroItems.length)];

  const favoriteChannels = useMemo(
    () => channels.filter((c) => favorites.has(c.id)),
    [channels, favorites]
  );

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
    const vodMap = new Map(vodItems.map((v) => [v.id, v]));
    return history.recent
      .map((entry) => ({
        entry,
        channel: entry.kind === 'channel' ? chMap.get(entry.id) : undefined,
        vod: entry.kind !== 'channel' ? vodMap.get(entry.id) : undefined
      }))
      .filter((x) => x.channel || x.vod)
      .slice(0, 12);
  }, [history.recent, channels, vodItems]);

  const newestItems = useMemo(() => buildNewestItems(vodItems), [vodItems]);
  const popularItems = useMemo(() => buildPopularItems(vodItems, history), [vodItems, history]);
  const top10Items = useMemo(() => buildTop10Items(vodItems, history), [vodItems, history]);
  const recommendations = useMemo(
    () => buildRecommendations(vodItems, history, favoriteChannels),
    [vodItems, history, favoriteChannels]
  );

  const renderPoster = (item: VodItem, rank?: number) => (
    <button
      key={`${rank != null ? 'top' : 'p'}_${item.id}`}
      data-nav-zone="home-shelf"
      onClick={() => onOpenVod(item)}
      className={`text-left shrink-0 cursor-pointer group ${mobile ? 'w-[126px]' : 'w-[162px]'}`}
    >
      <div
        className={`poster-card aspect-[2/3] rounded-2xl border border-white/15 bg-gradient-to-b ${
          item.gradient || 'from-slate-700/60 to-zinc-950'
        } overflow-hidden relative`}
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
                ? 'linear-gradient(180deg, rgba(0,0,0,0.65) 0%, rgba(0,0,0,0) 36%, rgba(0,0,0,0) 68%, rgba(0,0,0,0.88) 100%)'
                : 'linear-gradient(180deg, rgba(0,0,0,0.12) 0%, rgba(0,0,0,0) 50%, rgba(0,0,0,0.78) 100%)'
          }}
        />
        {rank != null && (
          <span className={`absolute top-1.5 left-3 ${mobile ? 'text-2xl' : 'text-3xl'} font-black text-white drop-shadow-lg leading-none`}>
            {rank}
          </span>
        )}
        {watchlist.has(item.id) && (
          <span className="absolute top-2 right-2 w-6 h-6 rounded-full bg-white text-black flex items-center justify-center shadow">
            <Bookmark className="w-3 h-3 fill-black" />
          </span>
        )}
        <div className="absolute inset-x-2.5 bottom-2.5 text-center">
          {!item.posterUrl && (
            <div className={`${mobile ? 'text-xs' : 'text-sm'} font-bold uppercase leading-snug drop-shadow mb-0.5`}>
              {item.title}
            </div>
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

  return (
    <div className={`flex-1 min-h-0 overflow-y-auto ${mobile ? 'pb-6 space-y-6' : 'pr-1 pb-8 space-y-7'}`}>
      {/* === HERO + OVERLAPPING "WEITERSCHAUEN" (Apple TV Watch Now style) === */}
      {hero && (
        <section className={mobile ? 'px-4' : ''}>
          <div
            className={`relative rounded-[28px] overflow-hidden border border-white/15 bg-gradient-to-br ${
              hero.gradient || 'from-slate-700/60 to-zinc-950'
            } flex flex-col justify-end ${mobile ? 'min-h-[300px] p-5' : 'min-h-[390px] p-8'}`}
          >
            {hero.posterUrl && (
              <img
                src={hero.posterUrl}
                alt=""
                className="absolute inset-0 w-full h-full object-cover opacity-55 transition-all duration-500"
              />
            )}
            {/* Cinematic Apple TV atmospheric vignette */}
            <div
              className="absolute inset-0"
              style={{
                background:
                  'linear-gradient(180deg, rgba(10,12,18,0.10) 0%, rgba(10,12,18,0.38) 45%, rgba(10,12,18,0.92) 100%), linear-gradient(90deg, rgba(10,12,18,0.78) 0%, rgba(10,12,18,0.22) 55%, rgba(10,12,18,0.05) 100%)'
              }}
            />

            <div className="relative z-10 max-w-2xl space-y-2.5">
              <div className="flex flex-wrap items-center gap-2">
                <span className="text-[10px] font-bold uppercase tracking-wider px-2.5 py-0.5 rounded-full bg-white/15 border border-white/25 backdrop-blur-md">
                  {hero.type === 'series' ? 'Serie' : 'Film'} · Empfohlen
                </span>
                <span className="text-[10px] font-semibold px-2 py-0.5 rounded-full bg-black/45 border border-white/15">
                  {hero.quality}
                </span>
                <span className="text-xs text-white/80 font-medium">
                  {hero.genre} · {hero.year} · ★ {hero.rating}
                </span>
              </div>

              <h1 className={`${mobile ? 'text-3xl' : 'text-5xl'} font-black tracking-tight uppercase drop-shadow-lg leading-none`}>
                {hero.title}
              </h1>

              {hero.synopsis && (
                <p className={`${mobile ? 'text-xs line-clamp-2' : 'text-sm line-clamp-2 max-w-xl'} text-white/80 leading-relaxed`}>
                  {hero.synopsis}
                </p>
              )}

              <div className="flex flex-wrap items-center gap-2.5 pt-1.5">
                <button
                  data-nav-zone="home-hero"
                  data-nav-initial="true"
                  onClick={() => onOpenVod(hero)}
                  className="px-6 py-2.5 rounded-full bg-white text-black text-sm font-semibold flex items-center gap-2 shadow-xl hover:scale-105 active:scale-95 transition cursor-pointer"
                >
                  <Play className="w-4 h-4 fill-black" />
                  Wiedergeben
                </button>
                <button
                  data-nav-zone="home-hero"
                  onClick={() => onToggleWatchlist(hero.id)}
                  className={`px-4 py-2.5 rounded-full text-sm font-semibold flex items-center gap-1.5 border transition cursor-pointer ${
                    watchlist.has(hero.id)
                      ? 'bg-white text-black border-white'
                      : 'bg-white/15 border-white/25 text-white hover:bg-white/25 backdrop-blur-md'
                  }`}
                >
                  {watchlist.has(hero.id) ? <Check className="w-4 h-4" /> : <Plus className="w-4 h-4" />}
                  {watchlist.has(hero.id) ? 'Gemerkt' : 'Merkliste'}
                </button>
              </div>
            </div>

            {/* Carousel Dots */}
            {heroItems.length > 1 && (
              <div className={`relative z-10 flex items-center gap-1.5 ${mobile ? 'mt-4' : 'mt-5'}`}>
                {heroItems.map((_, idx) => (
                  <button
                    key={idx}
                    onClick={() => setHeroIdx(idx)}
                    aria-label={`Hero ${idx + 1}`}
                    className={`h-1.5 rounded-full transition-all cursor-pointer ${
                      idx === heroIdx % heroItems.length ? 'w-6 bg-white' : 'w-1.5 bg-white/35 hover:bg-white/60'
                    }`}
                  />
                ))}
              </div>
            )}

            {/* === WEITERSCHAUEN (Apple TV "Up Next" 16:9 Cards embedded cleanly like reference) === */}
            {continueItems.length > 0 && !mobile && (
              <div className="relative z-10 mt-6">
                <div className="text-sm font-bold tracking-tight mb-2.5 flex items-center gap-1.5">
                  <Play className="w-3.5 h-3.5 fill-current accent-text" />
                  Weiterschauen
                </div>
                <div className="flex gap-3.5 overflow-x-auto no-scrollbar pb-1">
                  {continueItems.map(({ item, progress, episodeLabel }) => (
                    <button
                      key={`cw_${item.id}`}
                      data-nav-zone="home-shelf"
                      onClick={() => onOpenVod(item)}
                      className={`poster-card shrink-0 w-[235px] aspect-video rounded-2xl border border-white/20 bg-gradient-to-br ${
                        item.gradient || 'from-slate-700/70 to-zinc-950'
                      } overflow-hidden relative text-left p-3.5 flex flex-col justify-between cursor-pointer group`}
                    >
                      {item.posterUrl && (
                        <img
                          src={item.posterUrl}
                          alt=""
                          className="absolute inset-0 w-full h-full object-cover opacity-70 group-hover:scale-105 transition-transform duration-300"
                          loading="lazy"
                        />
                      )}
                      <div
                        className="absolute inset-0"
                        style={{
                          background:
                            'linear-gradient(180deg, rgba(0,0,0,0.22) 0%, rgba(0,0,0,0.18) 45%, rgba(0,0,0,0.88) 100%)'
                        }}
                      />
                      <div className="relative flex items-center justify-between">
                        <span className="text-[10px] px-2 py-0.5 rounded bg-black/55 font-semibold">
                          {item.quality}
                        </span>
                        <span className="text-[10px] px-1.5 py-0.5 rounded bg-black/55 tabular-nums font-medium">
                          {Math.round(progress * 100)}%
                        </span>
                      </div>
                      <div className="relative space-y-1.5">
                        <div className="text-sm font-bold leading-tight truncate drop-shadow">{item.title}</div>
                        <div className="text-[11px] text-white/75 truncate">
                          {episodeLabel || item.genre}
                        </div>
                        <div className="w-full h-1 rounded-full bg-white/25 overflow-hidden">
                          <div
                            className="h-full rounded-full bg-white"
                            style={{ width: `${Math.max(4, Math.round(progress * 100))}%` }}
                          />
                        </div>
                      </div>
                    </button>
                  ))}
                </div>
              </div>
            )}
          </div>
        </section>
      )}

      {/* Mobile "Weiterschauen" shelf directly below Hero */}
      {mobile && continueItems.length > 0 && (
        <section>
          <ShelfHeader title="Weiterschauen" icon={<Play className="w-4 h-4 fill-current" />} mobile />
          <div className="flex gap-3 overflow-x-auto no-scrollbar px-4 pb-1">
            {continueItems.map(({ item, progress, episodeLabel }) => (
              <button
                key={`mcw_${item.id}`}
                onClick={() => onOpenVod(item)}
                className={`shrink-0 w-[210px] aspect-video rounded-2xl border border-white/15 bg-gradient-to-br ${
                  item.gradient || 'from-slate-700/70 to-zinc-950'
                } overflow-hidden relative text-left p-3 flex flex-col justify-between active:scale-95 transition`}
              >
                {item.posterUrl && (
                  <img src={item.posterUrl} alt="" className="absolute inset-0 w-full h-full object-cover opacity-70" loading="lazy" />
                )}
                <div className="absolute inset-0 bg-gradient-to-t from-black/90 via-black/30 to-black/15" />
                <span className="relative self-end text-[10px] px-1.5 py-0.5 rounded bg-black/55 tabular-nums font-medium">
                  {Math.round(progress * 100)}%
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

      {/* === ZULETZT ANGESEHEN === */}
      {recentEntries.length > 0 && (
        <section>
          <ShelfHeader
            title="Zuletzt angesehen"
            subtitle="Chronologische Übersicht deiner letzten Wiedergaben"
            icon={<Clock className="w-4 h-4" />}
            mobile={mobile}
          />
          <div className={`flex gap-3.5 overflow-x-auto no-scrollbar pb-1 ${mobile ? 'px-4' : ''}`}>
            {recentEntries.map(({ entry, channel, vod }) => (
              <button
                key={`rec_${entry.kind}_${entry.id}`}
                data-nav-zone="home-shelf"
                onClick={() => {
                  if (channel) onPlayChannel(channel);
                  else if (vod) onOpenVod(vod);
                }}
                className={`glass poster-card shrink-0 rounded-2xl p-3 text-left flex items-center gap-3 cursor-pointer ${
                  mobile ? 'w-[220px]' : 'w-[245px]'
                }`}
              >
                <div className="w-11 h-11 rounded-xl bg-white/10 shrink-0 flex items-center justify-center overflow-hidden border border-white/10">
                  {channel?.logoUrl ? (
                    <img src={channel.logoUrl} alt="" className="w-9 h-9 object-contain" />
                  ) : vod?.posterUrl ? (
                    <img src={vod.posterUrl} alt="" className="w-full h-full object-cover" />
                  ) : channel ? (
                    <Radio className="w-4 h-4 accent-text" />
                  ) : (
                    <Tv className="w-4 h-4 accent-text" />
                  )}
                </div>
                <div className="min-w-0 flex-1">
                  <div className="text-xs font-semibold truncate">{entry.title}</div>
                  <div className="text-[11px] text-white/60 truncate">
                    {entry.episodeLabel || entry.subtitle || (entry.kind === 'channel' ? 'Live TV' : entry.genre)}
                  </div>
                  <div className="text-[10px] text-white/40 tabular-nums mt-0.5">
                    {new Date(entry.watchedAt).toLocaleTimeString('de-DE', { hour: '2-digit', minute: '2-digit' })}
                  </div>
                </div>
              </button>
            ))}
          </div>
        </section>
      )}

      {/* === MEINE FAVORITEN (Live-Sender direkt starten) === */}
      {favoriteChannels.length > 0 && (
        <section>
          <ShelfHeader
            title="Meine Favoriten"
            subtitle="Direktzugriff auf deine bevorzugten Live-Sender"
            icon={<Star className="w-4 h-4 fill-yellow-400 text-yellow-400" />}
            actionLabel="Alle Sender"
            onAction={() => onGoToTab?.('live')}
            mobile={mobile}
          />
          <div className={`flex gap-3.5 overflow-x-auto no-scrollbar pb-1 ${mobile ? 'px-4' : ''}`}>
            {favoriteChannels.slice(0, 16).map((ch) => (
              <button
                key={`fav_${ch.id}`}
                data-nav-zone="home-shelf"
                onClick={() => onPlayChannel(ch)}
                className={`glass poster-card shrink-0 rounded-2xl p-3.5 text-left cursor-pointer flex flex-col justify-between gap-2.5 ${
                  mobile ? 'w-[180px]' : 'w-[215px]'
                }`}
              >
                <div className="flex items-center justify-between gap-2">
                  <div className="w-10 h-10 rounded-xl bg-white/10 shrink-0 flex items-center justify-center overflow-hidden">
                    {ch.logoUrl ? (
                      <img src={ch.logoUrl} alt="" className="w-8 h-8 object-contain" loading="lazy" />
                    ) : (
                      <Tv className="w-4 h-4 opacity-75" />
                    )}
                  </div>
                  <div className="flex items-center gap-1.5">
                    <span className="text-[10px] px-1.5 py-0.5 rounded bg-white/15 font-semibold">{ch.badge}</span>
                    <Star className="w-3.5 h-3.5 fill-yellow-400 text-yellow-400" />
                  </div>
                </div>
                <div className="min-w-0">
                  <div className="text-sm font-semibold truncate">{ch.name}</div>
                  <div className="text-[11px] text-white/60 truncate">{ch.show || ch.group}</div>
                  {ch.progress != null && (
                    <div className="w-full h-1 rounded-full bg-white/15 overflow-hidden mt-2">
                      <div className="h-full rounded-full accent-bg" style={{ width: `${Math.round(ch.progress * 100)}%` }} />
                    </div>
                  )}
                </div>
              </button>
            ))}
          </div>
        </section>
      )}

      {/* === MEINE MERKLISTE === */}
      {watchlistItems.length > 0 && (
        <section>
          <ShelfHeader
            title="Meine Merkliste"
            subtitle="Für später gespeicherte Filme & Serien"
            icon={<Bookmark className="w-4 h-4" />}
            mobile={mobile}
          />
          <div className={`flex gap-4 overflow-x-auto no-scrollbar pb-1 ${mobile ? 'px-4' : ''}`}>
            {watchlistItems.map((item) => renderPoster(item))}
          </div>
        </section>
      )}

      {/* === PERSONALISIERTE EMPFEHLUNGEN === */}
      {recommendations.items.length > 0 && (
        <section>
          <ShelfHeader
            title="Für dich empfohlen"
            subtitle={recommendations.reason}
            icon={<Sparkles className="w-4 h-4" />}
            mobile={mobile}
          />
          <div className={`flex gap-4 overflow-x-auto no-scrollbar pb-1 ${mobile ? 'px-4' : ''}`}>
            {recommendations.items.map((item) => renderPoster(item))}
          </div>
        </section>
      )}

      {/* === TOP 10 === */}
      {top10Items.length > 0 && (
        <section>
          <ShelfHeader
            title="Top 10"
            subtitle="Die beliebtesten Filme & Serien"
            mobile={mobile}
          />
          <div className={`flex gap-4 overflow-x-auto no-scrollbar pb-1 ${mobile ? 'px-4' : ''}`}>
            {top10Items.map((item, idx) => renderPoster(item, idx + 1))}
          </div>
        </section>
      )}

      {/* === NEU HINZUGEFÜGT === */}
      {newestItems.length > 0 && (
        <section>
          <ShelfHeader
            title="Neu hinzugefügt"
            subtitle="Aktuelle Filme & Serien in deiner Mediathek"
            actionLabel="Alle Filme"
            onAction={() => onGoToTab?.('movies')}
            mobile={mobile}
          />
          <div className={`flex gap-4 overflow-x-auto no-scrollbar pb-1 ${mobile ? 'px-4' : ''}`}>
            {newestItems.map((item) => renderPoster(item))}
          </div>
        </section>
      )}

      {/* === BELIEBTE INHALTE === */}
      {popularItems.length > 0 && (
        <section>
          <ShelfHeader
            title="Beliebte Inhalte"
            subtitle="Häufig ausgewählte & hoch bewertete Titel"
            icon={<Flame className="w-4 h-4" />}
            actionLabel="Alle Serien"
            onAction={() => onGoToTab?.('series')}
            mobile={mobile}
          />
          <div className={`flex gap-4 overflow-x-auto no-scrollbar pb-1 ${mobile ? 'px-4' : ''}`}>
            {popularItems.map((item) => renderPoster(item))}
          </div>
        </section>
      )}
    </div>
  );
};
