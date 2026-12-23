import React, { useState } from 'react';
import { Check, CheckCircle2, Download, Heart, Play, X } from 'lucide-react';
import { findSameMovieSources, getRecommendedItems, getTrailerThumbnail, parseCastList } from '../parsers';
import { Episode, OfflineDownloadItem, TrailerVideo, VodItem } from '../types';
import { WatchHistoryState } from '../history';

interface Props {
  detail: VodItem;
  vod: VodItem[];
  playlistBadge: string;
  watchlist: Set<string>;
  downloads: Record<string, OfflineDownloadItem>;
  watchHistory: WatchHistoryState;
  detailEpisodes: Episode[];
  detailSeasons: number[];
  detailSeason: number;
  loadingEps: boolean;
  autoNext: boolean;
  onClose: () => void;
  onSelectDetail: (item: VodItem) => void;
  onPlayVod: (title: string, subtitle: string, url: string, item?: VodItem, episodeId?: string, episodeLabel?: string) => void;
  onOpenTrailer: (url: string, title?: string) => void;
  onToggleWatchlist: (id: string) => void;
  onToggleDownload: (item: VodItem, targetUrl?: string, customId?: string, customTitle?: string) => void;
  onSetSeason: (season: number) => void;
  onToggleAutoNext: () => void;
  onToggleWatchedEpisode: (episodeId: string) => void;
}

