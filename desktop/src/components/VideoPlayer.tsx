import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertCircle,
  Bell,
  ExternalLink,
  FastForward,
  Maximize2,
  Minimize2,
  Pause,
  PictureInPicture2,
  Play,
  RefreshCw,
  Rewind,
  SkipBack,
  SkipForward,
  Star,
  Subtitles,
  Tv,
  Volume2,
  VolumeX,
  X
} from 'lucide-react';
import { Channel, EpgProgram, PlayerOverlayDesign, RemoteBinding } from '../types';
import { openInExternalVlc, useHlsVideo } from '../hooks';
import { VirtualList } from './VirtualList';

const BADGE_KEYS: Record<string, string[]> = {
  Enter: ['Enter'],
  Space: [' '],
  '▲▼': ['ArrowUp', 'ArrowDown', 'ChannelUp', 'ChannelDown', 'PageUp', 'PageDown'],
  '◀': ['ArrowLeft'],
  '▶': ['ArrowRight'],
  Esc: ['Escape'],
  M: ['m'],
  F: ['f'],
  P: ['p']
};

type OverlayStage = 'none' | 'channels_only' | 'channels_epg' | 'groups_channels';

interface VideoPlayerProps {
  streamUrl: string;
  title: string;
  subtitle: string;
  groups: string[];
  selectedGroup: string;
  channels: Channel[];
  activeChannel: Channel | null;
  recentChannels?: Channel[];
  epgByChannel?: Record<string, EpgProgram[]>;
  overlayDesign?: PlayerOverlayDesign;
  favorites: Set<string>;
  showReminder: boolean;
  startPosition?: number;
  hasPrevVod?: boolean;
  hasNextVod?: boolean;
  onPrevVod?: () => void;
  onNextVod?: () => void;
  onProgress?: (progress: number) => void;
  onEnded?: () => void;
  onSelectGroup: (group: string) => void;
  onSelectChannel: (channel: Channel) => void;
  onZap: (delta: number) => void;
  onJumpToNumber?: (num: number) => void;
  onJumpPreviousChannel?: () => void;
  onToggleFavorite: (id: string) => void;
  onSyncPlaylist?: () => void;
  onDismissReminder: () => void;
  onClose: () => void;
  bindings?: RemoteBinding[];
  onOpenSettings?: () => void;
}

const fmtTime = (ms: number) =>
  new Date(ms).toLocaleTimeString('de-DE', { hour: '2-digit', minute: '2-digit' });

