import React, { useEffect, useMemo, useRef, useState } from 'react';
import { AlertCircle, Check, ChevronDown, ChevronLeft, ExternalLink, FastForward, List, Maximize, Minimize2, Pause, PictureInPicture2, Play, Rewind, SkipBack, SkipForward, Star, Tv, Volume2, VolumeX, X } from 'lucide-react';
import { Channel } from '../types';
import { openInExternalVlc, useHlsVideo } from '../hooks';
import { VirtualList } from './VirtualList';

interface Props {
  url: string;
  title: string;
  subtitle: string;
  live: boolean;
  startPosition?: number;
  hasPrev?: boolean;
  hasNext?: boolean;
  groups: string[];
  group: string;
  channels: Channel[];
  active: Channel | null;
  favorites: Set<string>;
  onSelectGroup: (g: string) => void;
  onSelectChannel: (c: Channel) => void;
  onZap: (delta: number) => void;
  onPrevItem?: () => void;
  onNextItem?: () => void;
  onToggleFav: (id: string) => void;
  onProgress?: (progress: number) => void;
  onEnded?: () => void;
  onClose: () => void;
}

const fmtTime = (s: number) => {
  if (!isFinite(s) || s < 0) return '0:00';
  const m = Math.floor(s / 60);
  const sec = Math.floor(s % 60);
  return `${m}:${String(sec).padStart(2, '0')}`;
};

