import React, { useEffect, useRef, useState } from 'react';
import { ChevronDown, ChevronLeft, List, Maximize, Pause, PictureInPicture2, Play, Star, X } from 'lucide-react';
import { Channel } from '../types';
import { useHlsVideo } from '../hooks';

interface Props {
  url: string;
  title: string;
  subtitle: string;
  live: boolean;
  groups: string[];
  group: string;
  channels: Channel[];
  active: Channel | null;
  favorites: Set<string>;
  onSelectGroup: (g: string) => void;
  onSelectChannel: (c: Channel) => void;
  onZap: (delta: number) => void;
  onToggleFav: (id: string) => void;
  onClose: () => void;
}

const fmtTime = (s: number) => {
  if (!isFinite(s)) return '0:00';
  const m = Math.floor(s / 60);
  const sec = Math.floor(s % 60);
  return `${m}:${String(sec).padStart(2, '0')}`;
};

export const MobilePlayer: React.FC<Props> = (p) => {
  const videoRef = useRef<HTMLVideoElement>(null);
  const [controls, setControls] = useState(true);
  const [sheet, setSheet] = useState(false);
  const [playing, setPlaying] = useState(true);
  const [cur, setCur] = useState(0);
  const [dur, setDur] = useState(0);
  const [toast, setToast] = useState('');
  const touch = useRef<{ x: number; y: number; t: number } | null>(null);
  const hideTimer = useRef<number>();

  useHlsVideo(videoRef, p.url);

  const poke = () => {
    setControls(true);
    window.clearTimeout(hideTimer.current);
    hideTimer.current = window.setTimeout(() => setControls(false), 4000);
  };

  useEffect(() => {
    poke();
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
    const onTime = () => setCur(v.currentTime);
    const onMeta = () => setDur(v.duration);
    const onPlay = () => setPlaying(true);
    const onPause = () => setPlaying(false);
    v.addEventListener('timeupdate', onTime);
    v.addEventListener('loadedmetadata', onMeta);
    v.addEventListener('play', onPlay);
    v.addEventListener('pause', onPause);
    return () => {
      v.removeEventListener('timeupdate', onTime);
      v.removeEventListener('loadedmetadata', onMeta);
      v.removeEventListener('play', onPlay);
      v.removeEventListener('pause', onPause);
    };
  }, []);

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
        className="absolute inset-0 w-full h-full object-contain bg-black"
        autoPlay
        playsInline
        {...({ 'webkit-playsinline': 'true' } as object)}
      />

      {/* zap toast */}
      {toast && (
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
            <button onClick={pip} className="btn-round" aria-label="Bild-in-Bild">
              <PictureInPicture2 className="w-5 h-5" />
            </button>
            <button onClick={fullscreen} className="btn-round" aria-label="Vollbild">
              <Maximize className="w-5 h-5" />
            </button>
          </div>

          {/* center play/pause */}
          <div className="absolute inset-0 flex items-center justify-center pointer-events-none">
            <button
              onClick={(e) => {
                e.stopPropagation();
                togglePlay();
              }}
              className="pointer-events-auto w-20 h-20 rounded-full glass-strong flex items-center justify-center active:scale-95 transition"
              aria-label={playing ? 'Pause' : 'Abspielen'}
            >
              {playing ? <Pause className="w-9 h-9 fill-white" /> : <Play className="w-9 h-9 fill-white ml-1" />}
            </button>
          </div>

          {/* bottom bar */}
          <div
            className="absolute bottom-0 inset-x-0 px-4 pt-8 bg-gradient-to-t from-black/80 to-transparent space-y-3"
            style={{ paddingBottom: 'max(16px, env(safe-area-inset-bottom))' }}
            onClick={(e) => e.stopPropagation()}
          >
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
                  className="flex-1 accent-white h-8"
                />
                <span>-{fmtTime(Math.max(0, dur - cur))}</span>
              </div>
            )}
            {p.live && (
              <div className="flex items-center gap-2.5">
                <button onClick={() => setSheet(true)} className="btn-pill flex-1">
                  <List className="w-4 h-4" /> Senderliste
                </button>
                {p.active && (
                  <button
                    onClick={() => p.onToggleFav(p.active!.id)}
                    className="btn-round"
                    aria-label="Favorit"
                  >
                    <Star className={`w-5 h-5 ${p.favorites.has(p.active.id) ? 'fill-yellow-400 text-yellow-400' : ''}`} />
                  </button>
                )}
              </div>
            )}
            {p.live && <div className="text-center text-[11px] text-white/50">Wische hoch / runter zum Umschalten</div>}
          </div>
        </>
      )}

      {/* bottom sheet channel list */}
      {sheet && (
        <div className="absolute inset-0 z-10 flex flex-col justify-end bg-black/50" onClick={(e) => { e.stopPropagation(); setSheet(false); }}>
          <div
            className="glass-strong rounded-t-[28px] flex flex-col"
            style={{ maxHeight: '72dvh', paddingBottom: 'max(12px, env(safe-area-inset-bottom))' }}
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-center justify-between px-4 pt-3 pb-2">
              <div className="mx-auto absolute left-1/2 -translate-x-1/2 top-2 w-10 h-1 rounded-full bg-white/30" />
              <h3 className="text-lg font-semibold mt-2">Senderliste</h3>
              <button onClick={() => setSheet(false)} className="btn-round mt-2" aria-label="Schließen">
                <ChevronDown className="w-5 h-5" />
              </button>
            </div>
            <div className="flex gap-2 overflow-x-auto px-4 pb-2 no-scrollbar">
              {p.groups.map((g) => (
                <button key={g} onClick={() => p.onSelectGroup(g)} className={`chip ${p.group === g ? 'pill-active' : ''}`}>
                  {g}
                </button>
              ))}
            </div>
            <div className="overflow-y-auto px-3 pb-2 space-y-1.5 overscroll-contain">
              {p.channels.map((c) => {
                const on = c.id === p.active?.id;
                return (
                  <button
                    key={c.id}
                    onClick={() => {
                      p.onSelectChannel(c);
                      setSheet(false);
                    }}
                    className={`w-full text-left px-3 py-3 rounded-2xl min-h-[56px] active:scale-[0.98] transition ${on ? 'pill-active' : 'bg-white/5'}`}
                  >
                    <div className="flex items-center gap-3">
                      <span className="text-xs opacity-60 w-5">{c.number}</span>
                      <div className="min-w-0 flex-1">
                        <div className="text-sm font-semibold truncate">{c.name}</div>
                        <div className="text-xs opacity-70 truncate">{c.show || c.group}</div>
                      </div>
                      {p.favorites.has(c.id) && <Star className="w-4 h-4 fill-yellow-400 text-yellow-400" />}
                    </div>
                  </button>
                );
              })}
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
