import React from 'react';
import ReactDOM from 'react-dom/client';
import Root from './Root';
import './index.css';

// Mark macOS Electron windows so traffic-light inset & drag strip apply only there
if (/Electron/i.test(navigator.userAgent) && (/Mac/i.test(navigator.platform) || /Mac/i.test(navigator.userAgent))) {
  document.documentElement.classList.add('is-mac-electron');
}

// Register Service Worker only on HTTP(S) origins (skip file:// in Electron & tivi:// on iOS)
if ('serviceWorker' in navigator && /^https?:$/i.test(window.location.protocol)) {
  window.addEventListener('load', () => {
    navigator.serviceWorker.register('./sw.js').catch(() => {});
  });
}

class ErrorBoundary extends React.Component<
  { children: React.ReactNode },
  { hasError: boolean; message: string }
> {
  constructor(props: { children: React.ReactNode }) {
    super(props);
    this.state = { hasError: false, message: '' };
  }

  static getDerivedStateFromError(error: Error) {
    return { hasError: true, message: error?.message || 'Unerwarteter Fehler' };
  }

  componentDidCatch(error: Error) {
    console.error('[TiVi ErrorBoundary]', error);
  }

  render() {
    if (this.state.hasError) {
      return (
        <div className="h-full w-full flex items-center justify-center p-6 bg-[#0a0a0d] text-white">
          <div className="glass-strong rounded-3xl p-6 max-w-md w-full space-y-4 text-center">
            <h1 className="text-xl font-bold">TiVi konnte Ansicht nicht laden</h1>
            <p className="text-xs text-white/70 break-words">{this.state.message}</p>
            <div className="flex flex-wrap justify-center gap-2.5 pt-1">
              <button
                onClick={() => window.location.reload()}
                className="px-4 py-2 rounded-full bg-white text-black text-xs font-semibold cursor-pointer"
              >
                App neu laden
              </button>
              <button
                onClick={() => {
                  ['tivi_settings', 'tivi_design', 'tivi_playlist', 'tivi_remote', 'tivi_favs', 'tivi_watchlist', 'tivi_last_channel'].forEach(
                    (k) => {
                      try {
                        localStorage.removeItem(k);
                      } catch {}
                    }
                  );
                  window.location.reload();
                }}
                className="px-4 py-2 rounded-full bg-white/15 hover:bg-white/25 text-xs font-semibold cursor-pointer"
              >
                Zurücksetzen &amp; neu laden
              </button>
            </div>
          </div>
        </div>
      );
    }
    return this.props.children;
  }
}

ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <ErrorBoundary>
      <Root />
    </ErrorBoundary>
  </React.StrictMode>
);