export const VodDetailModal: React.FC<Props> = ({
  detail,
  vod,
  playlistBadge,
  watchlist,
  downloads,
  watchHistory,
  detailEpisodes,
  detailSeasons,
  detailSeason,
  loadingEps,
  autoNext,
  onClose,
  onSelectDetail,
  onPlayVod,
  onOpenTrailer,
  onToggleWatchlist,
  onToggleDownload,
  onSetSeason,
  onToggleAutoNext,
  onToggleWatchedEpisode
}) => {
  const [sourcesOpen, setSourcesOpen] = useState(false);
  const [detailScrolled, setDetailScrolled] = useState(false);

  const savedProg = watchHistory.itemProgress?.[detail.id] ?? 0;
  const recentEntry = watchHistory.recent?.find((r) => r.id === detail.id);
  const allEps = detail.episodes || [];
  const inProgressEp =
    detail.type === 'series'
      ? (recentEntry?.episodeId
          ? allEps.find(
              (e) =>
                e.id === recentEntry.episodeId &&
                !watchHistory.watchedEpisodes?.[e.id] &&
                (watchHistory.episodeProgress?.[e.id] ?? 0) < 0.95
            )
          : undefined) ||
        allEps.find((e) => {
          const ep = watchHistory.episodeProgress?.[e.id] ?? 0;
          return ep > 0.02 && ep < 0.95 && !watchHistory.watchedEpisodes?.[e.id];
        })
      : undefined;
  const nextEp =
    detail.type === 'series'
      ? inProgressEp ||
        allEps.find(
          (e) => !watchHistory.watchedEpisodes?.[e.id] && (watchHistory.episodeProgress?.[e.id] ?? 0) < 0.95
        ) ||
        allEps[0]
      : undefined;
  const activeTargetEp = nextEp || detailEpisodes[0] || allEps[0];
  const activeEpProg =
    detail.type === 'series'
      ? activeTargetEp
        ? watchHistory.episodeProgress?.[activeTargetEp.id] ??
          (recentEntry?.episodeId === activeTargetEp.id ? savedProg : 0)
        : savedProg
      : savedProg;
  const dlKey = detail.type === 'series' && activeTargetEp ? activeTargetEp.id : detail.id;
  const dlUrl =
    detail.type === 'series' && activeTargetEp
      ? activeTargetEp.streamUrl || detail.streamUrl || ''
      : detail.streamUrl || '';
  const dlTitle =
    detail.type === 'series' && activeTargetEp
      ? `${detail.title} S${activeTargetEp.season}E${activeTargetEp.number}`
      : detail.title;
  const dlState = downloads[dlKey];
  const sameSources = findSameMovieSources(detail, vod);
  const fallbackCast = parseCastList(detail.cast, detail.director);
  const castItems = detail.castMembers?.length
    ? detail.castMembers.map((c) => ({
        name: c.name,
        role: c.character || 'Besetzung',
        profileUrl: c.profileUrl,
        initials:
          c.name
            .split(/\s+/)
            .filter(Boolean)
            .slice(0, 2)
            .map((p) => p[0]?.toUpperCase() ?? '')
            .join('') || '?'
      }))
    : fallbackCast.map((c) => ({
        name: c.name,
        role: c.role,
        profileUrl: undefined as string | undefined,
        initials: c.initials
      }));

  const recommendations = getRecommendedItems(detail, vod, 16);
  const trailerCards: TrailerVideo[] =
    detail.trailers && detail.trailers.length > 0
      ? detail.trailers
      : detail.trailerUrl
      ? [
          {
            title: 'Official Trailer',
            kind: 'Trailer',
            url: detail.trailerUrl,
            thumb: getTrailerThumbnail(detail.trailerUrl, detail.backdropUrl || detail.posterUrl)
          }
        ]
      : [
          {
            title: `${detail.title} Trailer`,
            kind: 'YouTube Suche',
            url: `https://www.youtube.com/results?search_query=${encodeURIComponent(
              `${detail.title}${detail.year && detail.year !== '—' ? ` ${detail.year}` : ''} Trailer`
            )}`,
            thumb: detail.backdropUrl || detail.posterUrl
          }
        ];

  return (
    <div className="fixed inset-0 z-30 bg-[#0a0a0d] overflow-hidden">
      {/* Large fixed banner behind scrollable content */}
      <div
        className={`fixed inset-x-0 top-0 h-[56vh] pointer-events-none bg-gradient-to-br ${
          detail.gradient || 'from-slate-800/70 to-[#0a0a0d]'
        }`}
      >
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
          <div
            className={`text-sm font-semibold text-white truncate px-3 transition-opacity duration-200 ${
              detailScrolled ? 'opacity-100' : 'opacity-0'
            }`}
          >
            {detail.title}
          </div>
          <button
            aria-label="Schließen"
            onClick={() => {
              setSourcesOpen(false);
              onClose();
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
              {[
                detail.genre,
                detail.year !== '—' ? detail.year : '',
                detail.durationOrSeasons !== '—' ? detail.durationOrSeasons : ''
              ]
                .filter(Boolean)
                .join(' · ')}
            </p>
          </div>

          {activeEpProg > 0 && activeEpProg < 0.95 && (
            <div className="mt-3 flex items-center gap-2.5">
              <div className="flex-1 h-1.5 rounded-full bg-white/15 overflow-hidden">
                <div className="h-full bg-white" style={{ width: `${Math.round(activeEpProg * 100)}%` }} />
              </div>
              <span className="text-xs text-white/70 tabular-nums">{Math.round(activeEpProg * 100)} %</span>
            </div>
          )}

          {/* Primary Play Button */}
          <div className="mt-4">
            {detail.type === 'movie' ? (
              <button
                onClick={() => onPlayVod(detail.title, detail.genre, detail.streamUrl ?? '', detail)}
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
                    onPlayVod(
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
                  {nextEp
                    ? activeEpProg > 0.02 && activeEpProg < 0.94
                      ? `S${nextEp.season}E${nextEp.number} fortsetzen (${Math.round(activeEpProg * 100)} %)`
                      : `S${nextEp.season}E${nextEp.number} abspielen`
                    : 'Serie abspielen'}
                </span>
              </button>
            )}
          </div>

          {/* Secondary Action Row: Favorisieren, Download, Andere Quellen */}
          <div className="relative flex items-center gap-2.5 mt-3">
            <button
              aria-label="Favorisieren"
              onClick={() => onToggleWatchlist(detail.id)}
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
              onClick={() => onToggleDownload(detail, dlUrl, dlKey, dlTitle)}
              disabled={!dlUrl && dlState?.status !== 'completed' && dlState?.status !== 'downloading'}
              className={`w-12 h-12 rounded-full backdrop-blur-xl border flex items-center justify-center shrink-0 active:scale-95 transition-transform disabled:opacity-40 ${
                dlState?.status === 'completed'
                  ? 'bg-emerald-500/25 border-emerald-400/50 text-emerald-300'
                  : dlState?.status === 'downloading'
                  ? 'bg-sky-500/25 border-sky-400/50 text-sky-300'
                  : 'bg-white/12 border-white/15 text-white'
              }`}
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
                            onSelectDetail(src);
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
          {detail.synopsis && <p className="text-white/90 text-[15px] mt-5 leading-relaxed">{detail.synopsis}</p>}

          {/* Offline status indicator */}
          {dlState && (
            <div className="mt-4 rounded-2xl bg-white/8 backdrop-blur-md border border-white/10 px-3.5 py-2.5 flex items-center justify-between gap-3 text-xs">
              <span className="text-white/85 truncate">
                {dlState.status === 'completed'
                  ? `Offline verfügbar${dlState.totalBytes > 0 ? ` (${(dlState.totalBytes / (1024 * 1024)).toFixed(1)} MB)` : ''}`
                  : dlState.status === 'downloading'
                  ? `Wird heruntergeladen … ${Math.round((dlState.progress || 0) * 100)} %`
                  : `Download fehlgeschlagen${dlState.error ? `: ${dlState.error}` : ''}`}
              </span>
              <button
                onClick={() => onToggleDownload(detail, dlUrl, dlKey, dlTitle)}
                className="text-rose-400 font-semibold shrink-0"
              >
                {dlState.status === 'downloading' ? 'Abbrechen' : 'Entfernen'}
              </button>
            </div>
          )}

          {/* BESETZUNG */}
          {castItems.length > 0 && (
            <section className="mt-6">
              <h3 className="text-xs font-semibold uppercase tracking-wider text-white/55 mb-3">Besetzung</h3>
              <div className="flex gap-4 overflow-x-auto no-scrollbar pb-1">
                {castItems.map((person) => (
                  <div key={`${person.name}-${person.role}`} className="flex items-center gap-3 shrink-0 w-52">
                    <div className="w-14 h-14 rounded-full bg-white/12 border border-white/15 overflow-hidden flex items-center justify-center text-sm font-bold text-white/85 shrink-0">
                      {person.profileUrl ? (
                        <img src={person.profileUrl} alt={person.name} className="w-full h-full object-cover" loading="lazy" />
                      ) : (
                        person.initials
                      )}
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
                  onClick={() => onOpenTrailer(vid.url, `${detail.title} · ${vid.title}`)}
                  className="w-64 shrink-0 text-left active:scale-[0.98] transition-transform"
                >
                  <div className="relative aspect-video rounded-2xl overflow-hidden bg-white/10 border border-white/10">
                    {vid.thumb && <img src={vid.thumb} alt={vid.title} className="w-full h-full object-cover" loading="lazy" />}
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
                    onClick={() => onSelectDetail(rec)}
                    className="w-32 shrink-0 text-left active:scale-95 transition-transform"
                  >
                    <div
                      className={`aspect-[2/3] rounded-2xl overflow-hidden bg-gradient-to-br ${rec.gradient} border border-white/10`}
                    >
                      {rec.posterUrl && (
                        <img src={rec.posterUrl} alt={rec.title} className="w-full h-full object-cover" loading="lazy" />
                      )}
                    </div>
                    <div className="mt-1.5 text-sm font-medium text-white line-clamp-2 leading-snug">{rec.title}</div>
                    {rec.year && rec.year !== '—' && <div className="text-xs text-white/50">{rec.year}</div>}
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
                  onClick={onToggleAutoNext}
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
                      onClick={() => onSetSeason(s)}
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
                    const epProg = watchHistory.episodeProgress?.[e.id] ?? 0;
                    const epDl = downloads[e.id];
                    return (
                      <li key={e.id} className="glass rounded-2xl relative flex items-stretch overflow-hidden">
                        <button
                          onClick={() =>
                            onPlayVod(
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
                              {watched ? ' · Gesehen' : epProg > 0.02 && epProg < 0.95 ? ` · ${Math.round(epProg * 100)} %` : ''}
                              {epDl?.status === 'completed' ? ' · Offline' : ''}
                            </span>
                          </span>
                        </button>
                        {!watched && epProg > 0.02 && epProg < 0.95 && (
                          <div className="absolute bottom-0 left-0 right-0 h-[2.5px] bg-white/15 pointer-events-none">
                            <div className="h-full bg-white/85" style={{ width: `${Math.round(epProg * 100)}%` }} />
                          </div>
                        )}
                        <button
                          onClick={() =>
                            onToggleDownload(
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
                          onClick={() => onToggleWatchedEpisode(e.id)}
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
};
