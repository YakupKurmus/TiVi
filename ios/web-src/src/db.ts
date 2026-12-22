import { Channel, EpgProgram, VodItem } from './types';

const DB_NAME = 'tivi_cache_db';
const DB_VERSION = 1;
const STORE_NAME = 'kv';

export interface PlaylistCacheMeta {
  savedAt: number;
  playlistKey: string;
  channelCount: number;
  vodCount: number;
  epgCount: number;
}

export interface PlaylistCacheData {
  channels: Channel[];
  vod: VodItem[];
  epgByChannel: Record<string, EpgProgram[]>;
  meta: PlaylistCacheMeta;
}

let dbPromise: Promise<IDBDatabase | null> | null = null;

function openDb(): Promise<IDBDatabase | null> {
  if (typeof indexedDB === 'undefined') return Promise.resolve(null);
  if (dbPromise) return dbPromise;

  dbPromise = new Promise((resolve) => {
    try {
      const req = indexedDB.open(DB_NAME, DB_VERSION);
      req.onupgradeneeded = () => {
        const db = req.result;
        if (!db.objectStoreNames.contains(STORE_NAME)) {
          db.createObjectStore(STORE_NAME);
        }
      };
      req.onsuccess = () => resolve(req.result);
      req.onerror = () => resolve(null);
      req.onblocked = () => resolve(null);
    } catch {
      resolve(null);
    }
  });
  return dbPromise;
}

function idbPut<T>(db: IDBDatabase, key: string, value: T): Promise<void> {
  return new Promise((resolve, reject) => {
    const tx = db.transaction(STORE_NAME, 'readwrite');
    tx.objectStore(STORE_NAME).put(value, key);
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
  });
}

function idbGet<T>(db: IDBDatabase, key: string): Promise<T | undefined> {
  return new Promise((resolve, reject) => {
    const tx = db.transaction(STORE_NAME, 'readonly');
    const req = tx.objectStore(STORE_NAME).get(key);
    req.onsuccess = () => resolve(req.result as T | undefined);
    req.onerror = () => reject(req.error);
  });
}

function idbClear(db: IDBDatabase): Promise<void> {
  return new Promise((resolve, reject) => {
    const tx = db.transaction(STORE_NAME, 'readwrite');
    tx.objectStore(STORE_NAME).clear();
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
  });
}

export async function savePlaylistCache(data: {
  playlistKey: string;
  channels: Channel[];
  vod: VodItem[];
  epgByChannel: Record<string, EpgProgram[]>;
}): Promise<PlaylistCacheMeta | null> {
  const db = await openDb();
  if (!db) return null;

  const epgCount = Object.values(data.epgByChannel).reduce((acc, list) => acc + list.length, 0);
  const meta: PlaylistCacheMeta = {
    savedAt: Date.now(),
    playlistKey: data.playlistKey,
    channelCount: data.channels.length,
    vodCount: data.vod.length,
    epgCount
  };

  try {
    await Promise.all([
      idbPut(db, 'channels', data.channels),
      idbPut(db, 'vod', data.vod),
      idbPut(db, 'epgByChannel', data.epgByChannel),
      idbPut(db, 'meta', meta)
    ]);
    return meta;
  } catch {
    return null;
  }
}

export async function loadPlaylistCache(): Promise<PlaylistCacheData | null> {
  const db = await openDb();
  if (!db) return null;

  try {
    const [channels, vod, epgByChannel, meta] = await Promise.all([
      idbGet<Channel[]>(db, 'channels'),
      idbGet<VodItem[]>(db, 'vod'),
      idbGet<Record<string, EpgProgram[]>>(db, 'epgByChannel'),
      idbGet<PlaylistCacheMeta>(db, 'meta')
    ]);
    if (!meta || !Array.isArray(channels) || channels.length === 0) return null;
    return {
      channels,
      vod: Array.isArray(vod) ? vod : [],
      epgByChannel: epgByChannel && typeof epgByChannel === 'object' ? epgByChannel : {},
      meta
    };
  } catch {
    return null;
  }
}

