import type { Channel, EpgProgram, PlaylistConfig, VodItem } from './types';

export interface PlaylistSnapshot {
  channels: Channel[];
  vod: VodItem[];
  epg: Record<string, EpgProgram[]>;
  savedAt: number;
}
const values = new Map<string, string>();
const snapshots = new Map<string, PlaylistSnapshot>();
let db: IDBDatabase | undefined;
let pending = Promise.resolve();
export function playlistKey(cfg: PlaylistConfig): string {
  return JSON.stringify([cfg.type, cfg.m3uUrl.trim(), cfg.xtreamHost.trim(), cfg.xtreamUser, cfg.xtreamPass, cfg.xtreamFormat, cfg.epgUrl.trim(), cfg.loadEpg !== false]);
}
function write(store: string, key: string, value: unknown, remove = false): Promise<void> {
  return new Promise((resolve, reject) => {
    if (!db) { reject(new Error('Gerätespeicher nicht verfügbar')); return; }
    const tx = db.transaction(store, 'readwrite');
    if (remove) tx.objectStore(store).delete(key);
    else tx.objectStore(store).put(value, key);
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
    tx.onabort = () => reject(tx.error);
  });
}
function queue(job: () => Promise<void>) {
  pending = pending.then(job).catch(() => {
    window.dispatchEvent(new Event('tivi-storage-error'));
  });
}
export async function initializeStorage(): Promise<void> {
  db = await new Promise<IDBDatabase>((resolve, reject) => {
    const request = indexedDB.open('tivi-device', 1);
    request.onupgradeneeded = () => {
      request.result.createObjectStore('preferences');
      request.result.createObjectStore('playlists');
    };
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error);
    request.onblocked = () => reject(new Error('Gerätespeicher blockiert'));
  });
  for (const [name, target] of [['preferences', values], ['playlists', snapshots]] as const) {
    await new Promise<void>((resolve, reject) => {
      const tx = db!.transaction(name);
      const request = tx.objectStore(name).openCursor();
      request.onsuccess = () => {
        const cursor = request.result;
        if (cursor) {
          // Both stores have a fixed value type established by this module.
          (target as Map<string, unknown>).set(String(cursor.key), cursor.value);
          cursor.continue();
        }
      };
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
  }
  // Remove legacy values only after their durable IndexedDB transaction succeeds.
  for (const key of ['tivi_settings', 'tivi_design', 'tivi_playlist', 'tivi_remote', 'tivi_favs', 'tivi_last_channel']) {
    let legacy: string | null = null;
    try { legacy = localStorage.getItem(key); } catch { continue; }
    if (legacy !== null) {
      if (!values.has(key)) { await write('preferences', key, legacy); values.set(key, legacy); }
      try { localStorage.removeItem(key); } catch { /* IndexedDB value is already safe. */ }
    }
  }
}
export const deviceStorage = {
  getItem: (key: string) => values.get(key) ?? null,
  setItem(key: string, value: string) {
    if (values.get(key) === value) return;
    values.set(key, value);
    queue(() => write('preferences', key, value));
  },
  removeItem(key: string) {
    values.delete(key);
    queue(() => write('preferences', key, null, true));
  },
};
export const flushStorage = () => pending;
export function cachedPlaylist(cfg: PlaylistConfig): PlaylistSnapshot | undefined {
  return cfg.type === 'demo' ? undefined : snapshots.get(playlistKey(cfg));
}
export async function savePlaylist(cfg: PlaylistConfig, snapshot: PlaylistSnapshot) {
  const key = playlistKey(cfg);
  await write('playlists', key, snapshot);
  snapshots.set(key, snapshot);
}
export async function clearPlaylists() {
  if (!db) return;
  await new Promise<void>((resolve, reject) => {
    const tx = db!.transaction('playlists', 'readwrite');
    tx.objectStore('playlists').clear();
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
  });
  snapshots.clear();
}
export function initialSnapshot(): PlaylistSnapshot | undefined {
  try {
    const raw = deviceStorage.getItem('tivi_playlist');
    return raw ? cachedPlaylist(JSON.parse(raw)) : undefined;
  } catch { return undefined; }
}
