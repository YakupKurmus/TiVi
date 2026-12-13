import React, { useEffect, useMemo, useRef, useState } from 'react';
import { AlertCircle, Bell, PictureInPicture2, Play, RefreshCw, Star, Tv, X } from 'lucide-react';
import { Channel, EpgProgram, PlayerOverlayDesign, RemoteBinding } from '../types';
import { useHlsVideo } from '../hooks';

const BADGE_KEYS: Record<string, string[]> = {
  Enter: ['Enter'],
  Space: [' '],
  '▲▼': ['ArrowUp', 'ArrowDown'],
  '◀': ['ArrowLeft'],
  '▶': ['ArrowRight'],
  Esc: ['Escape'],
  M: ['m'],
  F: ['f'],
  P: ['p']
};

const CHANNEL_BATCH = 200;

type OverlayStage = 'none' | 'channels_epg' | 'groups_channels';

interface VideoPlayerProps {
  streamUrl: string;
  title: string;
  subtitle: string;
  groups: string[];
  selectedGroup: string;
  channels: Channel[];
  activeChannel: Channel | null;
  epgByChannel?: Record<string, EpgProgram[]>;
  overlayDesign?: PlayerOverlayDesign;
  favorites: Set<string>;
  showReminder: boolean;
  onSelectGroup: (group: string) => void;
  onSelectChannel: (channel: Channel) => void;
  onZap: (delta: number) => void;
  onToggleFavorite: (id: string) => void;
  onSyncPlaylist?: () => void;
  onDismissReminder: () => void;
  onClose: () => void;
  bindings?: RemoteBinding[];
  onOpenSettings?: () => void;
}

const fmtTime = (ms: number) =>
  new Date(ms).toLocaleTimeString('de-DE', { hour: '2-digit', minute: '2-digit' });

