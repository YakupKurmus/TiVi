import { RefObject, useEffect, useState } from 'react';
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
  return /TiViAndroidTV\//.test(navigator.userAgent) ? false : match;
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
export function useHlsVideo(ref: RefObject<HTMLVideoElement | null>, url: string) {
  useEffect(() => {
    const video = ref.current;
    if (!video || !url) return;
    let hls: Hls | null = null;
    const isHls = /\.m3u8($|\?)/i.test(url);
    if (isHls && video.canPlayType('application/vnd.apple.mpegurl')) {
      video.src = url;
      video.play().catch(() => {});
    } else if (isHls && Hls.isSupported()) {
      hls = new Hls({ enableWorker: true });
      hls.loadSource(url);
      hls.attachMedia(video);
      hls.on(Hls.Events.MANIFEST_PARSED, () => video.play().catch(() => {}));
    } else {
      video.src = url;
      video.play().catch(() => {});
    }
    return () => {
      if (hls) hls.destroy();
    };
  }, [url, ref]);
}