export async function clearPlaylistCache(): Promise<void> {
  const db = await openDb();
  if (!db) return;
  try {
    await idbClear(db);
  } catch {
    // Ignore clear failures
  }
}

export async function savePlaylistCacheFor(
  playlistId: string,
  data: {
    playlistKey: string;
    channels: Channel[];
    vod: VodItem[];
    epgByChannel: Record<string, EpgProgram[]>;
  }
): Promise<PlaylistCacheMeta | null> {
  const db = await openDb();
  if (!db) return null;
  const prefix = `pl_${playlistId}_`;
  const epgCount = Object.values(data.epgByChannel).reduce((acc, list) => acc + list.length, 0);
  const meta: PlaylistCacheMeta = {
    savedAt: Date.now(),
    playlistKey: data.playlistKey,
    channelCount: data.channels.length,
    vodCount: data.vod.length,
    epgCount
  };
  try {
    await Promise.all([
      idbPut(db, `${prefix}channels`, data.channels),
      idbPut(db, `${prefix}vod`, data.vod),
      idbPut(db, `${prefix}epgByChannel`, data.epgByChannel),
      idbPut(db, `${prefix}meta`, meta)
    ]);
    return meta;
  } catch {
    return null;
  }
}

export async function loadPlaylistCacheFor(playlistId: string): Promise<PlaylistCacheData | null> {
  const db = await openDb();
  if (!db) return null;
  const prefix = `pl_${playlistId}_`;
  try {
    const [channels, vod, epgByChannel, meta] = await Promise.all([
      idbGet<Channel[]>(db, `${prefix}channels`),
      idbGet<VodItem[]>(db, `${prefix}vod`),
      idbGet<Record<string, EpgProgram[]>>(db, `${prefix}epgByChannel`),
      idbGet<PlaylistCacheMeta>(db, `${prefix}meta`)
    ]);
    if (!meta || !Array.isArray(channels) || channels.length === 0) return null;
    return {
      channels,
      vod: Array.isArray(vod) ? vod : [],
      epgByChannel: epgByChannel && typeof epgByChannel === 'object' ? epgByChannel : {},
      meta
    };
  } catch {
    return null;
  }
}

export async function deletePlaylistCacheFor(playlistId: string): Promise<void> {
  const db = await openDb();
  if (!db) return;
  const prefix = `pl_${playlistId}_`;
  try {
    const tx = db.transaction(STORE_NAME, 'readwrite');
    const store = tx.objectStore(STORE_NAME);
    store.delete(`${prefix}channels`);
    store.delete(`${prefix}vod`);
    store.delete(`${prefix}epgByChannel`);
    store.delete(`${prefix}meta`);
  } catch {
    // Ignore
  }
}

export async function getStorageEstimate(): Promise<{ usedMB: number; quotaMB: number } | null> {
  try {
    if (navigator.storage?.estimate) {
      const est = await navigator.storage.estimate();
      return {
        usedMB: Math.round(((est.usage || 0) / (1024 * 1024)) * 10) / 10,
        quotaMB: Math.round((est.quota || 0) / (1024 * 1024))
      };
    }
  } catch {
    // Ignore
  }
  return null;
}

export interface LogoIndexCache {
  savedAt: number;
  byId: Record<string, string>;
  byName: Record<string, string>;
}

const LOGO_INDEX_KEY = 'iptv_org_logo_index_v1';

export async function saveLogoIndexCache(index: LogoIndexCache): Promise<void> {
  const db = await openDb();
  if (!db) return;
  try {
    await idbPut(db, LOGO_INDEX_KEY, index);
  } catch {
    // Ignore cache write errors
  }
}

export async function loadLogoIndexCache(): Promise<LogoIndexCache | null> {
  const db = await openDb();
  if (!db) return null;
  try {
    const cached = await idbGet<LogoIndexCache>(db, LOGO_INDEX_KEY);
    if (!cached || typeof cached.savedAt !== 'number' || !cached.byId || !cached.byName) {
      return null;
    }
    return cached;
  } catch {
    return null;
  }
}