export const VideoPlayer: React.FC<VideoPlayerProps> = ({
  streamUrl,
  title,
  subtitle,
  groups,
  selectedGroup,
  channels,
  activeChannel,
  epgByChannel = {},
  overlayDesign = 'tivimate_split',
  favorites,
  showReminder,
  onSelectGroup,
  onSelectChannel,
  onZap,
  onToggleFavorite,
  onSyncPlaylist,
  onDismissReminder,
  onClose,
  bindings,
  onOpenSettings
}) => {
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const [stage, setStage] = useState<OverlayStage>('none');
  const [previewChannel, setPreviewChannel] = useState<Channel | null>(activeChannel);
  const [selectedProg, setSelectedProg] = useState<EpgProgram | null>(null);
  const [showInfo, setShowInfo] = useState(true);
  const [streamError, setStreamError] = useState<string | null>(null);
  const [reloadKey, setReloadKey] = useState(0);
  const [visibleCount, setVisibleCount] = useState(CHANNEL_BATCH);
  const [nowText, setNowText] = useState(() =>
    new Date().toLocaleTimeString('de-DE', { hour: '2-digit', minute: '2-digit' })
  );

  useHlsVideo(videoRef, streamUrl, reloadKey, setStreamError);

  useEffect(() => {
    setShowInfo(true);
    setStreamError(null);
  }, [streamUrl]);

  useEffect(() => {
    setPreviewChannel(activeChannel || channels[0] || null);
    setSelectedProg(null);
  }, [activeChannel?.id, selectedGroup]);

  useEffect(() => {
    setVisibleCount(CHANNEL_BATCH);
  }, [selectedGroup, channels]);

  useEffect(() => {
    const id = setInterval(() => {
      setNowText(new Date().toLocaleTimeString('de-DE', { hour: '2-digit', minute: '2-digit' }));
    }, 15000);
    return () => clearInterval(id);
  }, []);

  const programsFor = (ch: Channel | null): EpgProgram[] => {
    if (!ch) return [];
    const byId = ch.tvgId ? epgByChannel[ch.tvgId.toLowerCase()] : undefined;
    if (byId && byId.length) return byId;
    const byName = epgByChannel[ch.name.toLowerCase()];
    if (byName && byName.length) return byName;
    if (ch.show) {
      const now = Date.now();
      return [
        {
          id: `cur_${ch.id}`,
          channelKey: ch.name,
          title: ch.show,
          description: '',
          startMs: now - 15 * 60_000,
          endMs: now + 30 * 60_000
        }
      ];
    }
    return [];
  };

  const shownCh = previewChannel || activeChannel || channels[0] || null;
  const shownPrograms = useMemo(() => programsFor(shownCh), [shownCh?.id, epgByChannel]);
  const visibleChannels = useMemo(() => channels.slice(0, visibleCount), [channels, visibleCount]);
  const now = Date.now();
  const detailProg =
    selectedProg ||
    shownPrograms.find((p) => now >= p.startMs && now <= p.endMs) ||
    shownPrograms[0] ||
    null;

  const handleListScroll = (e: React.UIEvent<HTMLDivElement>) => {
    const el = e.currentTarget;
    if (visibleCount < channels.length && el.scrollHeight - el.scrollTop - el.clientHeight < 300) {
      setVisibleCount((v) => Math.min(channels.length, v + CHANNEL_BATCH));
    }
  };

  // Keyboard / remote navigation:
  // 1x ArrowLeft -> IMG_5037 (channels_epg)
  // 2x ArrowLeft -> IMG_5038 (groups_channels)
  // ArrowRight from groups -> channels_epg; Esc steps back cleanly
  useEffect(() => {
    const run = (action: string, key: string) => {
      switch (action) {
        case 'Senderliste öffnen':
          setStage((s) => (s === 'none' ? 'channels_epg' : 'none'));
          break;
        case 'Schnellmenü öffnen':
          setShowInfo(true);
          setStage('channels_epg');
          break;
        case 'Sender wechseln':
          onZap(key === 'ArrowUp' ? -1 : 1);
          break;
        case 'Vorheriger Sender':
          onZap(-1);
          break;
        case 'Info-Leiste anzeigen':
          setShowInfo((v) => !v);
          break;
        case 'TV-Guide öffnen':
          onClose();
          break;
        case 'Einstellungen öffnen':
          onOpenSettings ? onOpenSettings() : onClose();
          break;
        case 'Zu Favoriten':
          if (activeChannel) onToggleFavorite(activeChannel.id);
          break;
        case 'Bild-in-Bild':
          togglePipRef.current();
          break;
      }
    };

    const handler = (e: KeyboardEvent) => {
      const t = e.target as HTMLElement | null;
      if (t && ['INPUT', 'TEXTAREA'].includes(t.tagName)) return;
      if (e.metaKey || e.ctrlKey || e.altKey) return;

      if (e.key === 'ArrowLeft') {
        e.preventDefault();
        if (overlayDesign === 'apple_compact') {
          setStage((s) => (s === 'none' ? 'channels_epg' : 'none'));
        } else {
          setStage((s) => (s === 'none' ? 'channels_epg' : s === 'channels_epg' ? 'groups_channels' : 'none'));
        }
        return;
      }
      if (e.key === 'ArrowRight' && stage === 'groups_channels') {
        e.preventDefault();
        setStage('channels_epg');
        return;
      }
      if (e.key === 'Escape' && stage !== 'none') {
        e.preventDefault();
        setStage((s) => (s === 'groups_channels' ? 'channels_epg' : 'none'));
        return;
      }
      if (stage !== 'none' && e.key.startsWith('Arrow')) return;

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
        setStage((s) => (s === 'none' ? 'channels_epg' : 'none'));
      }
    };
    window.addEventListener('keydown', handler);
    return () => window.removeEventListener('keydown', handler);
  }, [stage, overlayDesign, activeChannel, bindings, onClose, onZap, onToggleFavorite, onOpenSettings]);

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

  const mountedAt = useRef(Date.now());
  const showList = stage !== 'none';

  return (
    <div className="fixed inset-0 z-50 bg-black flex flex-col justify-between overflow-hidden">
      <video
        ref={videoRef}
        className="absolute inset-0 w-full h-full object-contain bg-black cursor-pointer"
        autoPlay
        playsInline
        controls={false}
        onClick={() => {
          if (Date.now() - mountedAt.current < 300) return;
          setStage((s) => (s === 'none' ? 'channels_epg' : 'none'));
          setShowInfo(true);
        }}
      />

      {/* Stream playback error overlay */}
      {streamError && !showList && (
        <div className="absolute inset-0 z-10 flex items-center justify-center p-6 pointer-events-none">
          <div className="glass-strong rounded-3xl p-6 max-w-md w-full text-center space-y-3 pointer-events-auto">
            <AlertCircle className="w-8 h-8 text-amber-400 mx-auto" />
            <div className="font-semibold text-base">{title}</div>
            <p className="text-xs text-white/75">{streamError}</p>
            <div className="flex flex-wrap justify-center gap-2 pt-1">
              <button
                onClick={() => {
                  setStreamError(null);
                  setReloadKey((k) => k + 1);
                }}
                className="px-4 py-1.5 rounded-full bg-white text-black text-xs font-semibold cursor-pointer"
              >
                Erneut versuchen
              </button>
              {activeChannel && (
                <button
                  onClick={() => onZap(1)}
                  className="px-4 py-1.5 rounded-full bg-white/15 hover:bg-white/25 text-xs font-semibold cursor-pointer"
                >
                  Nächster Sender
                </button>
              )}
              <button
                onClick={onClose}
                className="px-4 py-1.5 rounded-full bg-white/15 hover:bg-white/25 text-xs font-semibold cursor-pointer"
              >
                Zurück
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Overlay Designs: TiviMate Split (IMG_5037 on 1x ◀ & IMG_5038 on 2x ◀) or Apple Compact */}
      {showList && overlayDesign === 'tivimate_split' && (
        <div
          className="relative z-10 flex-1 flex h-full overflow-hidden p-4 safe-pad mac-overlay-pad"
          style={{
            background:
              stage === 'groups_channels'
                ? 'linear-gradient(90deg, rgba(13,20,29,0.95) 0%, rgba(13,20,29,0.84) 55%, rgba(0,0,0,0) 64%)'
                : 'linear-gradient(90deg, rgba(13,20,29,0.92) 0%, rgba(13,20,29,0.80) 40%, rgba(13,20,29,0.45) 70%, rgba(0,0,0,0) 100%)'
          }}
        >
          {/* IMG_5038: Far-left Groups Column (shown on 2x ◀) */}
          {stage === 'groups_channels' && (
            <div className="w-[230px] shrink-0 h-full overflow-y-auto pr-2 space-y-1">
              {groups.map((grp) => (
                <button
                  key={grp}
                  onMouseEnter={() => onSelectGroup(grp)}
                  onClick={() => {
                    onSelectGroup(grp);
                    setStage('channels_epg');
                  }}
                  className={`w-full text-left px-3.5 py-2.5 rounded-xl text-sm font-medium truncate transition cursor-pointer ${
                    selectedGroup === grp ? 'pill-active font-semibold' : 'text-white/85 hover:bg-white/10'
                  }`}
                >
                  {grp}
                </button>
              ))}
            </div>
          )}

          {/* Channel List Column (shown in IMG_5037 and IMG_5038) */}
          <div className="w-[min(315px,85vw)] shrink-0 h-full flex flex-col bg-black/25 rounded-2xl p-2.5">
            <div className="flex items-center justify-between px-2 py-1.5 mb-1">
              <button
                onClick={() => setStage((s) => (s === 'groups_channels' ? 'channels_epg' : 'groups_channels'))}
                className="text-sm font-semibold truncate hover:underline cursor-pointer text-left"
                title="2× ◀ für Gruppen"
              >
                {selectedGroup}
              </button>
              <div className="flex items-center gap-1.5">
                <span className="text-[11px] text-white/55">{channels.length}</span>
                <button
                  onClick={() => setStage('none')}
                  className="p-1 rounded-full bg-white/10 hover:bg-white hover:text-black transition cursor-pointer"
                >
                  <X className="w-3.5 h-3.5" />
                </button>
              </div>
            </div>

            <div className="flex-1 overflow-y-auto space-y-1 pr-1" onScroll={handleListScroll}>
              {visibleChannels.length === 0 ? (
                <div className="py-10 px-3 text-center space-y-3">
                  <p className="text-xs text-white/60">Keine Sender in „{selectedGroup}“.</p>
                  <button
                    onClick={() => setStage('groups_channels')}
                    className="px-3.5 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-xs font-semibold transition cursor-pointer"
                  >
                    Gruppen öffnen
                  </button>
                </div>
              ) : (
                <>
                  {visibleChannels.map((ch) => {
                    const isPlaying = ch.id === activeChannel?.id;
                    const isPreview = ch.id === shownCh?.id;
                    return (
                      <button
                        key={ch.id}
                        onMouseEnter={() => {
                          setPreviewChannel(ch);
                          setSelectedProg(null);
                        }}
                        onClick={() => {
                          if (stage === 'groups_channels') {
                            setPreviewChannel(ch);
                            setStage('channels_epg');
                          } else if (isPlaying) {
                            setStage('none');
                          } else {
                            onSelectChannel(ch);
                          }
                        }}
                        className={`w-full text-left px-2.5 py-2 rounded-xl transition cursor-pointer ${
                          isPreview && stage === 'channels_epg'
                            ? 'pill-active'
                            : isPlaying
                            ? 'bg-white/15'
                            : 'hover:bg-white/10'
                        }`}
                      >
                        <div className="flex items-center gap-2.5">
                          <div className="w-9 h-9 rounded-lg bg-white/15 shrink-0 flex items-center justify-center overflow-hidden">
                            {ch.logoUrl ? (
                              <img src={ch.logoUrl} alt="" className="w-8 h-8 object-contain" loading="lazy" />
                            ) : (
                              <Tv className="w-4 h-4 opacity-75" />
                            )}
                          </div>
                          <div className="flex-1 min-w-0">
                            <div className="text-xs font-semibold truncate flex items-center gap-1">
                              <span className="opacity-70">{ch.number}</span>
                              <span className="truncate">{ch.name}</span>
                              {favorites.has(ch.id) && (
                                <Star className="w-3 h-3 fill-yellow-400 text-yellow-400 shrink-0" />
                              )}
                            </div>
                            <div className="text-[11px] opacity-70 truncate">{ch.show || 'Keine Information'}</div>
                            {ch.progress != null && (
                              <div
                                className={`w-full h-0.5 rounded-full mt-1.5 overflow-hidden ${
                                  isPreview && stage === 'channels_epg' ? 'bg-black/20' : 'bg-white/20'
                                }`}
                              >
                                <div
                                  className={`h-full ${isPreview && stage === 'channels_epg' ? 'bg-black/75' : 'bg-white'}`}
                                  style={{ width: `${Math.round(ch.progress * 100)}%` }}
                                />
                              </div>
                            )}
                          </div>
                          {isPlaying && <Play className="w-3.5 h-3.5 fill-current shrink-0 accent-text" />}
                        </div>
                      </button>
                    );
                  })}
                  {visibleCount < channels.length && (
                    <button
                      onClick={() => setVisibleCount((v) => Math.min(channels.length, v + CHANNEL_BATCH))}
                      className="w-full py-2 rounded-xl bg-white/10 hover:bg-white/20 text-xs font-medium text-white/80 cursor-pointer"
                    >
                      Mehr laden ({visibleCount} / {channels.length})
                    </button>
                  )}
                </>
              )}
            </div>
          </div>

          {/* IMG_5037: Middle EPG Schedule Column + Top-Right Program Detail Card */}
          {stage === 'channels_epg' && (
            <>
              <div className="hidden md:flex w-[300px] shrink-0 h-full flex-col px-4 py-2 overflow-hidden">
                {shownCh && (
                  <div className="flex items-center gap-2.5 mb-3">
                    <div className="w-9 h-9 rounded-lg bg-white/15 shrink-0 flex items-center justify-center overflow-hidden">
                      {shownCh.logoUrl ? (
                        <img src={shownCh.logoUrl} alt="" className="w-8 h-8 object-contain" />
                      ) : (
                        <Tv className="w-4 h-4" />
                      )}
                    </div>
                    <div className="min-w-0">
                      <div className="text-sm font-semibold truncate">
                        {shownCh.number} {shownCh.name}
                      </div>
                      <div className="text-xs text-white/60 truncate">{shownCh.group}</div>
                    </div>
                  </div>
                )}

                <div className="flex-1 overflow-y-auto space-y-0.5 pr-1">
                  {shownPrograms.length ? (
                    shownPrograms.map((p) => {
                      const isLive = now >= p.startMs && now <= p.endMs;
                      const isSel = detailProg?.id === p.id;
                      return (
                        <button
                          key={p.id}
                          onMouseEnter={() => setSelectedProg(p)}
                          onClick={() => shownCh && onSelectChannel(shownCh)}
                          className={`w-full text-left px-2.5 py-1.5 rounded-lg text-sm flex items-center gap-3 transition cursor-pointer ${
                            isSel ? 'bg-white/15 font-semibold' : 'hover:bg-white/10'
                          } ${isLive ? 'accent-text font-semibold' : 'text-white/85'}`}
                        >
                          <span className="text-xs tabular-nums opacity-85 shrink-0">{fmtTime(p.startMs)}</span>
                          <span className="truncate">{p.title}</span>
                        </button>
                      );
                    })
                  ) : (
                    <div className="text-xs text-white/55 pt-2">Keine EPG-Informationen verfügbar</div>
                  )}
                </div>
              </div>

              {/* Top-right Program Detail Card */}
              <div className="hidden lg:flex flex-1 flex-col justify-between items-end p-2 pointer-events-none">
                {detailProg && (
                  <div className="glass-strong rounded-2xl p-4 w-[min(360px,100%)] pointer-events-auto space-y-2">
                    <div className="text-lg font-semibold leading-snug">{detailProg.title}</div>
                    <div className="flex items-center gap-2.5 text-xs text-white/75">
                      <span>
                        {fmtTime(detailProg.startMs)} – {fmtTime(detailProg.endMs)}
                      </span>
                      {now >= detailProg.startMs && now <= detailProg.endMs && (
                        <>
                          <div className="w-16 h-1 rounded-full bg-white/20 overflow-hidden">
                            <div
                              className="h-full bg-white"
                              style={{
                                width: `${Math.round(
                                  ((now - detailProg.startMs) / Math.max(1, detailProg.endMs - detailProg.startMs)) * 100
                                )}%`
                              }}
                            />
                          </div>
                          <span>{Math.max(0, Math.round((detailProg.endMs - now) / 60_000))} Min</span>
                        </>
                      )}
                    </div>
                    {detailProg.description && (
                      <p className="text-xs text-white/75 leading-relaxed line-clamp-5">{detailProg.description}</p>
                    )}
                  </div>
                )}

                <div className="glass rounded-full px-3.5 py-1.5 text-[11px] text-white/75 flex gap-3 pointer-events-auto">
                  <button onClick={() => setStage('groups_channels')} className="hover:text-white cursor-pointer">
                    ◀ Gruppen (2× ◀)
                  </button>
                  <span>•</span>
                  <button onClick={() => setStage('none')} className="hover:text-white cursor-pointer">
                    Esc Schließen
                  </button>
                </div>
              </div>
            </>
          )}
        </div>
      )}

      {/* Apple TV Compact Overlay Variant */}
      {showList && overlayDesign === 'apple_compact' && (
        <div className="relative z-10 m-5 mt-10 safe-pad glass-strong rounded-[28px] w-[min(460px,92vw)] h-[calc(100vh-64px)] flex overflow-hidden">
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
                onClick={() => setStage('none')}
                className="p-2 rounded-full bg-white/10 hover:bg-white hover:text-black transition cursor-pointer"
                aria-label="Schließen"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="flex-1 overflow-y-auto space-y-1.5 pr-1" onScroll={handleListScroll}>
              {visibleChannels.length === 0 ? (
                <p className="text-center text-xs text-white/55 py-10">Keine Sender in dieser Gruppe.</p>
              ) : (
                <>
                  {visibleChannels.map((ch) => {
                    const isActive = ch.id === activeChannel?.id;
                    return (
                      <button
                        key={ch.id}
                        onClick={() => {
                          onSelectChannel(ch);
                          setStage('none');
                        }}
                        className={`w-full text-left px-3 py-2.5 rounded-2xl transition cursor-pointer ${
                          isActive ? 'pill-active' : 'hover:bg-white/10'
                        }`}
                      >
                        <div className="flex items-center gap-2.5">
                          <span className="text-xs opacity-60 w-6">{ch.number}</span>
                          <div className="flex-1 min-w-0">
                            <div className="text-sm font-semibold truncate flex items-center gap-1.5">
                              <span className="truncate">{ch.name}</span>
                              {favorites.has(ch.id) && (
                                <Star className="w-3 h-3 fill-yellow-400 text-yellow-400 shrink-0" />
                              )}
                            </div>
                            <div className="text-[11px] opacity-70 truncate">{ch.show || ch.group}</div>
                          </div>
                        </div>
                      </button>
                    );
                  })}
                  {visibleCount < channels.length && (
                    <button
                      onClick={() => setVisibleCount((v) => Math.min(channels.length, v + CHANNEL_BATCH))}
                      className="w-full py-2 rounded-xl bg-white/10 hover:bg-white/20 text-xs font-medium text-white/80 cursor-pointer"
                    >
                      Mehr laden ({visibleCount} / {channels.length})
                    </button>
                  )}
                </>
              )}
            </div>
          </div>
        </div>
      )}

      {/* Reminder popup */}
      {showReminder && (
        <div className="absolute top-10 right-6 z-20 glass-strong rounded-2xl p-4 w-72 space-y-2.5">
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
            <button
              onClick={onDismissReminder}
              className="px-3.5 py-1.5 rounded-full bg-white/15 text-xs font-semibold cursor-pointer"
            >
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
                {activeChannel && (
                  <span className="text-[11px] px-2 py-0.5 rounded bg-white/15 font-semibold">
                    {activeChannel.badge}
                  </span>
                )}
              </div>
              {subtitle && <div className="text-xs text-white/70 mt-0.5">{subtitle}</div>}
            </div>
            <div className="flex flex-wrap items-center gap-2">
              <button
                onClick={() => setStage('channels_epg')}
                className="px-3.5 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-xs font-semibold transition cursor-pointer"
              >
                1× ◀ Sender &amp; EPG
              </button>
              <button
                onClick={() => setStage('groups_channels')}
                className="px-3.5 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-xs font-semibold transition cursor-pointer"
              >
                2× ◀ Gruppen
              </button>
              {onSyncPlaylist && (
                <button
                  onClick={onSyncPlaylist}
                  className="px-3 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-xs font-semibold transition flex items-center gap-1 cursor-pointer"
                >
                  <RefreshCw className="w-3.5 h-3.5" /> Sync
                </button>
              )}
              <button
                onClick={togglePip}
                className="px-3 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-xs font-semibold transition flex items-center gap-1 cursor-pointer"
              >
                <PictureInPicture2 className="w-3.5 h-3.5" /> PiP
              </button>
              <button
                onClick={onClose}
                className="px-3.5 py-1.5 rounded-full bg-white text-black hover:opacity-90 text-xs font-semibold transition cursor-pointer"
              >
                TV-Guide
              </button>
            </div>
          </div>
          <span className="text-sm text-white/80 font-medium tabular-nums">{nowText}</span>
        </div>
      )}
    </div>
  );
};

