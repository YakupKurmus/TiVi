import { RefObject, useEffect, useRef, useState } from 'react';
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

/** Attaches HLS.js (Chrome/Electron) or native HLS (Safari/iOS) or plain MP4 to a <video>. */
export function useHlsVideo(
  ref: RefObject<HTMLVideoElement>,
  url: string,
  reloadKey = 0,
  onError?: (msg: string | null) => void
) {
  const onErrorRef = useRef(onError);
  onErrorRef.current = onError;

  useEffect(() => {
    const video = ref.current;
    if (!video || !url) return;
    onErrorRef.current?.(null);

    let hls: Hls | null = null;
    let recoveredNetwork = false;
    let recoveredMedia = false;
    const isHls = /\.m3u8($|\?)/i.test(url);

    const handleNativeError = () => {
      onErrorRef.current?.('Stream konnte nicht wiedergegeben werden');
    };
    const handleCanPlay = () => {
      onErrorRef.current?.(null);
    };

    video.addEventListener('error', handleNativeError);
    video.addEventListener('playing', handleCanPlay);

    if (isHls && video.canPlayType('application/vnd.apple.mpegurl')) {
      video.src = url;
      video.play().catch(() => {});
    } else if (isHls && Hls.isSupported()) {
      hls = new Hls({ enableWorker: true });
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
        }
      });
    } else {
      video.src = url;
      video.play().catch(() => {});
    }

    return () => {
      video.removeEventListener('error', handleNativeError);
      video.removeEventListener('playing', handleCanPlay);
      if (hls) hls.destroy();
      try {
        video.pause();
        video.removeAttribute('src');
        video.load();
      } catch {
        // Ignore cleanup errors
      }
    };
  }, [url, ref, reloadKey]);
}

