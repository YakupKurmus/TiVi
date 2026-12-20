import React, { useEffect, useState } from 'react';
import { initializeStorage } from './storage';
import App from './App';
import MobileApp from './MobileApp';
import { useIsMobile } from './hooks';

function DeviceApp() {
  return useIsMobile() ? <MobileApp /> : <App />;
}
export default function Root() {
  const [ready, setReady] = useState(false);
  const [error, setError] = useState(false);
  useEffect(() => {
    const failed = () => setError(true);
    window.addEventListener('tivi-storage-error', failed);
    initializeStorage().catch(failed).finally(() => setReady(true));
    return () => window.removeEventListener('tivi-storage-error', failed);
  }, []);
  return <>{ready ? <DeviceApp /> : <div className="safe-pad" role="status">TiVi lädt deinen Gerätespeicher…</div>}
    {error && <div role="alert" className="fixed bottom-4 left-4 right-4 z-[100] glass-strong rounded-xl p-4">Gerätespeicher nicht verfügbar. Änderungen werden möglicherweise nicht gespeichert.</div>}</>;
}
