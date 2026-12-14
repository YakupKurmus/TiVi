import { MutableRefObject, RefObject, useEffect, useRef, useState } from 'react';
import Hls from 'hls.js';

export function useIsMobile(breakpoint = 820): boolean {
  const query = `(max-width: ${breakpoint}px), (pointer: coarse) and (max-height: 520px)`;
  const [match, setMatch] = useState(() => window.matchMedia(query).matches);
  useEffect(() => {
    const mq = window.matchMedia(query);
    const handler = () => setMatch(mq.matches);
    mq.addEventListener('change', handler);
    return () => mq.removeEventListener('change', handler);
  }, [query]);
  return match;
}

export function useClock(): string {
  const fmt = () => new Date().toLocaleTimeString('de-DE', { hour: '2-digit', minute: '2-digit' });
  const [t, setT] = useState(fmt);
  useEffect(() => {
    const id = setInterval(() => setT(fmt()), 15000);
    return () => clearInterval(id);
  }, []);
  return t;
}

/** Launches native VLC / IINA on Windows & macOS Electron, or vlc-x-callback:// on iOS/mobile. */
export function openInExternalVlc(url: string, title = 'TiVi'): void {
  if (!url) return;
  const electronApi = (window as any).electronAPI;
  if (electronApi && typeof electronApi.openExternalPlayer === 'function') {
    electronApi.openExternalPlayer(url, title).catch(() => {});
    return;
  }
  window.location.href = `vlc-x-callback://x-callback-url/stream?url=${encodeURIComponent(url)}`;
}

/** Attaches HLS.js (Chrome/Electron) or native HLS (Safari/iOS) or plain MP4/MKV to a <video>. */
export function useHlsVideo(
  ref: RefObject<HTMLVideoElement>,
  url: string,
  reloadKey = 0,
  onError?: (msg: string | null) => void,
  startPosition = 0
): MutableRefObject<Hls | null> {
  const onErrorRef = useRef(onError);
  onErrorRef.current = onError;
  const startPosRef = useRef(startPosition);
  startPosRef.current = startPosition;
  const hlsRef = useRef<Hls | null>(null);

  useEffect(() => {
    const video = ref.current;
    if (!video || !url) return;
    onErrorRef.current?.(null);

    let hls: Hls | null = null;
    hlsRef.current = null;
    let recoveredNetwork = false;
    let recoveredMedia = false;
    let triedMp4Fallback = false;
    let appliedInitialSeek = false;
    const isHls = /\.m3u8($|\?)/i.test(url);
    const nonNativeExtMatch = url.match(/\.(mkv|avi|flv|wmv|ts)(\?.*)?$/i);

    const applyStartSeekIfNeeded = () => {
      if (appliedInitialSeek) return;
      const pos = startPosRef.current;
      if (pos > 0.02 && pos < 0.94 && Number.isFinite(video.duration) && video.duration > 5) {
        appliedInitialSeek = true;
        try {
          video.currentTime = video.duration * pos;
        } catch {
          // ignore
        }
      }
    };

    const handleNativeError = () => {
      const code = video.error?.code;
      // If .mkv/.avi/.flv/.ts fails natively, automatically try .mp4 once
      if (!triedMp4Fallback && !isHls && nonNativeExtMatch) {
        triedMp4Fallback = true;
        const mp4Url = url.replace(/\.(mkv|avi|flv|wmv|ts)(\?.*)?$/i, '.mp4$2');
        video.src = mp4Url;
        video.play().catch(() => {});
        return;
      }
      const extLabel = nonNativeExtMatch ? nonNativeExtMatch[1].toUpperCase() : '';
      if (code === 4) {
        onErrorRef.current?.(
          extLabel
            ? `Format .${extLabel} (z. B. AC3/DTS/HEVC) wird im integrierten Player nicht unterstützt – mit einem Klick in VLC öffnen.`
            : 'Stream-Format wird vom integrierten Player nicht unterstützt – bitte in VLC öffnen.'
        );
      } else if (code === 2) {
        onErrorRef.current?.('Netzwerkfehler beim Laden des Streams. Verbindung oder Server prüfen.');
      } else if (code === 3) {
        onErrorRef.current?.(
          extLabel
            ? `Video/Audio-Codec (.${extLabel}) nicht kompatibel – bitte in VLC öffnen.`
            : 'Video/Audio-Codec wird nicht unterstützt – bitte in VLC öffnen.'
        );
      } else {
        onErrorRef.current?.('Stream konnte nicht wiedergegeben werden');
      }
    };

    const handleCanPlay = () => {
      onErrorRef.current?.(null);
      applyStartSeekIfNeeded();
    };

    video.addEventListener('error', handleNativeError);
    video.addEventListener('loadedmetadata', applyStartSeekIfNeeded);
    video.addEventListener('playing', handleCanPlay);

    if (isHls && Hls.isSupported()) {
      hls = new Hls({ enableWorker: true });
      hlsRef.current = hls;
      hls.loadSource(url);
      hls.attachMedia(video);
      hls.on(Hls.Events.MANIFEST_PARSED, () => video.play().catch(() => {}));
      hls.on(Hls.Events.ERROR, (_ev, data) => {
        if (!data.fatal || !hls) return;
        if (data.type === Hls.ErrorTypes.NETWORK_ERROR && !recoveredNetwork) {
          recoveredNetwork = true;
          hls.startLoad();
        } else if (data.type === Hls.ErrorTypes.MEDIA_ERROR && !recoveredMedia) {
          recoveredMedia = true;
          hls.recoverMediaError();
        } else {
          onErrorRef.current?.('Stream nicht erreichbar oder Format nicht unterstützt');
          hls.destroy();
          hls = null;
          hlsRef.current = null;
        }
      });
    } else if (isHls && video.canPlayType('application/vnd.apple.mpegurl')) {
      video.src = url;
      video.play().catch(() => {});
    } else {
      video.src = url;
      video.play().catch(() => {});
    }

    return () => {
      video.removeEventListener('error', handleNativeError);
      video.removeEventListener('loadedmetadata', applyStartSeekIfNeeded);
      video.removeEventListener('playing', handleCanPlay);
      if (hls) hls.destroy();
      hlsRef.current = null;
      try {
        video.pause();
        video.removeAttribute('src');
        video.load();
      } catch {
        // Ignore cleanup errors
      }
    };
  }, [url, ref, reloadKey]);

  return hlsRef;
}