const fmtDuration = (sec: number) => {
  if (!Number.isFinite(sec) || sec <= 0) return '00:00';
  const total = Math.floor(sec);
  const h = Math.floor(total / 3600);
  const m = Math.floor((total % 3600) / 60);
  const s = total % 60;
  return h > 0
    ? `${h}:${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`
    : `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
};

const SPEED_OPTIONS = [0.5, 0.75, 1, 1.25, 1.5, 2];

export const VideoPlayer: React.FC<VideoPlayerProps> = ({
  streamUrl,
  title,
  subtitle,
  groups,
  selectedGroup,
  channels,
  activeChannel,
  recentChannels = [],
  epgByChannel = {},
  overlayDesign = 'tivimate_split',
  favorites,
  showReminder,
  startPosition = 0,
  hasPrevVod = false,
  hasNextVod = false,
  onPrevVod,
  onNextVod,
  onProgress,
  onEnded,
  onSelectGroup,
  onSelectChannel,
  onZap,
  onJumpToNumber,
  onJumpPreviousChannel,
  onToggleFavorite,
  onSyncPlaylist,
  onDismissReminder,
  onClose,
  bindings,
  onOpenSettings
}) => {
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const osdTimerRef = useRef<number>();
  const digitTimerRef = useRef<number>();
  const lastSavedPctRef = useRef<number>(0);
  const onProgressRef = useRef(onProgress);
  onProgressRef.current = onProgress;
  const onEndedRef = useRef(onEnded);
  onEndedRef.current = onEnded;

  const isVod = !activeChannel;
  const [stage, setStage] = useState<OverlayStage>('none');
  const [digitBuffer, setDigitBuffer] = useState('');
  const [previewChannel, setPreviewChannel] = useState<Channel | null>(activeChannel);
  const [selectedProg, setSelectedProg] = useState<EpgProgram | null>(null);
  const [showInfo, setShowInfo] = useState(true);
  const [streamError, setStreamError] = useState<string | null>(null);
  const [reloadKey, setReloadKey] = useState(0);
  const [isPlaying, setIsPlaying] = useState(true);
  const [isMuted, setIsMuted] = useState(false);
  const [playbackRate, setPlaybackRate] = useState(1);
  const [curSec, setCurSec] = useState(0);
  const [durSec, setDurSec] = useState(0);
  const [zoomed, setZoomed] = useState(false);
  const [audioTracks, setAudioTracks] = useState<{ id: number; label: string }[]>([]);
  const [activeAudio, setActiveAudio] = useState<number>(0);
  const [subTracks, setSubTracks] = useState<{ id: number; label: string }[]>([]);
  const [activeSub, setActiveSub] = useState<number>(-1);
  const [nowText, setNowText] = useState(() =>
    new Date().toLocaleTimeString('de-DE', { hour: '2-digit', minute: '2-digit' })
  );

  const hlsRef = useHlsVideo(videoRef, streamUrl, reloadKey, setStreamError, isVod ? startPosition : 0);

  const showOsdTemporarily = () => {
    setShowInfo(true);
    window.clearTimeout(osdTimerRef.current);
    osdTimerRef.current = window.setTimeout(() => {
      setShowInfo(false);
    }, 5000);
  };

  useEffect(() => {
    showOsdTemporarily();
    setStreamError(null);
    setCurSec(0);
    setDurSec(0);
    lastSavedPctRef.current = 0;
    return () => window.clearTimeout(osdTimerRef.current);
  }, [streamUrl]);

  useEffect(() => {
    const v = videoRef.current;
    if (!v) return;
    const syncTracks = () => {
      const hls = hlsRef.current;
      if (hls && hls.audioTracks && hls.audioTracks.length > 0) {
        setAudioTracks(hls.audioTracks.map((t, idx) => ({ id: idx, label: t.name || t.lang || `Tonspur ${idx + 1}` })));
        setActiveAudio(hls.audioTrack >= 0 ? hls.audioTrack : 0);
      } else if ((v as any).audioTracks && (v as any).audioTracks.length > 0) {
        const list = (v as any).audioTracks;
        const arr: { id: number; label: string }[] = [];
        let sel = 0;
        for (let i = 0; i < list.length; i++) {
          arr.push({ id: i, label: list[i].label || list[i].language || `Tonspur ${i + 1}` });
          if (list[i].enabled) sel = i;
        }
        setAudioTracks(arr);
        setActiveAudio(sel);
      } else {
        setAudioTracks([]);
      }

      if (hls && hls.subtitleTracks && hls.subtitleTracks.length > 0) {
        setSubTracks(hls.subtitleTracks.map((t, idx) => ({ id: idx, label: t.name || t.lang || `Untertitel ${idx + 1}` })));
        setActiveSub(hls.subtitleTrack);
      } else if (v.textTracks && v.textTracks.length > 0) {
        const arr: { id: number; label: string }[] = [];
        let sel = -1;
        for (let i = 0; i < v.textTracks.length; i++) {
          arr.push({ id: i, label: v.textTracks[i].label || v.textTracks[i].language || `Untertitel ${i + 1}` });
          if (v.textTracks[i].mode === 'showing') sel = i;
        }
        setSubTracks(arr);
        setActiveSub(sel);
      } else {
        setSubTracks([]);
      }
    };

    const onTime = () => {
      setCurSec(v.currentTime || 0);
      if (Number.isFinite(v.duration) && v.duration > 0) {
        setDurSec(v.duration);
        const pct = Math.max(0, Math.min(1, v.currentTime / v.duration));
        if (Math.abs(pct - lastSavedPctRef.current) >= 0.02) {
          lastSavedPctRef.current = pct;
          onProgressRef.current?.(pct);
        }
      }
    };
    const onMeta = () => {
      if (Number.isFinite(v.duration) && v.duration > 0) setDurSec(v.duration);
      syncTracks();
    };
    const onPlay = () => {
      setIsPlaying(true);
      syncTracks();
    };
    const onPause = () => setIsPlaying(false);
    const onEnd = () => {
      setIsPlaying(false);
      onProgressRef.current?.(1);
      onEndedRef.current?.();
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
  }, [streamUrl, reloadKey]);

  useEffect(() => {
    setPreviewChannel(activeChannel || channels[0] || null);
    setSelectedProg(null);
  }, [activeChannel?.id, selectedGroup]);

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
  const activePrograms = useMemo(() => programsFor(activeChannel), [activeChannel?.id, epgByChannel]);
  const activeIndex = useMemo(
    () => Math.max(0, channels.findIndex((c) => c.id === activeChannel?.id)),
    [channels, activeChannel?.id]
  );
  const activeGroupIndex = useMemo(
    () => Math.max(0, groups.indexOf(selectedGroup)),
    [groups, selectedGroup]
  );

  const now = Date.now();
  const detailProg =
    selectedProg ||
    shownPrograms.find((p) => now >= p.startMs && now <= p.endMs) ||
    shownPrograms[0] ||
    null;

  // Compute live & next program info for the TiviMate Mini-OSD banner
  const osdLiveIdx = activePrograms.findIndex((p) => now >= p.startMs && now <= p.endMs);
  const osdCurrent = osdLiveIdx >= 0 ? activePrograms[osdLiveIdx] : activePrograms[0] || null;
  const osdNext = osdLiveIdx >= 0 ? activePrograms[osdLiveIdx + 1] : activePrograms[1] || null;
  const osdRemainingMin = osdCurrent ? Math.max(0, Math.round((osdCurrent.endMs - now) / 60_000)) : null;
  const osdProgress = osdCurrent
    ? Math.max(0, Math.min(100, Math.round(((now - osdCurrent.startMs) / Math.max(1, osdCurrent.endMs - osdCurrent.startMs)) * 100)))
    : activeChannel?.progress != null
    ? Math.round(activeChannel.progress * 100)
    : null;

  // Keyboard / remote navigation:
  // Ch+/Ch- or Up/Down (when overlay closed) -> Quick-Zap + Mini-OSD banner (5s)
  // 1x ArrowLeft -> Slim Quick-Channel list + EPG (audio keeps playing)
  // 2x ArrowLeft -> Groups + Channel list
  // Esc -> steps back cleanly (groups -> channels -> none -> close player)
  useEffect(() => {
    const run = (action: string, key: string) => {
      switch (action) {
        case 'Senderliste öffnen':
          setStage((s) => (s === 'none' ? 'channels_epg' : 'none'));
          break;
        case 'Schnellmenü öffnen':
          showOsdTemporarily();
          setStage('channels_epg');
          break;
        case 'Sender wechseln':
          onZap(key === 'ArrowUp' || key === 'ChannelUp' || key === 'PageUp' ? -1 : 1);
          showOsdTemporarily();
          break;
        case 'Vorheriger Sender':
          onZap(-1);
          showOsdTemporarily();
          break;
        case 'Info-Leiste anzeigen':
          setShowInfo((v) => {
            if (!v) showOsdTemporarily();
            else window.clearTimeout(osdTimerRef.current);
            return !v;
          });
          break;
        case 'TV-Guide öffnen':
          onClose();
          break;
        case 'Einstellungen öffnen':
          onOpenSettings ? onOpenSettings() : onClose();
          break;
        case 'Zu Favoriten':
          if (activeChannel) onToggleFavorite(activeChannel.id);
          showOsdTemporarily();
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

      // VOD (Movies & Series) dedicated keyboard controls matching iOS NativePlayerViewController
      if (isVod) {
        if (e.key === ' ' || e.key === 'k') {
          e.preventDefault();
          const v = videoRef.current;
          if (v) v.paused ? v.play().catch(() => {}) : v.pause();
          showOsdTemporarily();
          return;
        }
        if (e.key === 'ArrowLeft') {
          e.preventDefault();
          const v = videoRef.current;
          if (v) v.currentTime = Math.max(0, (v.currentTime || 0) - 10);
          showOsdTemporarily();
          return;
        }
        if (e.key === 'ArrowRight') {
          e.preventDefault();
          const v = videoRef.current;
          if (v) v.currentTime = Math.min(v.duration || Infinity, (v.currentTime || 0) + 10);
          showOsdTemporarily();
          return;
        }
        if (e.key.toLowerCase() === 'j') {
          e.preventDefault();
          const v = videoRef.current;
          if (v) v.currentTime = Math.max(0, (v.currentTime || 0) - 30);
          showOsdTemporarily();
          return;
        }
        if (e.key.toLowerCase() === 'l') {
          e.preventDefault();
          const v = videoRef.current;
          if (v) v.currentTime = Math.min(v.duration || Infinity, (v.currentTime || 0) + 30);
          showOsdTemporarily();
          return;
        }
        if ((e.key.toLowerCase() === 'n' || e.key === 'MediaTrackNext') && hasNextVod && onNextVod) {
          e.preventDefault();
          onNextVod();
          showOsdTemporarily();
          return;
        }
        if ((e.key.toLowerCase() === 'b' || e.key === 'MediaTrackPrevious') && hasPrevVod && onPrevVod) {
          e.preventDefault();
          onPrevVod();
          showOsdTemporarily();
          return;
        }
        if (e.key.toLowerCase() === 'm') {
          e.preventDefault();
          const v = videoRef.current;
          if (v) {
            v.muted = !v.muted;
            setIsMuted(v.muted);
          }
          showOsdTemporarily();
          return;
        }
        if (e.key === 'Escape' || e.key === 'Backspace') {
          e.preventDefault();
          onClose();
          return;
        }
        if (e.key.toLowerCase() === 'p') {
          e.preventDefault();
          togglePipRef.current();
          return;
        }
        if (e.key.toLowerCase() === 'z') {
          e.preventDefault();
          setZoomed((z) => !z);
          showOsdTemporarily();
          return;
        }
        return;
      }

      // Dedicated hardware channel keys always zap immediately (TiviMate behavior)
      if (e.key === 'ChannelUp' || e.key === 'PageUp' || e.key === 'MediaTrackPrevious') {
        e.preventDefault();
        onZap(-1);
        showOsdTemporarily();
        return;
      }
      if (e.key === 'ChannelDown' || e.key === 'PageDown' || e.key === 'MediaTrackNext') {
        e.preventDefault();
        onZap(1);
        showOsdTemporarily();
        return;
      }

      // Direct channel number input (0-9)
      if (/^[0-9]$/.test(e.key)) {
        e.preventDefault();
        setDigitBuffer((prev) => {
          const next = (prev + e.key).slice(0, 5);
          window.clearTimeout(digitTimerRef.current);
          digitTimerRef.current = window.setTimeout(() => {
            const num = parseInt(next, 10);
            if (!Number.isNaN(num) && onJumpToNumber) onJumpToNumber(num);
            setDigitBuffer('');
            showOsdTemporarily();
          }, 1100);
          return next;
        });
        return;
      }

      if (e.key === 'Enter' && digitBuffer) {
        e.preventDefault();
        window.clearTimeout(digitTimerRef.current);
        const num = parseInt(digitBuffer, 10);
        if (!Number.isNaN(num) && onJumpToNumber) onJumpToNumber(num);
        setDigitBuffer('');
        showOsdTemporarily();
        return;
      }

      if (e.key === 'Backspace' && !digitBuffer && onJumpPreviousChannel) {
        e.preventDefault();
        onJumpPreviousChannel();
        showOsdTemporarily();
        return;
      }

      if (e.key === 'ArrowLeft') {
        e.preventDefault();
        document.body.classList.add('dpad-mode');
        if (overlayDesign === 'apple_compact') {
          setStage((s) => (s === 'none' ? 'channels_only' : 'none'));
        } else {
          setStage((s) =>
            s === 'none'
              ? 'channels_only'
              : s === 'channels_only' || s === 'channels_epg'
              ? 'groups_channels'
              : 'none'
          );
        }
        return;
      }
      if (e.key === 'ArrowRight' && stage === 'groups_channels') {
        e.preventDefault();
        setStage('channels_only');
        return;
      }
      if (e.key === 'ArrowRight' && stage === 'channels_only') {
        e.preventDefault();
        setStage('channels_epg');
        return;
      }
      if (e.key === 'Escape' && stage !== 'none') {
        e.preventDefault();
        setStage((s) => (s === 'groups_channels' ? 'channels_only' : 'none'));
        return;
      }
      // When overlay is open, let spatial navigation handle ArrowUp/ArrowDown/ArrowRight inside the list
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
        showOsdTemporarily();
      } else if (k === 'p') {
        togglePipRef.current();
      } else if (k === 'Enter' || k === ' ') {
        e.preventDefault();
        setStage((s) => (s === 'none' ? 'channels_epg' : 'none'));
      }
    };
    window.addEventListener('keydown', handler);
    return () => {
      window.removeEventListener('keydown', handler);
      window.clearTimeout(digitTimerRef.current);
    };
  }, [isVod, stage, digitBuffer, overlayDesign, activeChannel, bindings, hasPrevVod, hasNextVod, onPrevVod, onNextVod, onClose, onZap, onJumpToNumber, onJumpPreviousChannel, onToggleFavorite, onOpenSettings]);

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

  const togglePlayPause = () => {
    const v = videoRef.current;
    if (!v) return;
    if (v.paused) v.play().catch(() => {});
    else v.pause();
    showOsdTemporarily();
  };

  const toggleMute = () => {
    const v = videoRef.current;
    if (!v) return;
    v.muted = !v.muted;
    setIsMuted(v.muted);
    showOsdTemporarily();
  };

  const cyclePlaybackRate = () => {
    const v = videoRef.current;
    const idx = SPEED_OPTIONS.indexOf(playbackRate);
    const next = SPEED_OPTIONS[(idx + 1) % SPEED_OPTIONS.length];
    if (v) v.playbackRate = next;
    setPlaybackRate(next);
    showOsdTemporarily();
  };

  const seekBy = (deltaSec: number) => {
    const v = videoRef.current;
    if (!v) return;
    const target = Math.max(0, Math.min(v.duration || Infinity, (v.currentTime || 0) + deltaSec));
    v.currentTime = target;
    setCurSec(target);
    showOsdTemporarily();
  };

  const selectAudioTrack = (id: number) => {
    const hls = hlsRef.current;
    const v = videoRef.current as any;
    if (hls && hls.audioTracks && hls.audioTracks.length > id) {
      hls.audioTrack = id;
    } else if (v?.audioTracks) {
      for (let i = 0; i < v.audioTracks.length; i++) {
        v.audioTracks[i].enabled = i === id;
      }
    }
    setActiveAudio(id);
    showOsdTemporarily();
  };

  const selectSubTrack = (id: number) => {
    const hls = hlsRef.current;
    const v = videoRef.current;
    if (hls && hls.subtitleTracks && hls.subtitleTracks.length > 0) {
      hls.subtitleTrack = id;
    } else if (v?.textTracks) {
      for (let i = 0; i < v.textTracks.length; i++) {
        v.textTracks[i].mode = i === id ? 'showing' : 'disabled';
      }
    }
    setActiveSub(id);
    showOsdTemporarily();
  };

  const mountedAt = useRef(Date.now());
  const showList = !isVod && stage !== 'none';

  return (
    <div
      className="fixed inset-0 z-50 bg-black flex flex-col justify-between overflow-hidden"
      onMouseMove={() => {
        if (isVod) showOsdTemporarily();
      }}
    >
      <video
        ref={videoRef}
        className={`absolute inset-0 w-full h-full ${zoomed ? 'object-cover' : 'object-contain'} bg-black cursor-pointer`}
        autoPlay
        playsInline
        controls={false}
        onClick={() => {
          if (Date.now() - mountedAt.current < 300) return;
          if (isVod) {
            togglePlayPause();
          } else {
            setStage((s) => (s === 'none' ? 'channels_epg' : 'none'));
            showOsdTemporarily();
          }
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
              <button
                onClick={() => openInExternalVlc(streamUrl, title)}
                className="px-4 py-1.5 rounded-full bg-orange-500/25 border border-orange-400/40 text-orange-100 text-xs font-semibold flex items-center gap-1 cursor-pointer"
              >
                <ExternalLink className="w-3.5 h-3.5" /> In VLC öffnen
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
          {/* IMG_5038: Far-left Virtualized Groups Column (shown on 2x ◀) */}
          {stage === 'groups_channels' && (
            <div className="w-[230px] shrink-0 h-full pr-2">
              <VirtualList
                items={groups}
                estimateSize={42}
                gap={4}
                className="h-full"
                scrollToIndex={activeGroupIndex}
                getItemKey={(grp) => grp}
                renderItem={(grp) => (
                  <button
                    data-nav-zone="player-groups"
                    onMouseEnter={() => onSelectGroup(grp)}
                    onClick={() => {
                      onSelectGroup(grp);
                      setStage('channels_epg');
                    }}
                    className={`w-full h-full text-left px-3.5 rounded-xl text-sm font-medium truncate transition cursor-pointer ${
                      selectedGroup === grp ? 'pill-active font-semibold' : 'text-white/85 hover:bg-white/10'
                    }`}
                  >
                    {grp}
                  </button>
                )}
              />
            </div>
          )}

          {/* Virtualized Slim Quick-Channel List Column (50,000+ channels @ 60fps) */}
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
                <span className="text-[11px] text-white/55 tabular-nums">{channels.length}</span>
                <button
                  onClick={() => setStage('none')}
                  className="p-1 rounded-full bg-white/10 hover:bg-white hover:text-black transition cursor-pointer"
                >
                  <X className="w-3.5 h-3.5" />
                </button>
              </div>
            </div>

            <VirtualList
              items={channels}
              estimateSize={58}
              gap={4}
              className="flex-1 pr-1"
              scrollToIndex={activeIndex}
              getItemKey={(ch) => ch.id}
              empty={
                <div className="py-10 px-3 text-center space-y-3">
                  <p className="text-xs text-white/60">Keine Sender in „{selectedGroup}“.</p>
                  <button
                    onClick={() => setStage('groups_channels')}
                    className="px-3.5 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-xs font-semibold transition cursor-pointer"
                  >
                    Gruppen öffnen
                  </button>
                </div>
              }
              renderItem={(ch) => {
                const isPlaying = ch.id === activeChannel?.id;
                const isPreview = ch.id === shownCh?.id;
                return (
                  <button
                    data-nav-zone="player-channels"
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
                      } else if (isPlaying) {
                        setStage('none');
                      } else {
                        onSelectChannel(ch);
                      }
                    }}
                    className={`w-full h-full text-left px-2.5 py-2 rounded-xl transition cursor-pointer ${
                      isPreview && stage === 'channels_epg'
                        ? 'pill-active'
                        : isPlaying
                        ? 'bg-white/15'
                        : 'hover:bg-white/10'
                    }`}
                  >
                    <div className="flex items-center gap-2.5 h-full">
                      <div className="w-9 h-9 rounded-lg bg-white/15 shrink-0 flex items-center justify-center overflow-hidden">
                        {ch.logoUrl ? (
                          <img src={ch.logoUrl} alt="" className="w-8 h-8 object-contain" loading="lazy" />
                        ) : (
                          <Tv className="w-4 h-4 opacity-75" />
                        )}
                      </div>
                      <div className="flex-1 min-w-0">
                        <div className="text-xs font-semibold truncate flex items-center gap-1">
                          <span className="opacity-70 tabular-nums">{ch.number}</span>
                          <span className="truncate">{ch.name}</span>
                          {favorites.has(ch.id) && (
                            <Star className="w-3 h-3 fill-yellow-400 text-yellow-400 shrink-0" />
                          )}
                        </div>
                        <div className="text-[11px] opacity-70 truncate">{ch.show || 'Keine Information'}</div>
                        {ch.progress != null && (
                          <div
                            className={`w-full h-0.5 rounded-full mt-1 overflow-hidden ${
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
              }}
            />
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
                          data-nav-zone="player-epg"
                          onFocus={() => setSelectedProg(p)}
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
                data-nav-zone="player-groups"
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
                <p className="text-xs text-white/60 tabular-nums">{channels.length} Kanäle</p>
              </div>
              <button
                onClick={() => setStage('none')}
                className="p-2 rounded-full bg-white/10 hover:bg-white hover:text-black transition cursor-pointer"
                aria-label="Schließen"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <VirtualList
              items={channels}
              estimateSize={56}
              gap={6}
              className="flex-1 pr-1"
              scrollToIndex={activeIndex}
              getItemKey={(ch) => ch.id}
              empty={<p className="text-center text-xs text-white/55 py-10">Keine Sender in dieser Gruppe.</p>}
              renderItem={(ch) => {
                const isActive = ch.id === activeChannel?.id;
                return (
                  <button
                    data-nav-zone="player-channels"
                    onClick={() => {
                      onSelectChannel(ch);
                      setStage('none');
                    }}
                    className={`w-full h-full text-left px-3 py-2 rounded-2xl transition cursor-pointer ${
                      isActive ? 'pill-active' : 'hover:bg-white/10'
                    }`}
                  >
                    <div className="flex items-center gap-2.5 h-full">
                      <span className="text-xs opacity-60 w-7 tabular-nums">{ch.number}</span>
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
              }}
            />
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

      {/* Direct Channel Number Input OSD (0-9) */}
      {digitBuffer && (
        <div className="fixed top-8 right-8 z-30 glass-strong rounded-2xl px-6 py-3 border border-white/25 shadow-2xl pointer-events-none">
          <div className="text-[10px] uppercase tracking-widest text-white/60 font-semibold">
            Sender wählen
          </div>
          <div className="text-4xl font-black tabular-nums tracking-wider accent-text leading-tight">
            {digitBuffer}<span className="animate-pulse text-white/50">_</span>
          </div>
        </div>
      )}

      {/* VOD Full Control Bar (Movies & Series — matches iOS NativePlayerViewController) */}
      {isVod && (showInfo || !isPlaying) && !streamError && (
        <div className="relative z-10 mt-auto p-5 safe-pad flex items-end justify-center pointer-events-none osd-animate">
          <div className="glass-strong rounded-3xl px-5 py-4 w-full max-w-3xl pointer-events-auto space-y-3">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div className="min-w-0">
                <div className="font-bold text-lg leading-tight truncate">{title}</div>
                {subtitle && <div className="text-xs text-white/70 truncate mt-0.5">{subtitle}</div>}
              </div>
              <div className="flex flex-wrap items-center gap-1.5">
                {audioTracks.length > 1 && (
                  <label className="px-2.5 py-1.5 rounded-full bg-white/15 text-[11px] font-semibold flex items-center gap-1 cursor-pointer">
                    <Volume2 className="w-3.5 h-3.5" />
                    <select
                      value={activeAudio}
                      onChange={(e) => selectAudioTrack(Number(e.target.value))}
                      className="bg-transparent outline-none cursor-pointer"
                      aria-label="Tonspur wählen"
                    >
                      {audioTracks.map((t) => (
                        <option key={t.id} value={t.id} className="text-black">
                          {t.label}
                        </option>
                      ))}
                    </select>
                  </label>
                )}
                {subTracks.length > 0 && (
                  <label className="px-2.5 py-1.5 rounded-full bg-white/15 text-[11px] font-semibold flex items-center gap-1 cursor-pointer">
                    <Subtitles className="w-3.5 h-3.5" />
                    <select
                      value={activeSub}
                      onChange={(e) => selectSubTrack(Number(e.target.value))}
                      className="bg-transparent outline-none cursor-pointer"
                      aria-label="Untertitel wählen"
                    >
                      <option value={-1} className="text-black">Untertitel: Aus</option>
                      {subTracks.map((t) => (
                        <option key={t.id} value={t.id} className="text-black">
                          {t.label}
                        </option>
                      ))}
                    </select>
                  </label>
                )}
                <button
                  onClick={() => {
                    setZoomed((z) => !z);
                    showOsdTemporarily();
                  }}
                  className="px-3 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-[11px] font-semibold transition flex items-center gap-1 cursor-pointer"
                  title="Bildformat wechseln (Z)"
                >
                  {zoomed ? <Minimize2 className="w-3.5 h-3.5" /> : <Maximize2 className="w-3.5 h-3.5" />}
                  {zoomed ? 'Einpassen' : 'Zoom'}
                </button>
                <button
                  onClick={togglePip}
                  className="px-3 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-[11px] font-semibold transition flex items-center gap-1 cursor-pointer"
                >
                  <PictureInPicture2 className="w-3.5 h-3.5" /> PiP
                </button>
                <button
                  onClick={() => openInExternalVlc(streamUrl, title)}
                  className="px-3 py-1.5 rounded-full bg-orange-500/25 border border-orange-400/40 text-orange-100 hover:bg-orange-500/40 text-[11px] font-semibold transition flex items-center gap-1 cursor-pointer"
                  title="Stream direkt in VLC / IINA öffnen (ideal für MKV, AC3, DTS)"
                >
                  <ExternalLink className="w-3.5 h-3.5" /> VLC
                </button>
                <button
                  onClick={onClose}
                  className="px-3.5 py-1.5 rounded-full bg-white text-black hover:opacity-90 text-[11px] font-semibold transition cursor-pointer"
                >
                  Zurück
                </button>
              </div>
            </div>

            {/* Scrubber timeline */}
            <div className="flex items-center gap-3">
              <span className="text-xs font-semibold tabular-nums text-white/85 w-14">{fmtDuration(curSec)}</span>
              <input
                type="range"
                min={0}
                max={durSec > 0 ? durSec : 100}
                step={1}
                value={durSec > 0 ? Math.min(curSec, durSec) : 0}
                onChange={(e) => {
                  const val = Number(e.target.value);
                  const v = videoRef.current;
                  if (v && durSec > 0) {
                    v.currentTime = val;
                    setCurSec(val);
                  }
                  showOsdTemporarily();
                }}
                className="flex-1 accent-white cursor-pointer h-1.5"
                aria-label="Zeitposition"
              />
              <span className="text-xs font-semibold tabular-nums text-white/65 w-14 text-right">
                {durSec > 0 ? `-${fmtDuration(Math.max(0, durSec - curSec))}` : '--:--'}
              </span>
            </div>

            {/* Playback transport buttons */}
            <div className="flex flex-wrap items-center justify-between gap-2 pt-1 border-t border-white/10">
              <div className="flex flex-wrap items-center gap-1.5">
                <button
                  onClick={() => hasPrevVod && onPrevVod && onPrevVod()}
                  disabled={!hasPrevVod}
                  className={`px-3 py-1.5 rounded-full text-xs font-semibold transition flex items-center gap-1 ${
                    hasPrevVod
                      ? 'bg-white/15 hover:bg-white hover:text-black cursor-pointer'
                      : 'bg-white/5 text-white/30 cursor-not-allowed'
                  }`}
                  title="Vorherige Folge / Vorheriger Titel (B)"
                >
                  <SkipBack className="w-3.5 h-3.5" /> Vorherige
                </button>
                <button
                  onClick={() => seekBy(-30)}
                  className="px-2.5 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-xs font-semibold transition flex items-center gap-1 cursor-pointer"
                  title="30 Sekunden zurück (J)"
                >
                  <Rewind className="w-3.5 h-3.5" /> -30s
                </button>
                <button
                  onClick={() => seekBy(-10)}
                  className="px-2.5 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-xs font-semibold transition flex items-center gap-1 cursor-pointer"
                  title="10 Sekunden zurück (◀)"
                >
                  <Rewind className="w-3.5 h-3.5" /> -10s
                </button>
                <button
                  onClick={togglePlayPause}
                  className="px-4 py-1.5 rounded-full bg-white text-black hover:opacity-90 text-xs font-semibold transition flex items-center gap-1.5 cursor-pointer"
                  title="Play / Pause (Leertaste)"
                >
                  {isPlaying ? <Pause className="w-3.5 h-3.5 fill-black" /> : <Play className="w-3.5 h-3.5 fill-black" />}
                  {isPlaying ? 'Pause' : 'Wiedergeben'}
                </button>
                <button
                  onClick={() => seekBy(10)}
                  className="px-2.5 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-xs font-semibold transition flex items-center gap-1 cursor-pointer"
                  title="10 Sekunden vor (▶)"
                >
                  <FastForward className="w-3.5 h-3.5" /> +10s
                </button>
                <button
                  onClick={() => seekBy(30)}
                  className="px-2.5 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-xs font-semibold transition flex items-center gap-1 cursor-pointer"
                  title="30 Sekunden vor (L)"
                >
                  <FastForward className="w-3.5 h-3.5" /> +30s
                </button>
                <button
                  onClick={() => hasNextVod && onNextVod && onNextVod()}
                  disabled={!hasNextVod}
                  className={`px-3 py-1.5 rounded-full text-xs font-semibold transition flex items-center gap-1 ${
                    hasNextVod
                      ? 'bg-white/15 hover:bg-white hover:text-black cursor-pointer'
                      : 'bg-white/5 text-white/30 cursor-not-allowed'
                  }`}
                  title="Nächste Folge / Nächster Titel (N)"
                >
                  <SkipForward className="w-3.5 h-3.5" /> Nächste
                </button>
                <button
                  onClick={toggleMute}
                  className="px-2.5 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-xs font-semibold transition flex items-center gap-1 cursor-pointer"
                  title="Ton ein / Stumm (M)"
                >
                  {isMuted ? <VolumeX className="w-3.5 h-3.5 text-red-300" /> : <Volume2 className="w-3.5 h-3.5" />}
                  {isMuted ? 'Stumm' : 'Ton'}
                </button>
                <button
                  onClick={cyclePlaybackRate}
                  className="px-2.5 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-xs font-semibold tabular-nums transition cursor-pointer"
                  title="Wiedergabegeschwindigkeit wechseln"
                >
                  {playbackRate}×
                </button>
              </div>
              <span className="text-[11px] text-white/50 hidden lg:inline">
                Leertaste Pause • ◀ ▶ ±10s • B/N Vorh./Nächste • M Stumm
              </span>
            </div>
          </div>
        </div>
      )}

      {/* TiviMate Mini-OSD Banner (auto-shows for 5s on Zap / Channel+/Channel- / Arrow Up/Down) */}
      {!isVod && showInfo && !showList && (
        <div className="relative z-10 mt-auto p-5 safe-pad flex items-end justify-between gap-4 pointer-events-none osd-animate">
          <div className="glass-strong rounded-3xl px-5 py-4 w-full max-w-3xl pointer-events-auto space-y-2.5">
            <div className="flex items-center gap-3.5">
              {/* Channel Logo */}
              <div className="w-12 h-12 rounded-2xl bg-white/10 shrink-0 flex items-center justify-center overflow-hidden border border-white/15">
                {activeChannel?.logoUrl ? (
                  <img src={activeChannel.logoUrl} alt="" className="w-10 h-10 object-contain" />
                ) : (
                  <Tv className="w-5 h-5 opacity-80" />
                )}
              </div>

              <div className="flex-1 min-w-0">
                <div className="flex flex-wrap items-center gap-2">
                  {activeChannel && (
                    <span className="text-xs font-bold tabular-nums accent-text">
                      #{activeChannel.number}
                    </span>
                  )}
                  <span className="w-2 h-2 rounded-full bg-red-500 shrink-0" />
                  <span className="font-bold text-lg leading-tight truncate">{title}</span>
                  {activeChannel && (
                    <span className="text-[10px] px-2 py-0.5 rounded bg-white/15 font-semibold">
                      {activeChannel.badge}
                    </span>
                  )}
                  {activeChannel && (
                    <button
                      onClick={() => {
                        onToggleFavorite(activeChannel.id);
                        showOsdTemporarily();
                      }}
                      className="p-1 rounded-full hover:bg-white/15 transition cursor-pointer"
                      title={favorites.has(activeChannel.id) ? 'Aus Favoriten entfernen' : 'Als Favorit markieren'}
                      aria-label="Favorit umschalten"
                    >
                      <Star
                        className={`w-4 h-4 ${
                          favorites.has(activeChannel.id) ? 'fill-yellow-400 text-yellow-400' : 'text-white/55'
                        }`}
                      />
                    </button>
                  )}
                </div>

                {/* Current Show + Time + Remaining Minutes */}
                <div className="flex flex-wrap items-center justify-between gap-2 text-xs text-white/85 mt-0.5">
                  <span className="font-medium truncate">
                    {osdCurrent?.title || activeChannel?.show || subtitle || 'Live'}
                  </span>
                  <span className="text-white/65 tabular-nums shrink-0">
                    {osdCurrent
                      ? `${fmtTime(osdCurrent.startMs)} – ${fmtTime(osdCurrent.endMs)}`
                      : activeChannel?.timeRange || 'Live'}
                    {osdRemainingMin != null && osdRemainingMin > 0 && ` • Noch ${osdRemainingMin} Min.`}
                  </span>
                </div>

                {/* Progress Bar */}
                {osdProgress != null && (
                  <div className="w-full h-1 rounded-full bg-white/20 overflow-hidden mt-1.5">
                    <div
                      className="h-full rounded-full accent-bg transition-all duration-300"
                      style={{ width: `${osdProgress}%` }}
                    />
                  </div>
                )}

                {/* Next Program */}
                {(osdNext || activeChannel?.nextShow) && (
                  <div className="text-[11px] text-white/60 mt-1 truncate">
                    <span className="font-semibold text-white/75">Danach: </span>
                    {osdNext
                      ? `${fmtTime(osdNext.startMs)} · ${osdNext.title}`
                      : `${activeChannel?.nextTime ? `${activeChannel.nextTime} · ` : ''}${activeChannel?.nextShow}`}
                  </div>
                )}
              </div>
            </div>

            {/* Quick-access Recent Channels row */}
            {recentChannels.length > 0 && (
              <div className="flex items-center gap-1.5 overflow-x-auto no-scrollbar pt-1">
                <span className="text-[10px] font-semibold uppercase tracking-wide text-white/45 shrink-0 mr-1">
                  Zuletzt:
                </span>
                {recentChannels.slice(0, 6).map((rc) => (
                  <button
                    key={rc.id}
                    onClick={() => {
                      onSelectChannel(rc);
                      showOsdTemporarily();
                    }}
                    className={`px-2.5 py-1 rounded-full text-[11px] font-medium shrink-0 transition cursor-pointer ${
                      rc.id === activeChannel?.id
                        ? 'bg-white text-black'
                        : 'bg-white/10 text-white/80 hover:bg-white/20'
                    }`}
                  >
                    #{rc.number} {rc.name}
                  </button>
                ))}
              </div>
            )}

            <div className="flex flex-wrap items-center justify-between gap-2 pt-1 border-t border-white/10">
              <div className="flex flex-wrap items-center gap-1.5">
                <button
                  onClick={() => {
                    onZap(-1);
                    showOsdTemporarily();
                  }}
                  className="px-2.5 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-[11px] font-semibold transition flex items-center gap-1 cursor-pointer"
                  title="Vorheriger Sender (▲)"
                >
                  <SkipBack className="w-3 h-3" /> Vorh.
                </button>
                <button
                  onClick={togglePlayPause}
                  className="px-3 py-1.5 rounded-full bg-white text-black hover:opacity-90 text-[11px] font-semibold transition flex items-center gap-1 cursor-pointer"
                  title="Play / Pause"
                >
                  {isPlaying ? <Pause className="w-3 h-3 fill-black" /> : <Play className="w-3 h-3 fill-black" />}
                  {isPlaying ? 'Pause' : 'Play'}
                </button>
                <button
                  onClick={() => {
                    onZap(1);
                    showOsdTemporarily();
                  }}
                  className="px-2.5 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-[11px] font-semibold transition flex items-center gap-1 cursor-pointer"
                  title="Nächster Sender (▼)"
                >
                  <SkipForward className="w-3 h-3" /> Nächst.
                </button>
                <button
                  onClick={toggleMute}
                  className="px-2.5 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-[11px] font-semibold transition flex items-center gap-1 cursor-pointer"
                  title="Ton ein / Stumm"
                >
                  {isMuted ? <VolumeX className="w-3 h-3 text-red-300" /> : <Volume2 className="w-3 h-3" />}
                  {isMuted ? 'Stumm' : 'Ton'}
                </button>
                <button
                  onClick={() => setStage('channels_epg')}
                  className="px-3 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-[11px] font-semibold transition cursor-pointer"
                >
                  OK Senderliste
                </button>
                <button
                  onClick={() => setStage('channels_only')}
                  className="px-3 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-[11px] font-semibold transition cursor-pointer"
                >
                  1× ◀ Ohne EPG
                </button>
                <button
                  onClick={() => setStage('groups_channels')}
                  className="px-3 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-[11px] font-semibold transition cursor-pointer"
                >
                  2× ◀ Gruppen
                </button>
                {onJumpPreviousChannel && (
                  <button
                    onClick={() => {
                      onJumpPreviousChannel();
                      showOsdTemporarily();
                    }}
                    className="px-3 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-[11px] font-semibold transition cursor-pointer"
                    title="Zurück zum vorherigen Sender (Rücktaste)"
                  >
                    ↩ Letzter
                  </button>
                )}
                <button
                  onClick={() => {
                    setZoomed((z) => !z);
                    showOsdTemporarily();
                  }}
                  className="px-3 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-[11px] font-semibold transition flex items-center gap-1 cursor-pointer"
                >
                  {zoomed ? <Minimize2 className="w-3 h-3" /> : <Maximize2 className="w-3 h-3" />}
                  {zoomed ? 'Fit' : 'Zoom'}
                </button>
                <button
                  onClick={() => openInExternalVlc(streamUrl, title)}
                  className="px-3 py-1.5 rounded-full bg-orange-500/25 border border-orange-400/40 text-orange-100 text-[11px] font-semibold transition flex items-center gap-1 cursor-pointer"
                >
                  <ExternalLink className="w-3 h-3" /> VLC
                </button>
                {onSyncPlaylist && (
                  <button
                    onClick={onSyncPlaylist}
                    className="px-3 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-[11px] font-semibold transition flex items-center gap-1 cursor-pointer"
                  >
                    <RefreshCw className="w-3 h-3" /> Sync
                  </button>
                )}
                <button
                  onClick={togglePip}
                  className="px-3 py-1.5 rounded-full bg-white/15 hover:bg-white hover:text-black text-[11px] font-semibold transition flex items-center gap-1 cursor-pointer"
                >
                  <PictureInPicture2 className="w-3 h-3" /> PiP
                </button>
                <button
                  onClick={onClose}
                  className="px-3.5 py-1.5 rounded-full bg-white text-black hover:opacity-90 text-[11px] font-semibold transition cursor-pointer"
                >
                  Zurück
                </button>
              </div>
              <span className="text-[11px] text-white/50 hidden sm:inline">
                0–9 Direkteingabe • ▲▼ Zappen
              </span>
            </div>
          </div>
          <span className="text-sm text-white/85 font-semibold tabular-nums glass px-3 py-1.5 rounded-full shrink-0">
            {nowText}
          </span>
        </div>
      )}
    </div>
  );
};


