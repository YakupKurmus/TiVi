import { programInfo } from '../tv-rules';
import { VirtualList } from './VirtualList';
import { useSpatialNavigation } from '../navigation';
import { isTyping, useRemotePresses } from '../remote';
import {
  archivePrograms,
  cleanName,
  dayLabel,
  hasCatchup,
  programsOf,
  shouldRecordHistory,
  type HistoryEntry,
  type Library,
} from '../library';
import { HistoryOverlay } from './TvDialogs';
import React, { useEffect, useMemo, useRef, useState } from 'react';
import Hls from 'hls.js';
import {
  Bell,
  Clock,
  FastForward,
  History,
  Info,
  Lock,
  PictureInPicture2,
  Play,
  Radio,
  RefreshCw,
  Rewind,
  Settings,
  Star,
  Tv,
  X,
} from 'lucide-react';
import { Channel, EpgProgram, PlayerOverlayDesign, RemoteBinding } from '../types';

type OverlayStage = 'none' | 'channels_epg' | 'groups_channels' | 'preview';
type ArchiveColumn = 'channels' | 'programs' | 'days';

interface VideoPlayerProps {
  streamUrl: string;
  title: string;
  subtitle: string;
  groups: string[];
  selectedGroup: string;
  channels: Channel[];
  allChannels: Channel[];
  activeChannel: Channel | null;
  catchupProgram?: EpgProgram | null;
  epgByChannel?: Record<string, EpgProgram[]>;
  overlayDesign?: PlayerOverlayDesign;
  favorites: Set<string>;
  library: Library;
  unlockedGroups: Set<string>;
  showReminder: boolean;
  onSelectGroup: (group: string) => void;
  onSelectChannel: (channel: Channel, opts?: { catchup?: EpgProgram; fromPreview?: boolean }) => void;
  onQuickSwitch: () => void;
  onReturnLive: () => void;
  onRecordHistory: (entry: HistoryEntry) => void;
  onZap: (delta: number) => void;
  onToggleFavorite: (id: string) => void;
  onSyncPlaylist?: () => void;
  onDismissReminder: () => void;
  onClose: (target?: 'epg' | 'groups') => void;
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
  allChannels,
  activeChannel,
  catchupProgram = null,
  epgByChannel = {},
  overlayDesign = 'tivimate_split',
  favorites,
  library,
  unlockedGroups,
  showReminder,
  onSelectGroup,
  onSelectChannel,
  onQuickSwitch,
  onReturnLive,
  onRecordHistory,
  onZap,
  onToggleFavorite,
  onSyncPlaylist,
  onDismissReminder,
  onClose,
  onOpenSettings,
}) => {
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const playerRef = useRef<HTMLDivElement>(null);
  const [playBlocked, setPlayBlocked] = useState(false);
  const [infoTick, setInfoTick] = useState(0);
  const [stage, setStage] = useState<OverlayStage>('none');
  const [archiveCol, setArchiveCol] = useState<ArchiveColumn>('channels');
  const [dayOffset, setDayOffset] = useState(0);
  const [showPanel, setShowPanel] = useState(false);
  const [panelZone, setPanelZone] = useState<'recent' | 'actions' | 'scrubber'>('recent');
  const [showProgramInfo, setShowProgramInfo] = useState(false);
  const [showQuickMenu, setShowQuickMenu] = useState(false);
  const [showHistory, setShowHistory] = useState(false);
  const [scrubSeconds, setScrubSeconds] = useState(0);
  const [mediaDuration, setMediaDuration] = useState(0);
  const [scrubSpeed, setScrubSpeed] = useState<number>(0);
  const panelRef = useRef<HTMLDivElement>(null);
  const quickRef = useRef<HTMLDivElement>(null);
  const progColRef = useRef<HTMLDivElement>(null);
  const daysColRef = useRef<HTMLDivElement>(null);

  const anyOverlay = stage !== 'none' || showPanel || showQuickMenu || showHistory || showProgramInfo;
  useSpatialNavigation(stage !== 'none' || showQuickMenu || showHistory);

  const [previewChannel, setPreviewChannel] = useState<Channel | null>(activeChannel);
  const [selectedProg, setSelectedProg] = useState<EpgProgram | null>(null);
  const [showInfo, setShowInfo] = useState(true);
  const [nowText, setNowText] = useState(() =>
    new Date().toLocaleTimeString('de-DE', { hour: '2-digit', minute: '2-digit' })
  );

  useEffect(() => {
    setPreviewChannel(activeChannel || channels[0] || null);
    setDayOffset(0);
    setArchiveCol('channels');
  }, [activeChannel?.id, selectedGroup]);

  // Reset scrubber when stream changes
  useEffect(() => {
    setScrubSeconds(0);
    setScrubSpeed(0);
  }, [streamUrl]);

  // Continuous fast-forward / rewind while scrubSpeed !== 0
  useEffect(() => {
    if (!scrubSpeed) return;
    const id = window.setInterval(() => {
      setScrubSeconds((s) => {
        const next = Math.max(0, s + scrubSpeed);
        if (videoRef.current && Number.isFinite(videoRef.current.duration) && videoRef.current.duration > 0) {
          videoRef.current.currentTime = Math.max(0, Math.min(videoRef.current.duration, videoRef.current.currentTime + scrubSpeed));
        }
        return next;
      });
    }, 350);
    return () => window.clearInterval(id);
  }, [scrubSpeed]);

  useEffect(() => {
    const id = setInterval(() => {
      setNowText(new Date().toLocaleTimeString('de-DE', { hour: '2-digit', minute: '2-digit' }));
    }, 15000);
    return () => clearInterval(id);
  }, []);

  useEffect(() => {
    const video = videoRef.current;
    if (!video || !streamUrl) return;
    setShowInfo(true);
    setPlayBlocked(false);

    let hls: Hls | null = null;
    const isHls = /\.m3u8($|\?)/i.test(streamUrl);

    if (isHls && video.canPlayType('application/vnd.apple.mpegurl')) {
      video.src = streamUrl;
      video.play().then(() => setPlayBlocked(false)).catch(() => setPlayBlocked(true));
    } else if (isHls && Hls.isSupported()) {
      hls = new Hls({ enableWorker: true });
      hls.loadSource(streamUrl);
      hls.attachMedia(video);
      hls.on(Hls.Events.MANIFEST_PARSED, () => {
        video.play().then(() => setPlayBlocked(false)).catch(() => setPlayBlocked(true));
      });
    } else {
      video.src = streamUrl;
      video.play().then(() => setPlayBlocked(false)).catch(() => setPlayBlocked(true));
    }

    return () => {
      if (hls) hls.destroy();
    };
  }, [streamUrl]);

  useEffect(() => {
    setShowInfo(true);
    const timer = window.setTimeout(() => setShowInfo(false), 5000);
    return () => window.clearTimeout(timer);
  }, [streamUrl, infoTick]);

  useEffect(() => {
    if (stage === 'none') return;
    requestAnimationFrame(() => {
      const scope =
        stage === 'groups_channels'
          ? playerRef.current?.querySelector('[data-group-list]')
          : playerRef.current?.querySelector('[data-virtual-list]');
      scope?.querySelector<HTMLElement>('button')?.focus();
    });
  }, [stage]);

  useEffect(() => {
    if (!showPanel) return;
    requestAnimationFrame(() => {
      const sel =
        panelZone === 'recent'
          ? '[data-panel-zone="recent"] button'
          : panelZone === 'scrubber'
          ? '[data-panel-zone="scrubber"] button'
          : '[data-panel-zone="actions"] button';
      panelRef.current?.querySelector<HTMLElement>(sel)?.focus();
    });
  }, [showPanel, panelZone]);

  useEffect(() => {
    if (showQuickMenu) requestAnimationFrame(() => quickRef.current?.querySelector<HTMLElement>('button')?.focus());
  }, [showQuickMenu]);

  useEffect(() => {
    if (archiveCol === 'programs') requestAnimationFrame(() => progColRef.current?.querySelector<HTMLElement>('button')?.focus());
    if (archiveCol === 'days') requestAnimationFrame(() => daysColRef.current?.querySelector<HTMLElement>('button')?.focus());
  }, [archiveCol]);

  const shownCh = previewChannel || activeChannel || channels[0] || null;
  const shownPrograms = useMemo(() => programsOf(shownCh, epgByChannel), [shownCh?.id, epgByChannel]);
  const shownArchive = useMemo(
    () => (shownCh && hasCatchup(shownCh) ? archivePrograms(shownPrograms, shownCh, dayOffset) : []),
    [shownCh, shownPrograms, dayOffset]
  );
  const archiveDays = useMemo(
    () => (shownCh && hasCatchup(shownCh) ? Array.from({ length: Math.min(7, shownCh.catchupDays ?? 7) }, (_, i) => i) : []),
    [shownCh]
  );

  const now = Date.now();
  const detailProg =
    selectedProg ||
    shownPrograms.find((p) => now >= p.startMs && now <= p.endMs) ||
    shownPrograms[0] ||
    null;

  const activePrograms = activeChannel ? ((activeChannel.tvgId && epgByChannel[activeChannel.tvgId.toLowerCase()]) || epgByChannel[activeChannel.name.toLowerCase()] || []) : [];
  const info = programInfo(activePrograms, now);
  const currentProgram = catchupProgram || info.current;
  const nextProgram = info.next;
  const progress = currentProgram ? info.progress : Math.max(0, Math.min(100, (activeChannel?.progress ?? 0) * 100));

  // State E rule: record catch-up channel into History after watching >= historyMinSeconds
  useEffect(() => {
    if (!activeChannel || !hasCatchup(activeChannel)) return;
    const prog = catchupProgram || info.current;
    let watchedSeconds = 0;
    const timer = window.setInterval(() => {
      const video = videoRef.current;
      if (!video || video.paused || video.ended || video.readyState < 2) return;
      watchedSeconds += 1;
      if (!shouldRecordHistory(activeChannel, watchedSeconds, library.historyMinSeconds)) return;
      window.clearInterval(timer);
      onRecordHistory({
        channelId: activeChannel.id,
        channelName: cleanName(activeChannel.name, library),
        title: prog?.title || activeChannel.show || cleanName(activeChannel.name, library),
        startMs: prog?.startMs ?? Date.now() - 1800_000,
        endMs: prog?.endMs ?? Date.now() + 1800_000,
        watchedAt: Date.now(),
      });
    }, 1000);
    return () => window.clearInterval(timer);
  }, [activeChannel?.id, catchupProgram?.id, library.historyMinSeconds]);

  const recentChannels = useMemo(() => {
    const byId = new Map(allChannels.map((c) => [c.id, c]));
    return library.recent
      .map((id) => byId.get(id))
      .filter((c): c is Channel => Boolean(c))
      .slice(0, library.recentCount);
  }, [allChannels, library.recent, library.recentCount]);

  const seekBy = (delta: number) => {
    setScrubSpeed(0);
    setScrubSeconds((s) => Math.max(0, s + delta));
    if (videoRef.current && Number.isFinite(videoRef.current.duration) && videoRef.current.duration > 0) {
      videoRef.current.currentTime = Math.max(0, Math.min(videoRef.current.duration, videoRef.current.currentTime + delta));
    }
  };

  // State A: 6-button remote press engine when in clean fullscreen (no overlay open)
  useRemotePresses(
    !anyOverlay,
    (key, e) => {
      if (isTyping(e.target)) return false;
      return ['ArrowUp', 'ArrowDown', 'ArrowLeft', 'ArrowRight', 'Enter', 'Escape'].includes(key);
    },
    (key, press) => {
      if (key === 'ArrowUp') {
        if (press === 'long') setShowHistory(true);
        else {
          onZap(-1);
          setInfoTick((v) => v + 1);
        }
      } else if (key === 'ArrowDown') {
        onZap(1);
        setInfoTick((v) => v + 1);
      } else if (key === 'ArrowLeft') {
        setArchiveCol('channels');
        setStage(press === 'long' ? 'preview' : 'channels_epg');
      } else if (key === 'ArrowRight') {
        if (press === 'long') setShowProgramInfo(true);
        else {
          onQuickSwitch();
          setInfoTick((v) => v + 1);
        }
      } else if (key === 'Enter') {
        if (press === 'long') setShowQuickMenu(true);
        else {
          setPanelZone(recentChannels.length ? 'recent' : 'actions');
          setShowPanel(true);
        }
      } else if (key === 'Escape') {
        onClose(press === 'double' ? 'groups' : 'epg');
      }
    },
    (key) => key === 'Escape'
  );

  // State B: Info & Control Panel keyboard navigation (recent strip, cyclic action bar, catch-up scrubber)
  useRemotePresses(
    showPanel && !showHistory && !showQuickMenu,
    (key, e) => {
      if (isTyping(e.target)) return false;
      return ['ArrowUp', 'ArrowDown', 'ArrowLeft', 'ArrowRight', 'Escape'].includes(key);
    },
    (key, press) => {
      if (key === 'Escape') {
        setScrubSpeed(0);
        setShowPanel(false);
        return;
      }
      if (key === 'ArrowDown') {
        if (panelZone === 'scrubber') setPanelZone(recentChannels.length ? 'recent' : 'actions');
        else setPanelZone('actions');
        return;
      }
      if (key === 'ArrowUp') {
        if (panelZone === 'actions') setPanelZone(recentChannels.length ? 'recent' : catchupProgram ? 'scrubber' : 'actions');
        else if (panelZone === 'recent' && catchupProgram) setPanelZone('scrubber');
        return;
      }
      if (panelZone === 'scrubber') {
        if (press === 'long') setScrubSpeed(key === 'ArrowRight' ? 30 : -30);
        else seekBy(key === 'ArrowRight' ? 30 : -30);
        return;
      }
      const zoneEl = panelRef.current?.querySelector(`[data-panel-zone="${panelZone}"]`);
      const btns = Array.from(zoneEl?.querySelectorAll<HTMLElement>('button') ?? []);
      if (!btns.length) return;
      const idx = btns.indexOf(document.activeElement as HTMLElement);
      if (key === 'ArrowLeft') {
        // Cyclic jump: pressing LEFT from first action button jumps to the last button (Favorite Star)
        const next = idx <= 0 ? btns.length - 1 : idx - 1;
        btns[next]?.focus();
      } else if (key === 'ArrowRight') {
        const next = idx < 0 || idx >= btns.length - 1 ? 0 : idx + 1;
        btns[next]?.focus();
      }
    }
  );

  // Additional shortcuts & Overlay (State D) column navigation
  useEffect(() => {
    const handler = (e: KeyboardEvent) => {
      if (e.defaultPrevented) return;
      const t = e.target as HTMLElement | null;
      if (isTyping(t)) return;
      if (e.metaKey || e.ctrlKey || e.altKey) return;

      if (['ChannelUp', 'PageUp', 'ChannelDown', 'PageDown'].includes(e.key)) {
        e.preventDefault();
        onZap(e.key === 'ChannelUp' || e.key === 'PageUp' ? -1 : 1);
        setInfoTick((v) => v + 1);
        return;
      }

      if (showHistory) {
        if (e.key === 'Escape' || e.key === 'Backspace') {
          e.preventDefault();
          setShowHistory(false);
        }
        return;
      }
      if (showProgramInfo && (e.key === 'Escape' || e.key === 'Backspace')) {
        e.preventDefault();
        setShowProgramInfo(false);
        return;
      }
      if (showQuickMenu && (e.key === 'Escape' || e.key === 'Backspace')) {
        e.preventDefault();
        setShowQuickMenu(false);
        return;
      }

      if (stage !== 'none') {
        if (e.key === 'ArrowLeft') {
          e.preventDefault();
          if (archiveCol === 'days') setArchiveCol('programs');
          else if (archiveCol === 'programs') setArchiveCol('channels');
          else if (stage === 'channels_epg' || stage === 'preview') setStage('groups_channels');
          else setStage('none');
          return;
        }
        if (e.key === 'ArrowRight') {
          if (stage === 'groups_channels') {
            e.preventDefault();
            setStage('channels_epg');
            return;
          }
          if (archiveCol === 'channels' && hasCatchup(shownCh)) {
            e.preventDefault();
            setArchiveCol('programs');
            return;
          }
          if (archiveCol === 'programs' && archiveDays.length > 0) {
            e.preventDefault();
            setArchiveCol('days');
            return;
          }
        }
        if (e.key === 'Escape' || e.key === 'Backspace') {
          e.preventDefault();
          if (archiveCol === 'days') setArchiveCol('programs');
          else if (archiveCol === 'programs') setArchiveCol('channels');
          else if (stage === 'groups_channels') setStage('channels_epg');
          else setStage('none');
          return;
        }
        return;
      }

      const k = e.key.length === 1 ? e.key.toLowerCase() : e.key;
      if (k === 'f' && activeChannel) {
        onToggleFavorite(activeChannel.id);
      } else if (k === 'p') {
        togglePipRef.current();
      } else if (k === 'm') {
        onOpenSettings ? onOpenSettings() : onClose('epg');
      } else if (k === ' ') {
        e.preventDefault();
        setShowQuickMenu((v) => !v);
      }
    };
    window.addEventListener('keydown', handler, true);
    return () => window.removeEventListener('keydown', handler, true);
  }, [stage, archiveCol, shownCh, archiveDays.length, showProgramInfo, showQuickMenu, showHistory, activeChannel, onClose, onZap, onToggleFavorite, onOpenSettings]);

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

  const showList = stage !== 'none';
  const isPreviewMode = stage === 'preview';
  const displayName = (ch: Channel) => cleanName(ch.name, library);
  const isChannelBlocked = (ch: Channel) =>
    library.parental &&
    (library.blockedGroups.includes(ch.group) || library.blockedGroups.includes(selectedGroup)) &&
    !unlockedGroups.has(ch.group) &&
    !unlockedGroups.has(selectedGroup);

  return (
    <div ref={playerRef} data-testid="tv-player" className="fixed inset-0 z-50 bg-black flex flex-col justify-between overflow-hidden">
      <video
        ref={videoRef}
        className={
          isPreviewMode
            ? 'absolute top-5 right-5 z-20 w-[min(420px,38vw)] aspect-video rounded-2xl border border-white/25 object-contain bg-black shadow-2xl cursor-pointer'
            : 'absolute inset-0 w-full h-full object-contain bg-black cursor-pointer'
        }
        autoPlay
        playsInline
        controls={false}
        onTimeUpdate={e => {
          setScrubSeconds(e.currentTarget.currentTime);
          setMediaDuration(Number.isFinite(e.currentTarget.duration) ? e.currentTarget.duration : 0);
        }}
        onClick={() => {
          if (isPreviewMode) setStage('none');
          else {
            setPanelZone(recentChannels.length ? 'recent' : 'actions');
            setShowPanel((v) => !v);
          }
        }}
      />

      {/* State D: Overlay / Preview Channel List + 3-Column Catch-up Archive */}
      {showList && (overlayDesign === 'tivimate_split' || isPreviewMode) && (
        <div
          data-testid={isPreviewMode ? 'preview-channel-overlay' : 'channel-overlay'}
          className="relative z-10 flex-1 flex h-full overflow-hidden p-4 safe-pad"
          style={{
            background:
              isPreviewMode
                ? 'linear-gradient(90deg, rgba(13,20,29,0.98) 0%, rgba(13,20,29,0.92) 60%, rgba(13,20,29,0.85) 100%)'
                : stage === 'groups_channels'
                ? 'linear-gradient(90deg, rgba(13,20,29,0.95) 0%, rgba(13,20,29,0.84) 55%, rgba(0,0,0,0) 64%)'
                : 'linear-gradient(90deg, rgba(13,20,29,0.92) 0%, rgba(13,20,29,0.80) 40%, rgba(13,20,29,0.45) 70%, rgba(0,0,0,0) 100%)',
          }}
        >
          {stage === 'groups_channels' && (
            <div data-group-list role="group" aria-label="Sendergruppen" className="w-[230px] shrink-0 h-full overflow-y-auto pr-2 space-y-1">
              {groups.map((grp) => (
                <button
                  key={grp}
                  onFocus={() => onSelectGroup(grp)}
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
                title="◀ für Gruppen"
              >
                {selectedGroup}
              </button>
              <div className="flex items-center gap-1.5">
                <span className="text-[11px] text-white/55">{channels.length}</span>
                <button
                  onClick={() => setStage('none')}
                  aria-label="Overlay schließen"
                  className="p-1 rounded-full bg-white/10 hover:bg-white hover:text-black transition cursor-pointer"
                >
                  <X className="w-3.5 h-3.5" />
                </button>
              </div>
            </div>

            <VirtualList
              items={channels}
              rowHeight={76}
              listKey={selectedGroup}
              initialIndex={Math.max(0, channels.findIndex((c) => c.id === activeChannel?.id))}
              className="flex-1 pr-1"
              render={(ch) => {
                const isPlaying = ch.id === activeChannel?.id;
                const isPreview = ch.id === shownCh?.id;
                const locked = isChannelBlocked(ch);
                return (
                  <button
                    key={ch.id}
                    onFocus={() => {
                      setPreviewChannel(ch);
                      setSelectedProg(null);
                    }}
                    onMouseEnter={() => {
                      setPreviewChannel(ch);
                      setSelectedProg(null);
                    }}
                    onClick={() => {
                      if (stage === 'groups_channels') {
                        setPreviewChannel(ch);
                        setStage('channels_epg');
                      } else if (isPreviewMode) {
                        if (isPlaying) setStage('none');
                        else onSelectChannel(ch, { fromPreview: true });
                      } else if (isPlaying) {
                        setStage('none');
                      } else {
                        onSelectChannel(ch);
                        setStage('none');
                      }
                    }}
                    className={`w-full text-left px-2.5 py-2 rounded-xl transition cursor-pointer ${
                      isPreview && stage !== 'groups_channels'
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
                          <span className="truncate">{displayName(ch)}</span>
                          {hasCatchup(ch) && (
                            <Clock aria-label="Catch-up verfügbar" className="w-3 h-3 text-cyan-300 shrink-0" />
                          )}
                          {locked && <Lock aria-label="Gesperrt" className="w-3 h-3 text-amber-300 shrink-0" />}
                          {favorites.has(ch.id) && (
                            <Star className="w-3 h-3 fill-yellow-400 text-yellow-400 shrink-0" />
                          )}
                        </div>
                        <div className="text-[11px] opacity-70 truncate">{ch.show || 'Keine Information'}</div>
                        <div
                          className={`w-full h-0.5 rounded-full mt-1.5 overflow-hidden ${
                            isPreview && stage !== 'groups_channels' ? 'bg-black/20' : 'bg-white/20'
                          }`}
                        >
                          <div
                            className={`h-full ${isPreview && stage !== 'groups_channels' ? 'bg-black/75' : 'bg-white'}`}
                            style={{ width: `${Math.round((ch.progress ?? 0) * 100)}%` }}
                          />
                        </div>
                      </div>
                      {isPlaying && <Play className="w-3.5 h-3.5 fill-current shrink-0 accent-text" />}
                    </div>
                  </button>
                );
              }}
            />
          </div>

          {/* Column 2: Program List (Catch-up Archive when ▶ pressed on catch-up channel, or EPG schedule) */}
          {(stage === 'channels_epg' || isPreviewMode) && (
            <>
              <div
                ref={progColRef}
                data-testid="archive-programs-column"
                className="hidden md:flex w-[300px] shrink-0 h-full flex-col px-4 py-2 overflow-hidden"
              >
                {shownCh && (
                  <div className="flex items-center justify-between gap-2 mb-3">
                    <div className="min-w-0">
                      <div className="text-sm font-semibold truncate">
                        {shownCh.number} {displayName(shownCh)}
                      </div>
                      <div className="text-xs text-white/60 truncate">
                        {archiveCol !== 'channels' ? `Archiv • ${dayLabel(dayOffset)}` : shownCh.group}
                      </div>
                    </div>
                    {hasCatchup(shownCh) && archiveCol === 'channels' && (
                      <button
                        onClick={() => setArchiveCol('programs')}
                        className="px-2 py-1 rounded-lg bg-cyan-500/20 text-cyan-200 text-[11px] font-semibold cursor-pointer shrink-0"
                      >
                        ▶ Archiv
                      </button>
                    )}
                  </div>
                )}

                <div className="flex-1 overflow-y-auto space-y-0.5 pr-1">
                  {(archiveCol !== 'channels' ? shownArchive : shownPrograms).length ? (
                    (archiveCol !== 'channels' ? shownArchive : shownPrograms).map((p) => {
                      const isLive = now >= p.startMs && now <= p.endMs;
                      const isSel = detailProg?.id === p.id;
                      const isPast = p.endMs < now && hasCatchup(shownCh);
                      return (
                        <button
                          key={p.id}
                          onFocus={() => setSelectedProg(p)}
                          onMouseEnter={() => setSelectedProg(p)}
                          onClick={() => {
                            if (!shownCh) return;
                            if (isPreviewMode && shownCh.id === activeChannel?.id && (isPast ? p.id : null) === (catchupProgram?.id ?? null)) {
                              setStage('none');
                            } else if (isPast) {
                              onSelectChannel(shownCh, { catchup: p, fromPreview: isPreviewMode });
                              if (!isPreviewMode) setStage('none');
                            } else {
                              onSelectChannel(shownCh, { fromPreview: isPreviewMode });
                              if (!isPreviewMode) setStage('none');
                            }
                          }}
                          className={`w-full text-left px-2.5 py-1.5 rounded-lg text-sm flex items-center gap-3 transition cursor-pointer ${
                            isSel ? 'bg-white/15 font-semibold' : 'hover:bg-white/10'
                          } ${isLive ? 'accent-text font-semibold' : 'text-white/85'}`}
                        >
                          <span className="text-xs tabular-nums opacity-85 shrink-0">{fmtTime(p.startMs)}</span>
                          <span className="truncate flex-1">{p.title}</span>
                          {isPast && <Clock className="w-3 h-3 text-cyan-300 shrink-0" />}
                        </button>
                      );
                    })
                  ) : (
                    <div className="text-xs text-white/55 pt-2">Keine Sendungen für diesen Tag</div>
                  )}
                </div>
              </div>

              {/* Column 3: Days List for Catch-up Archive */}
              {archiveCol === 'days' && archiveDays.length > 0 && (
                <div
                  ref={daysColRef}
                  data-testid="archive-days-column"
                  className="hidden md:flex w-[190px] shrink-0 h-full flex-col bg-black/30 rounded-2xl p-2.5 space-y-1 overflow-y-auto"
                >
                  <div className="text-xs font-semibold text-white/60 px-2 pb-1">Tage (Archiv)</div>
                  {archiveDays.map((offset) => (
                    <button
                      key={offset}
                      onFocus={() => setDayOffset(offset)}
                      onMouseEnter={() => setDayOffset(offset)}
                      onClick={() => {
                        setDayOffset(offset);
                        setArchiveCol('programs');
                      }}
                      className={`w-full text-left px-3 py-2 rounded-xl text-xs font-medium transition cursor-pointer ${
                        dayOffset === offset ? 'pill-active font-semibold' : 'text-white/80 hover:bg-white/10'
                      }`}
                    >
                      {dayLabel(offset)}
                    </button>
                  ))}
                </div>
              )}

              {/* Top-right Program Detail Card */}
              <div className={`hidden lg:flex flex-1 flex-col justify-between items-end p-2 pointer-events-none ${isPreviewMode ? 'pt-[260px]' : ''}`}>
                {detailProg && !isPreviewMode && (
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
                  {hasCatchup(shownCh) && (
                    <>
                      <button
                        onClick={() => setArchiveCol((c) => (c === 'channels' ? 'programs' : c === 'programs' ? 'days' : 'channels'))}
                        className="hover:text-white cursor-pointer"
                      >
                        ▶ Catch-up Archiv
                      </button>
                      <span>•</span>
                    </>
                  )}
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
      {showList && overlayDesign === 'apple_compact' && !isPreviewMode && (
        <div className="relative z-10 m-5 safe-pad glass-strong rounded-[28px] w-[min(460px,92vw)] h-[calc(100vh-40px)] flex overflow-hidden">
          <div className="w-[74px] bg-white/10 p-2 flex flex-col gap-2 items-center overflow-y-auto">
            {groups.map((grp) => (
              <button
                key={grp}
                aria-label={grp}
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

            <VirtualList items={channels} rowHeight={72} listKey={selectedGroup} initialIndex={Math.max(0, channels.findIndex(c => c.id === activeChannel?.id))} className="flex-1 pr-1" render={(ch) => {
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
              }} />
          </div>
        </div>
      )}

      {/* State A (RIGHT long): Program Info Box top-right */}
      {showProgramInfo && (
        <div
          role="dialog"
          aria-label="Programminformationen"
          data-testid="program-info-box"
          className="absolute top-6 right-6 z-30 glass-strong rounded-2xl p-5 w-[min(380px,90vw)] space-y-2.5"
        >
          <div className="flex items-center justify-between gap-2">
            <div className="flex items-center gap-2 text-xs text-white/70 font-medium">
              <Info className="w-4 h-4 accent-text" />
              <span>{activeChannel ? displayName(activeChannel) : title}</span>
            </div>
            <button onClick={() => setShowProgramInfo(false)} aria-label="Info schließen" className="p-1 rounded-full bg-white/10 hover:bg-white/20 cursor-pointer">
              <X className="w-3.5 h-3.5" />
            </button>
          </div>
          <div className="text-lg font-semibold leading-snug">
            {currentProgram?.title || activeChannel?.show || title}
          </div>
          {currentProgram && (
            <div className="text-xs text-white/75">
              {fmtTime(currentProgram.startMs)} – {fmtTime(currentProgram.endMs)}
              {!catchupProgram && ` • Noch ${info.remaining} Min.`}
            </div>
          )}
          <p className="text-xs text-white/80 leading-relaxed">
            {currentProgram?.description || 'Keine weitere Beschreibung für diese Sendung hinterlegt.'}
          </p>
        </div>
      )}

      {/* State A (OK long): Player Quick Menu */}
      {showQuickMenu && (
        <div
          ref={quickRef}
          role="dialog"
          aria-label="Player-Schnellmenü"
          data-testid="player-quick-menu"
          className="absolute right-6 top-1/2 -translate-y-1/2 z-30 glass-strong rounded-3xl p-4 w-[min(300px,85vw)] space-y-1.5"
        >
          <div className="flex items-center justify-between px-2 pb-2 border-b border-white/10">
            <span className="text-sm font-semibold">Schnellmenü</span>
            <button onClick={() => setShowQuickMenu(false)} aria-label="Schnellmenü schließen" className="p-1 rounded-full bg-white/10 cursor-pointer">
              <X className="w-3.5 h-3.5" />
            </button>
          </div>
          {activeChannel && (
            <button
              onClick={() => {
                onToggleFavorite(activeChannel.id);
                setShowQuickMenu(false);
              }}
              className="w-full text-left px-3 py-2.5 rounded-xl bg-white/10 hover:bg-white/20 tv-tile flex items-center gap-2.5 text-sm cursor-pointer"
            >
              <Star className={`w-4 h-4 ${favorites.has(activeChannel.id) ? 'fill-yellow-400 text-yellow-400' : ''}`} />
              <span>{favorites.has(activeChannel.id) ? 'Aus Favoriten entfernen' : 'Zu Favoriten hinzufügen'}</span>
            </button>
          )}
          <button
            onClick={() => {
              setShowQuickMenu(false);
              setShowHistory(true);
            }}
            className="w-full text-left px-3 py-2.5 rounded-xl bg-white/10 hover:bg-white/20 tv-tile flex items-center gap-2.5 text-sm cursor-pointer"
          >
            <History className="w-4 h-4" />
            <span>Verlauf öffnen</span>
          </button>
          {catchupProgram && (
            <button
              onClick={() => {
                setShowQuickMenu(false);
                onReturnLive();
              }}
              className="w-full text-left px-3 py-2.5 rounded-xl bg-white/10 hover:bg-white/20 tv-tile flex items-center gap-2.5 text-sm cursor-pointer"
            >
              <Radio className="w-4 h-4 text-red-400" />
              <span>Zurück zu Live</span>
            </button>
          )}
          <button
            onClick={() => {
              setShowQuickMenu(false);
              void togglePip();
            }}
            className="w-full text-left px-3 py-2.5 rounded-xl bg-white/10 hover:bg-white/20 tv-tile flex items-center gap-2.5 text-sm cursor-pointer"
          >
            <PictureInPicture2 className="w-4 h-4" />
            <span>Bild-in-Bild</span>
          </button>
          {onOpenSettings && (
            <button
              onClick={() => {
                setShowQuickMenu(false);
                onOpenSettings();
              }}
              className="w-full text-left px-3 py-2.5 rounded-xl bg-white/10 hover:bg-white/20 tv-tile flex items-center gap-2.5 text-sm cursor-pointer"
            >
              <Settings className="w-4 h-4" />
              <span>Einstellungen</span>
            </button>
          )}
        </div>
      )}

      {/* State E: History Overlay */}
      {showHistory && (
        <HistoryOverlay
          entries={library.history}
          onSelect={(entry) => {
            const ch = allChannels.find((c) => c.id === entry.channelId);
            if (ch) {
              onSelectChannel(ch, {
                catchup: {
                  id: `hist_${entry.channelId}_${entry.startMs}`,
                  channelKey: ch.name.toLowerCase(),
                  title: entry.title,
                  startMs: entry.startMs,
                  endMs: entry.endMs,
                },
              });
            }
            setShowHistory(false);
          }}
          onClose={() => setShowHistory(false)}
        />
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
            <button
              onClick={onDismissReminder}
              className="px-3.5 py-1.5 rounded-full bg-white/15 text-xs font-semibold cursor-pointer"
            >
              Schließen
            </button>
          </div>
        </div>
      )}

      {playBlocked && <button onClick={() => { void videoRef.current?.play().then(() => setPlayBlocked(false)).catch(() => setPlayBlocked(true)); }} className="absolute inset-x-0 top-1/2 mx-auto w-fit z-30 btn-pill pill-active">Wiedergabe starten</button>}

      {/* State B: Info & Control Panel (OK short) */}
      {showPanel && !showList && (
        <div
          ref={panelRef}
          data-testid="control-panel"
          className="relative z-20 mt-auto p-5 safe-pad space-y-3 bg-linear-to-t from-black/95 via-black/80 to-transparent"
        >
          {catchupProgram && (
            <div data-panel-zone="scrubber" className="glass-strong rounded-2xl p-3 flex items-center gap-3">
              <span className="text-xs font-semibold text-cyan-300 shrink-0">CATCH-UP</span>
              <button
                onClick={() => seekBy(-30)}
                aria-label="Zurückspulen"
                className="p-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black cursor-pointer"
              >
                <Rewind className="w-4 h-4" />
              </button>
              <div className="flex-1 h-1.5 rounded-full bg-white/20 overflow-hidden">
                <div className="h-full bg-cyan-400" style={{ width: `${mediaDuration > 0 ? Math.min(100, scrubSeconds / mediaDuration * 100) : 0}%` }} />
              </div>
              <button
                onClick={() => seekBy(30)}
                aria-label="Vorspulen"
                className="p-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black cursor-pointer"
              >
                <FastForward className="w-4 h-4" />
              </button>
              <span className="text-xs tabular-nums text-white/75">
                {scrubSpeed ? `${scrubSpeed > 0 ? '+' : ''}${scrubSpeed}s/s` : `+${scrubSeconds}s`}
              </span>
            </div>
          )}

          {recentChannels.length > 0 && (
            <div data-panel-zone="recent" className="space-y-1.5">
              <div className="text-[11px] uppercase tracking-wider text-white/60 px-1">Zuletzt gesehen</div>
              <div className="flex gap-2 overflow-x-auto no-scrollbar pb-1">
                {recentChannels.map((ch) => (
                  <button
                    key={ch.id}
                    onClick={() => {
                      onSelectChannel(ch);
                      setShowPanel(false);
                    }}
                    className={`shrink-0 w-36 px-3 py-2 rounded-2xl text-left transition cursor-pointer tv-tile ${
                      ch.id === activeChannel?.id ? 'pill-active' : 'glass'
                    }`}
                  >
                    <div className="text-[11px] opacity-70">{ch.number}</div>
                    <div className="text-xs font-semibold truncate">{displayName(ch)}</div>
                  </button>
                ))}
              </div>
            </div>
          )}

          <div data-panel-zone="actions" className="glass-strong rounded-2xl px-4 py-3 flex flex-wrap items-center justify-between gap-3">
            <div className="min-w-0">
              <div className="text-sm font-semibold truncate">
                {activeChannel ? displayName(activeChannel) : title} — {currentProgram?.title || activeChannel?.show || subtitle}
              </div>
              <div className="text-xs text-white/65">
                {catchupProgram ? 'Zeitversetzte Wiedergabe' : 'Live'} • ◀ springt direkt zum Favoriten-Stern
              </div>
            </div>
            <div className="flex flex-wrap items-center gap-2">
              <button
                onClick={() => {
                  setShowPanel(false);
                  setShowHistory(true);
                }}
                className="px-3.5 py-2 rounded-full bg-white/15 hover:bg-white hover:text-black text-xs font-semibold flex items-center gap-1.5 cursor-pointer"
              >
                <History className="w-3.5 h-3.5" /> Verlauf
              </button>
              {catchupProgram && (
                <button
                  onClick={() => {
                    setShowPanel(false);
                    onReturnLive();
                  }}
                  className="px-3.5 py-2 rounded-full bg-red-500/85 hover:bg-red-500 text-white text-xs font-semibold flex items-center gap-1.5 cursor-pointer"
                >
                  <Radio className="w-3.5 h-3.5" /> Live
                </button>
              )}
              <button
                onClick={togglePip}
                className="px-3.5 py-2 rounded-full bg-white/15 hover:bg-white hover:text-black text-xs font-semibold flex items-center gap-1.5 cursor-pointer"
              >
                <PictureInPicture2 className="w-3.5 h-3.5" /> PiP
              </button>
              <button
                onClick={() => onClose('epg')}
                className="px-3.5 py-2 rounded-full bg-white/15 hover:bg-white hover:text-black text-xs font-semibold cursor-pointer"
              >
                TV-Guide
              </button>
              {activeChannel && (
                <button
                  aria-label="Favorit umschalten"
                  aria-pressed={favorites.has(activeChannel.id)}
                  onClick={() => onToggleFavorite(activeChannel.id)}
                  className="px-3.5 py-2 rounded-full bg-white/15 hover:bg-white hover:text-black text-xs font-semibold flex items-center gap-1.5 cursor-pointer"
                >
                  <Star className={`w-3.5 h-3.5 ${favorites.has(activeChannel.id) ? 'fill-yellow-400 text-yellow-400' : ''}`} />
                  Favorit
                </button>
              )}
            </div>
          </div>
        </div>
      )}

      {/* Mini-OSD Bottom info bar */}
      {showInfo && !showList && !showPanel && (
        <div data-testid="mini-osd" className="relative z-10 mt-auto p-5 safe-pad flex flex-wrap items-end justify-between gap-3 pointer-events-none">
          <div className="glass-strong rounded-2xl px-5 py-3.5 flex flex-wrap items-center gap-4 pointer-events-auto">
            <div>
              <div className="flex items-center gap-2">
                <span className={`w-2 h-2 rounded-full ${catchupProgram ? 'bg-cyan-400' : 'bg-red-500'}`} />
                <span className="font-semibold text-base">{activeChannel ? displayName(activeChannel) : title}</span>
                {activeChannel && (
                  <span className="text-[11px] px-2 py-0.5 rounded bg-white/15 font-semibold">
                    {activeChannel.badge}
                  </span>
                )}
                {catchupProgram && (
                  <span className="text-[11px] px-2 py-0.5 rounded bg-cyan-500/25 text-cyan-200 font-semibold">Catch-up</span>
                )}
              </div>
              <div className="text-sm mt-1">{currentProgram?.title || activeChannel?.show || subtitle || 'Keine Programminformation'}</div>
              {currentProgram && <div className="text-xs text-white/70">{fmtTime(currentProgram.startMs)} – {fmtTime(currentProgram.endMs)} · Noch {info.remaining} Min.</div>}
              <div className="h-1 mt-2 rounded-full bg-white/20 overflow-hidden"><div className="h-full accent-bg" style={{ width: `${progress}%` }} /></div>
              <div className="text-xs text-white/70 mt-1">Danach: {nextProgram?.title || activeChannel?.nextShow || 'Keine Programminformation'}</div>
            </div>
            <div className="flex flex-wrap items-center gap-2">
              <button onClick={() => { void playerRef.current?.requestFullscreen?.().catch(() => {}); }} className="px-3 py-1.5 rounded-full bg-white/15 text-xs font-semibold">TV-Vollbild aktivieren</button>
              <button
                onClick={() => {
                  setPanelZone(recentChannels.length ? 'recent' : 'actions');
                  setShowPanel(true);
                }}
                className="px-3.5 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-xs font-semibold transition cursor-pointer"
              >
                OK Panel
              </button>
              <button
                onClick={() => setStage('channels_epg')}
                className="px-3.5 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-xs font-semibold transition cursor-pointer"
              >
                1× ◀ Sender &amp; EPG
              </button>
              <button
                onClick={() => setStage('preview')}
                className="px-3.5 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-xs font-semibold transition cursor-pointer"
              >
                ◀ lang Vorschau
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
                onClick={() => onClose('epg')}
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
