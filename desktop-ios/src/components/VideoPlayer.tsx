import React, { useEffect, useRef, useState } from 'react';
import Hls from 'hls.js';
import { Bell, PictureInPicture2, Star, Tv, X } from 'lucide-react';
import { Channel, RemoteBinding } from '../types';

const BADGE_KEYS: Record<string, string[]> = {
  Enter: ['Enter'], Space: [' '], '▲▼': ['ArrowUp', 'ArrowDown'], '◀': ['ArrowLeft'], '▶': ['ArrowRight'], Esc: ['Escape'], M: ['m'], F: ['f'], P: ['p']
};

interface VideoPlayerProps {
  streamUrl: string;
  title: string;
  subtitle: string;
  groups: string[];
  selectedGroup: string;
  channels: Channel[];
  activeChannel: Channel | null;
  favorites: Set<string>;
  showReminder: boolean;
  onSelectGroup: (group: string) => void;
  onSelectChannel: (channel: Channel) => void;
  onZap: (delta: number) => void;
  onToggleFavorite: (id: string) => void;
  onDismissReminder: () => void;
  onClose: () => void;
  bindings?: RemoteBinding[];
  onOpenSettings?: () => void;
}

export const VideoPlayer: React.FC<VideoPlayerProps> = ({
  streamUrl,
  title,
  subtitle,
  groups,
  selectedGroup,
  channels,
  activeChannel,
  favorites,
  showReminder,
  onSelectGroup,
  onSelectChannel,
  onZap,
  onToggleFavorite,
  onDismissReminder,
  onClose,
  bindings,
  onOpenSettings
}) => {
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const [showList, setShowList] = useState(false);
  const [showInfo, setShowInfo] = useState(true);
  const [nowText, setNowText] = useState(() => new Date().toLocaleTimeString('de-DE', { hour: '2-digit', minute: '2-digit' }));

  useEffect(() => {
    const id = setInterval(() => {
      setNowText(new Date().toLocaleTimeString('de-DE', { hour: '2-digit', minute: '2-digit' }));
    }, 15000);
    return () => clearInterval(id);
  }, []);

  // Attach HLS.js (Windows/Chrome/Electron) or native Safari HLS (iOS/macOS)
  useEffect(() => {
    const video = videoRef.current;
    if (!video || !streamUrl) return;
    setShowInfo(true);

    let hls: Hls | null = null;
    const isHls = /\.m3u8($|\?)/i.test(streamUrl);

    if (isHls && video.canPlayType('application/vnd.apple.mpegurl')) {
      video.src = streamUrl;
      video.play().catch(() => {});
    } else if (isHls && Hls.isSupported()) {
      hls = new Hls({ enableWorker: true });
      hls.loadSource(streamUrl);
      hls.attachMedia(video);
      hls.on(Hls.Events.MANIFEST_PARSED, () => {
        video.play().catch(() => {});
      });
    } else {
      video.src = streamUrl;
      video.play().catch(() => {});
    }

    return () => {
      if (hls) hls.destroy();
    };
  }, [streamUrl]);

  // Keyboard / remote control shortcuts (freely remappable in Settings → Fernbedienung)
  useEffect(() => {
    const run = (action: string, key: string) => {
      switch (action) {
        case 'Senderliste öffnen': setShowList((v) => !v); break;
        case 'Schnellmenü öffnen': setShowInfo(true); setShowList(true); break;
        case 'Sender wechseln': onZap(key === 'ArrowUp' ? -1 : 1); break;
        case 'Vorheriger Sender': onZap(-1); break;
        case 'Info-Leiste anzeigen': setShowInfo((v) => !v); break;
        case 'TV-Guide öffnen': onClose(); break;
        case 'Einstellungen öffnen': onOpenSettings ? onOpenSettings() : onClose(); break;
        case 'Zu Favoriten': if (activeChannel) onToggleFavorite(activeChannel.id); break;
        case 'Bild-in-Bild': togglePipRef.current(); break;
      }
    };
    const handler = (e: KeyboardEvent) => {
      const t = e.target as HTMLElement | null;
      if (t && ['INPUT', 'TEXTAREA'].includes(t.tagName)) return;
      if (e.metaKey || e.ctrlKey || e.altKey) return;
      if (e.key === 'Escape' && showList) { setShowList(false); return; }
      if (showList && e.key.startsWith('Arrow')) return;
      const k = e.key.length === 1 ? e.key.toLowerCase() : e.key;
      const row = (bindings || []).find((r) => (BADGE_KEYS[r.badge] || []).includes(k));
      if (row) {
        e.preventDefault();
        run(row.action, e.key);
      } else if (k === 'Escape') {
        onClose();
      } else if (k === 'f' && activeChannel) {
        onToggleFavorite(activeChannel.id);
      } else if (k === 'p') {
        togglePipRef.current();
      } else if (k === 'Enter' || k === ' ') {
        e.preventDefault();
        setShowList((v) => !v);
      }
    };
    window.addEventListener('keydown', handler);
    return () => window.removeEventListener('keydown', handler);
  }, [showList, activeChannel, bindings, onClose, onZap, onToggleFavorite, onOpenSettings]);

  const togglePipRef = useRef<() => void>(() => {});
  const togglePip = async () => {
    try {
      const video = videoRef.current;
      if (!video) return;
      if (document.pictureInPictureElement) await document.exitPictureInPicture();
      else if (document.pictureInPictureEnabled) await video.requestPictureInPicture();
    } catch {
      // PiP unavailable
    }
  };

  togglePipRef.current = togglePip;

  return (
    <div className="fixed inset-0 z-50 bg-black flex flex-col justify-between overflow-hidden">
      <video
        ref={videoRef}
        className="absolute inset-0 w-full h-full object-contain bg-black cursor-pointer"
        autoPlay
        playsInline
        controls={false}
        onClick={() => {
          setShowList((v) => !v);
          setShowInfo(true);
        }}
      />

      {/* Detached floating Apple TV frosted-glass channel list overlay */}
      {showList && (
        <div className="relative z-10 m-5 safe-pad glass-strong rounded-[28px] w-[min(460px,92vw)] h-[calc(100vh-40px)] flex overflow-hidden">
          <div className="w-[74px] bg-white/10 p-2 flex flex-col gap-2 items-center overflow-y-auto">
            {groups.map((grp) => (
              <button
                key={grp}
                onClick={() => onSelectGroup(grp)}
                className={`w-14 h-14 shrink-0 rounded-2xl text-[10px] font-semibold flex flex-col items-center justify-center gap-1 transition cursor-pointer ${
                  selectedGroup === grp ? 'pill-active' : 'text-white/75 hover:bg-white/15'
                }`}
              >
                <Tv className="w-4 h-4" />
                <span className="truncate w-12 text-center">{grp.slice(0, 6)}</span>
              </button>
            ))}
          </div>

          <div className="flex-1 p-4 flex flex-col min-w-0">
            <div className="flex items-center justify-between mb-3">
              <div className="min-w-0">
                <h3 className="text-lg font-semibold truncate">{selectedGroup}</h3>
                <p className="text-xs text-white/60">{channels.length} Kanäle</p>
              </div>
              <button
                onClick={() => setShowList(false)}
                className="p-2 rounded-full bg-white/10 hover:bg-white hover:text-black transition cursor-pointer"
                aria-label="Schließen"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="flex-1 overflow-y-auto space-y-1.5 pr-1">
              {channels.map((ch) => {
                const isActive = ch.id === activeChannel?.id;
                return (
                  <button
                    key={ch.id}
                    onClick={() => {
                      onSelectChannel(ch);
                      setShowList(false);
                    }}
                    className={`w-full text-left px-3 py-2.5 rounded-2xl transition cursor-pointer ${
                      isActive ? 'pill-active' : 'hover:bg-white/10'
                    }`}
                  >
                    <div className="flex items-center gap-2.5">
                      <span className="text-xs opacity-60 w-5">{ch.number}</span>
                      <div className="flex-1 min-w-0">
                        <div className="text-sm font-semibold truncate flex items-center gap-1.5">
                          <span className="truncate">{ch.name}</span>
                          {favorites.has(ch.id) && <Star className="w-3 h-3 fill-yellow-400 text-yellow-400 shrink-0" />}
                        </div>
                        <div className="text-[11px] opacity-70 truncate">{ch.show || ch.group}</div>
                      </div>
                    </div>
                    {typeof ch.progress === 'number' && (
                      <div className={`w-full h-0.5 rounded-full mt-2 overflow-hidden ${isActive ? 'bg-black/20' : 'bg-white/20'}`}>
                        <div className={`h-full ${isActive ? 'bg-black' : 'bg-white'}`} style={{ width: `${Math.round(ch.progress * 100)}%` }} />
                      </div>
                    )}
                  </button>
                );
              })}
            </div>
          </div>
        </div>
      )}

      {/* Reminder popup */}
      {showReminder && (
        <div className="absolute top-6 right-6 z-20 glass-strong rounded-2xl p-4 w-72 space-y-2.5">
          <div className="flex items-center justify-between text-xs">
            <span className="flex items-center gap-1.5 text-white/80 font-medium">
              <Bell className="w-3.5 h-3.5" /> Erinnerung
            </span>
            <span className="px-2 py-0.5 rounded bg-white/15 font-semibold">ZDF HD</span>
          </div>
          <div>
            <div className="font-semibold text-base">heute-show</div>
            <div className="text-xs text-white/65">Startet in 2 Min.</div>
          </div>
          <div className="flex gap-2">
            <button
              onClick={() => {
                const zdf = channels.find((c) => c.name.includes('ZDF')) || channels[0];
                if (zdf) onSelectChannel(zdf);
                onDismissReminder();
              }}
              className="px-3.5 py-1.5 rounded-full bg-white text-black text-xs font-semibold cursor-pointer"
            >
              Umschalten
            </button>
            <button onClick={onDismissReminder} className="px-3.5 py-1.5 rounded-full bg-white/15 text-xs font-semibold cursor-pointer">
              Schließen
            </button>
          </div>
        </div>
      )}

      {/* Bottom info bar */}
      {showInfo && !showList && (
        <div className="relative z-10 mt-auto p-5 safe-pad flex flex-wrap items-end justify-between gap-3 pointer-events-none">
          <div className="glass-strong rounded-2xl px-5 py-3.5 flex flex-wrap items-center gap-4 pointer-events-auto">
            <div>
              <div className="flex items-center gap-2">
                <span className="w-2 h-2 rounded-full bg-red-500" />
                <span className="font-semibold text-base">{title}</span>
                {activeChannel && <span className="text-[11px] px-2 py-0.5 rounded bg-white/15 font-semibold">{activeChannel.badge}</span>}
              </div>
              {subtitle && <div className="text-xs text-white/70 mt-0.5">{subtitle}</div>}
            </div>
            <div className="flex items-center gap-2">
              <button onClick={() => setShowList(true)} className="px-3.5 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-xs font-semibold transition cursor-pointer">
                Senderliste
              </button>
              <button onClick={togglePip} className="px-3 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-xs font-semibold transition flex items-center gap-1 cursor-pointer">
                <PictureInPicture2 className="w-3.5 h-3.5" /> PiP
              </button>
              <button onClick={onClose} className="px-3.5 py-1.5 rounded-full bg-white text-black hover:opacity-90 text-xs font-semibold transition cursor-pointer">
                Schließen
              </button>
            </div>
          </div>
          <span className="text-sm text-white/80 font-medium tabular-nums">{nowText}</span>
        </div>
      )}
    </div>
  );
};