export const MobilePlayer: React.FC<Props> = (p) => {
  const videoRef = useRef<HTMLVideoElement>(null);
  const [controls, setControls] = useState(true);
  const [sheet, setSheet] = useState(false);
  const [showGroups, setShowGroups] = useState(false);
  const [playing, setPlaying] = useState(true);
  const [muted, setMuted] = useState(false);
  const [zoomCover, setZoomCover] = useState(false);
  const [cur, setCur] = useState(0);
  const [dur, setDur] = useState(0);
  const [toast, setToast] = useState('');
  const [streamError, setStreamError] = useState<string | null>(null);
  const [reloadKey, setReloadKey] = useState(0);
  const touch = useRef<{ x: number; y: number; t: number } | null>(null);
  const hideTimer = useRef<number>();
  const lastReportedPct = useRef(0);

  useHlsVideo(videoRef, p.url, reloadKey, setStreamError, p.live ? 0 : p.startPosition || 0);

  const activeIndex = useMemo(
    () => Math.max(0, p.channels.findIndex((c) => c.id === p.active?.id)),
    [p.channels, p.active?.id]
  );

  const poke = () => {
    setControls(true);
    window.clearTimeout(hideTimer.current);
    hideTimer.current = window.setTimeout(() => setControls(false), 4000);
  };

  useEffect(() => {
    poke();
    setStreamError(null);
    lastReportedPct.current = 0;
    setToast(p.title);
    const id = window.setTimeout(() => setToast(''), 1800);
    return () => {
      window.clearTimeout(id);
      window.clearTimeout(hideTimer.current);
    };
  }, [p.url]);

  useEffect(() => {
    const v = videoRef.current;
    if (!v) return;
    const onTime = () => {
      setCur(v.currentTime);
      if (!p.live && Number.isFinite(v.duration) && v.duration > 0 && p.onProgress) {
        const pct = Math.max(0, Math.min(1, v.currentTime / v.duration));
        if (Math.abs(pct - lastReportedPct.current) >= 0.015) {
          lastReportedPct.current = pct;
          p.onProgress(pct);
        }
      }
    };
    const onMeta = () => setDur(v.duration);
    const onPlay = () => setPlaying(true);
    const onPause = () => setPlaying(false);
    const onEnd = () => {
      if (!p.live) {
        p.onProgress?.(1);
        p.onEnded?.();
      }
    };
    v.addEventListener('timeupdate', onTime);
    v.addEventListener('loadedmetadata', onMeta);
    v.addEventListener('play', onPlay);
    v.addEventListener('pause', onPause);
    v.addEventListener('ended', onEnd);
    return () => {
      v.removeEventListener('timeupdate', onTime);
      v.removeEventListener('loadedmetadata', onMeta);
      v.removeEventListener('play', onPlay);
      v.removeEventListener('pause', onPause);
      v.removeEventListener('ended', onEnd);
    };
  }, [p.live, p.url]);

  const onTouchStart = (e: React.TouchEvent) => {
    const t = e.touches[0];
    touch.current = { x: t.clientX, y: t.clientY, t: Date.now() };
  };
  const onTouchEnd = (e: React.TouchEvent) => {
    const s = touch.current;
    touch.current = null;
    if (!s || sheet) return;
    const t = e.changedTouches[0];
    const dx = t.clientX - s.x;
    const dy = t.clientY - s.y;
    if (p.live && Math.abs(dy) > 70 && Math.abs(dy) > Math.abs(dx) * 1.5 && Date.now() - s.t < 600) {
      p.onZap(dy < 0 ? 1 : -1); // swipe up = next, swipe down = previous
    }
  };

  const togglePlay = () => {
    const v = videoRef.current;
    if (!v) return;
    if (v.paused) v.play().catch(() => {});
    else v.pause();
    poke();
  };

  const seekBy = (delta: number) => {
    const v = videoRef.current;
    if (!v || p.live) return;
    const maxDur = Number.isFinite(v.duration) && v.duration > 0 ? v.duration : Infinity;
    v.currentTime = Math.max(0, Math.min(maxDur, v.currentTime + delta));
    poke();
  };

  const pip = async () => {
    const v = videoRef.current as any;
    try {
      if (document.pictureInPictureElement) await (document as any).exitPictureInPicture();
      else if (v?.webkitSetPresentationMode) v.webkitSetPresentationMode('picture-in-picture');
      else if (v?.requestPictureInPicture) await v.requestPictureInPicture();
    } catch {
      /* PiP not available */
    }
  };

  const fullscreen = () => {
    const v = videoRef.current as any;
    if (v?.webkitEnterFullscreen) v.webkitEnterFullscreen();
    else if (v?.requestFullscreen) v.requestFullscreen();
  };

  return (
    <div
      className="fixed inset-0 z-50 bg-black select-none"
      style={{ touchAction: 'pan-x' }}
      onTouchStart={onTouchStart}
      onTouchEnd={onTouchEnd}
      onClick={() => (controls ? setControls(false) : poke())}
    >
      <video
        ref={videoRef}
        className={`absolute inset-0 w-full h-full ${zoomCover ? 'object-cover' : 'object-contain'} bg-black`}
        autoPlay
        playsInline
        {...({ 'webkit-playsinline': 'true' } as object)}
      />

      {/* Stream playback error card */}
      {streamError && !sheet && (
        <div
          className="absolute inset-0 z-10 flex items-center justify-center p-6"
          onClick={(e) => e.stopPropagation()}
        >
          <div className="glass-strong rounded-3xl p-5 max-w-xs w-full text-center space-y-3">
            <AlertCircle className="w-8 h-8 text-amber-400 mx-auto" />
            <div className="font-semibold text-base truncate">{p.title}</div>
            <p className="text-xs text-white/75">{streamError}</p>
            <div className="flex flex-col gap-2 pt-1">
              <button
                onClick={() => {
                  setStreamError(null);
                  setReloadKey((k) => k + 1);
                }}
                className="btn-pill pill-active w-full text-sm font-semibold"
              >
                Erneut versuchen
              </button>
              {Boolean((window as any).webkit?.messageHandlers?.nativePlay) && (
                <button
                  onClick={() => {
                    (window as any).webkit.messageHandlers.nativePlay.postMessage({
                      url: p.url,
                      title: p.title,
                      subtitle: p.subtitle,
                      live: p.live
                    });
                  }}
                  className="btn-pill w-full text-xs font-semibold text-center bg-sky-500/25 border border-sky-400/40 text-sky-100"
                >
                  Im nativen VLCKit-Player öffnen
                </button>
              )}
              <button
                onClick={() => openInExternalVlc(p.url, p.title)}
                className="btn-pill w-full text-xs font-semibold text-center bg-orange-500/25 border border-orange-400/40 text-orange-100 flex items-center justify-center gap-1.5"
              >
                <ExternalLink className="w-3.5 h-3.5" /> In VLC öffnen
              </button>
              <div className="flex gap-2">
                {p.live && (
                  <button
                    onClick={() => p.onZap(1)}
                    className="btn-pill flex-1 text-xs font-semibold"
                  >
                    Nächster
                  </button>
                )}
                <button onClick={p.onClose} className="btn-pill flex-1 text-xs font-semibold">
                  Zurück
                </button>
              </div>
            </div>
          </div>
        </div>
      )}

      {/* zap toast */}
      {toast && !streamError && (
        <div className="absolute top-1/2 left-1/2 -translate-x-1/2 -translate-y-1/2 glass-strong rounded-2xl px-6 py-3 text-lg font-semibold pointer-events-none">
          {toast}
        </div>
      )}

      {controls && (
        <>
          {/* top bar */}
          <div
            className="absolute top-0 inset-x-0 px-3 pb-6 flex items-center gap-2 bg-gradient-to-b from-black/70 to-transparent"
            style={{ paddingTop: 'max(12px, env(safe-area-inset-top))' }}
            onClick={(e) => e.stopPropagation()}
          >
            <button onClick={p.onClose} className="btn-round" aria-label="Zurück">
              <ChevronLeft className="w-6 h-6" />
            </button>
            <div className="min-w-0 flex-1">
              <div className="flex items-center gap-2">
                {p.live && <span className="w-2 h-2 rounded-full bg-red-500 shrink-0" />}
                <span className="font-semibold truncate">{p.title}</span>
              </div>
              {p.subtitle && <div className="text-xs text-white/70 truncate">{p.subtitle}</div>}
            </div>
            <button
              onClick={() => setZoomCover((z) => !z)}
              className={`btn-round ${zoomCover ? 'pill-active' : ''}`}
              aria-label={zoomCover ? 'Einpassen' : 'Zoom'}
              title={zoomCover ? 'Einpassen' : 'Zoom'}
            >
              <Minimize2 className="w-4 h-4" />
            </button>
            <button
              onClick={() => openInExternalVlc(p.url, p.title)}
              className="btn-round"
              aria-label="In VLC öffnen"
              title="In VLC öffnen"
            >
              <ExternalLink className="w-4 h-4" />
            </button>
            <button onClick={pip} className="btn-round" aria-label="Bild-in-Bild">
              <PictureInPicture2 className="w-5 h-5" />
            </button>
            <button onClick={fullscreen} className="btn-round" aria-label="Vollbild">
              <Maximize className="w-5 h-5" />
            </button>
          </div>

          {/* center transport controls: Vorherige, -10s, Play/Pause, +10s, Nächste */}
          {!streamError && (
            <div className="absolute inset-0 flex items-center justify-center gap-3.5 pointer-events-none">
              <button
                onClick={(e) => {
                  e.stopPropagation();
                  if (p.live) p.onZap(-1);
                  else p.onPrevItem?.();
                  poke();
                }}
                disabled={!p.live && !p.hasPrev}
                className="pointer-events-auto w-12 h-12 rounded-full glass-strong flex items-center justify-center active:scale-95 transition disabled:opacity-35"
                aria-label="Vorherige"
              >
                <SkipBack className="w-5 h-5" />
              </button>
              {!p.live && (
                <button
                  onClick={(e) => {
                    e.stopPropagation();
                    seekBy(-10);
                  }}
                  className="pointer-events-auto w-13 h-13 p-3.5 rounded-full glass-strong flex items-center justify-center active:scale-95 transition"
                  aria-label="10 Sekunden zurück"
                >
                  <Rewind className="w-5 h-5" />
                </button>
              )}
              <button
                onClick={(e) => {
                  e.stopPropagation();
                  togglePlay();
                }}
                className="pointer-events-auto w-18 h-18 p-5 rounded-full bg-white text-black shadow-xl flex items-center justify-center active:scale-95 transition"
                aria-label={playing ? 'Pause' : 'Abspielen'}
              >
                {playing ? <Pause className="w-8 h-8 fill-black" /> : <Play className="w-8 h-8 fill-black ml-0.5" />}
              </button>
              {!p.live && (
                <button
                  onClick={(e) => {
                    e.stopPropagation();
                    seekBy(10);
                  }}
                  className="pointer-events-auto w-13 h-13 p-3.5 rounded-full glass-strong flex items-center justify-center active:scale-95 transition"
                  aria-label="10 Sekunden vor"
                >
                  <FastForward className="w-5 h-5" />
                </button>
              )}
              <button
                onClick={(e) => {
                  e.stopPropagation();
                  if (p.live) p.onZap(1);
                  else p.onNextItem?.();
                  poke();
                }}
                disabled={!p.live && !p.hasNext}
                className="pointer-events-auto w-12 h-12 rounded-full glass-strong flex items-center justify-center active:scale-95 transition disabled:opacity-35"
                aria-label="Nächste"
              >
                <SkipForward className="w-5 h-5" />
              </button>
            </div>
          )}

          {/* bottom frosted transport deck */}
          <div
            className="absolute bottom-0 inset-x-0 px-3 pt-8 bg-gradient-to-t from-black/85 to-transparent"
            style={{ paddingBottom: 'max(14px, env(safe-area-inset-bottom))' }}
            onClick={(e) => e.stopPropagation()}
          >
            <div className="glass-strong rounded-3xl px-4 py-3 space-y-2.5">
              {!p.live && (
                <div className="flex items-center gap-3 text-xs tabular-nums">
                  <span>{fmtTime(cur)}</span>
                  <input
                    type="range"
                    min={0}
                    max={dur || 1}
                    step={1}
                    value={cur}
                    onChange={(e) => {
                      if (videoRef.current) videoRef.current.currentTime = Number(e.target.value);
                      poke();
                    }}
                    className="flex-1 accent-white h-6"
                  />
                  <span>-{fmtTime(Math.max(0, dur - cur))}</span>
                </div>
              )}

              {/* Bottom transport buttons row */}
              <div className="flex items-center justify-between gap-2">
                <button
                  onClick={() => {
                    if (p.live) p.onZap(-1);
                    else p.onPrevItem?.();
                    poke();
                  }}
                  disabled={!p.live && !p.hasPrev}
                  className="btn-round !w-10 !h-10 disabled:opacity-35"
                  aria-label="Vorherige"
                >
                  <SkipBack className="w-4 h-4" />
                </button>
                {!p.live && (
                  <button
                    onClick={() => seekBy(-10)}
                    className="chip !px-2.5 !py-1.5 text-xs font-semibold"
                    aria-label="Zurück 10s"
                  >
                    -10s
                  </button>
                )}
                <button
                  onClick={togglePlay}
                  className="px-4 py-2 rounded-full bg-white text-black text-xs font-bold flex items-center gap-1.5 active:scale-95 transition"
                  aria-label={playing ? 'Pause' : 'Wiedergeben'}
                >
                  {playing ? <Pause className="w-4 h-4 fill-black" /> : <Play className="w-4 h-4 fill-black" />}
                  {playing ? 'Pause' : 'Play'}
                </button>
                {!p.live && (
                  <button
                    onClick={() => seekBy(10)}
                    className="chip !px-2.5 !py-1.5 text-xs font-semibold"
                    aria-label="Vor 10s"
                  >
                    +10s
                  </button>
                )}
                <button
                  onClick={() => {
                    if (p.live) p.onZap(1);
                    else p.onNextItem?.();
                    poke();
                  }}
                  disabled={!p.live && !p.hasNext}
                  className="btn-round !w-10 !h-10 disabled:opacity-35"
                  aria-label="Nächste"
                >
                  <SkipForward className="w-4 h-4" />
                </button>
                <button
                  onClick={() => {
                    const v = videoRef.current;
                    if (v) {
                      v.muted = !v.muted;
                      setMuted(v.muted);
                    }
                    poke();
                  }}
                  className="btn-round !w-10 !h-10"
                  aria-label={muted ? 'Ton aktivieren' : 'Stumm'}
                >
                  {muted ? <VolumeX className="w-4 h-4 text-amber-300" /> : <Volume2 className="w-4 h-4" />}
                </button>
              </div>

              {p.live && (
                <div className="flex items-center gap-2 pt-0.5">
                  <button
                    onClick={() => {
                      setShowGroups(false);
                      setSheet(true);
                    }}
                    className="btn-pill flex-1 !min-h-[40px] text-xs font-semibold"
                  >
                    <List className="w-4 h-4" /> Senderliste &amp; Gruppen
                  </button>
                  {p.active && (
                    <button
                      onClick={() => p.onToggleFav(p.active!.id)}
                      className="btn-round !w-10 !h-10"
                      aria-label="Favorit"
                    >
                      <Star className={`w-4 h-4 ${p.favorites.has(p.active.id) ? 'fill-yellow-400 text-yellow-400' : ''}`} />
                    </button>
                  )}
                </div>
              )}
            </div>
          </div>
        </>
      )}

      {/* bottom sheet channel list with groups dropdown inside the arrow button */}
      {sheet && (
        <div
          className="absolute inset-0 z-10 flex flex-col justify-end bg-black/55"
          onClick={(e) => {
            e.stopPropagation();
            setShowGroups(false);
            setSheet(false);
          }}
        >
          <div
            className="glass-strong rounded-t-[28px] flex flex-col relative overflow-hidden"
            style={{ maxHeight: '76dvh', paddingBottom: 'max(12px, env(safe-area-inset-bottom))' }}
            onClick={(e) => e.stopPropagation()}
          >
            {/* Grab handle */}
            <div className="pt-2.5 pb-1 flex justify-center shrink-0">
              <div className="w-10 h-1 rounded-full bg-white/30" />
            </div>

            {/* Header: Senderliste + active group subtitle + arrow button listing ALL groups + close */}
            <div className="flex items-center justify-between gap-2 px-4 pt-1 pb-3 border-b border-white/10 shrink-0">
              <button
                onClick={() => setShowGroups((v) => !v)}
                className="min-w-0 flex-1 text-left cursor-pointer"
              >
                <h3 className="text-lg font-semibold leading-tight">
                  {showGroups ? 'Gruppen' : 'Senderliste'}
                </h3>
                <p className="text-xs text-white/60 truncate mt-0.5">
                  {showGroups
                    ? `${p.groups.length} Gruppen verfügbar`
                    : `${p.group} · ${p.channels.length} Sender`}
                </p>
              </button>

              <div className="flex items-center gap-2 shrink-0">
                <button
                  onClick={() => setShowGroups((v) => !v)}
                  className={`btn-round transition ${showGroups ? 'pill-active' : ''}`}
                  aria-label="Alle Gruppen anzeigen"
                  title="Alle Gruppen anzeigen"
                >
                  <ChevronDown
                    className={`w-5 h-5 transition-transform duration-200 ${showGroups ? 'rotate-180' : ''}`}
                  />
                </button>
                <button
                  onClick={() => {
                    setShowGroups(false);
                    setSheet(false);
                  }}
                  className="btn-round"
                  aria-label="Schließen"
                >
                  <X className="w-5 h-5" />
                </button>
              </div>
            </div>

            {/* Either full scrollable Groups list (when arrow button clicked) OR Channel list */}
            {showGroups ? (
              <div className="overflow-y-auto px-3 py-2.5 space-y-1.5 overscroll-contain">
                {p.groups.map((g) => {
                  const selected = p.group === g;
                  return (
                    <button
                      key={g}
                      onClick={() => {
                        p.onSelectGroup(g);
                        setShowGroups(false);
                      }}
                      className={`w-full text-left px-4 py-3 rounded-2xl min-h-[50px] flex items-center justify-between gap-3 active:scale-[0.98] transition ${
                        selected ? 'pill-active font-semibold' : 'bg-white/5 text-white/90 active:bg-white/15'
                      }`}
                    >
                      <span className="text-sm truncate">{g}</span>
                      {selected && <Check className="w-4 h-4 shrink-0" />}
                    </button>
                  );
                })}
              </div>
            ) : (
              <VirtualList
                items={p.channels}
                estimateSize={58}
                gap={6}
                className="px-3 py-2.5 overscroll-contain flex-1 min-h-[200px]"
                scrollToIndex={activeIndex}
                getItemKey={(c) => c.id}
                empty={
                  <div className="text-center text-white/55 py-10 text-sm space-y-3">
                    <p>Keine Sender in „{p.group}“.</p>
                    <button onClick={() => setShowGroups(true)} className="chip text-xs font-semibold">
                      Andere Gruppe wählen
                    </button>
                  </div>
                }
                renderItem={(c) => {
                  const on = c.id === p.active?.id;
                  return (
                    <button
                      onClick={() => {
                        p.onSelectChannel(c);
                        setSheet(false);
                      }}
                      className={`w-full h-full text-left px-3 py-2 rounded-2xl active:scale-[0.98] transition ${
                        on ? 'pill-active' : 'bg-white/5'
                      }`}
                    >
                      <div className="flex items-center gap-3 h-full">
                        <span className="text-xs opacity-60 w-7 shrink-0 text-right tabular-nums">{c.number}</span>
                        <div className="w-9 h-9 rounded-lg bg-white/10 shrink-0 flex items-center justify-center overflow-hidden">
                          {c.logoUrl ? (
                            <img src={c.logoUrl} alt="" className="w-8 h-8 object-contain" loading="lazy" />
                          ) : (
                            <Tv className="w-4 h-4 opacity-60" />
                          )}
                        </div>
                        <div className="min-w-0 flex-1">
                          <div className="text-sm font-semibold truncate">{c.name}</div>
                          <div className="text-xs opacity-70 truncate">{c.show || c.group}</div>
                        </div>
                        {p.favorites.has(c.id) && <Star className="w-4 h-4 fill-yellow-400 text-yellow-400 shrink-0" />}
                      </div>
                    </button>
                  );
                }}
              />
            )}
          </div>
        </div>
      )}
    </div>
  );
};

