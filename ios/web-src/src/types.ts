export type AppTab = 'home' | 'live' | 'movies' | 'series' | 'search' | 'settings';
export type PlaylistType = 'demo' | 'm3u' | 'xtream';
export type RemoteContext = 'Player' | 'TV-Guide' | 'Allgemein';

export interface WatchHistoryEntry {
  id: string;
  kind: 'movie' | 'series' | 'channel';
  title: string;
  subtitle?: string;
  genre?: string;
  progress: number; // 0..1
  watchedAt: number;
  episodeId?: string;
  episodeLabel?: string;
}

export type EpgDesignMode = 'playlist_epg' | 'epg_groups' | 'epg_groups_settings' | 'apple_glass';
export type PlayerOverlayDesign = 'tivimate_split' | 'apple_compact';
export type ColorThemeId = 'tivimate_midnight' | 'apple_obsidian' | 'oled_pure' | 'nordic_slate' | 'cinema_gold';

export interface DesignConfig {
  epgDesign: EpgDesignMode;
  playerOverlay: PlayerOverlayDesign;
  colorTheme: ColorThemeId;
}

export const DEFAULT_DESIGN: DesignConfig = {
  epgDesign: 'epg_groups',
  playerOverlay: 'tivimate_split',
  colorTheme: 'tivimate_midnight'
};

export interface EpgProgram {
  id: string;
  channelKey: string;
  title: string;
  description?: string;
  startMs: number;
  endMs: number;
}

export interface Channel {
  id: string;
  number: number;
  name: string;
  group: string;
  streamUrl: string;
  logoUrl?: string;
  providerLogoUrl?: string;
  tvgId?: string;
  badge: string;
  show?: string;
  timeRange?: string;
  nextShow?: string;
  nextTime?: string;
  progress?: number;
  tvArchive?: boolean;
  tvArchiveDuration?: number;
}

export interface Episode {
  id: string;
  season: number;
  number: number;
  title: string;
  duration: string;
  streamUrl: string;
  progress: number;
}

export interface CastMember {
  name: string;
  character?: string;
  profileUrl?: string;
}

export interface TrailerVideo {
  title: string;
  kind: string;
  url: string;
  thumb?: string;
}

export interface VodItem {
  id: string;
  title: string;
  type: 'movie' | 'series';
  genre: string;
  year: string;
  rating: string;
  quality: string;
  durationOrSeasons: string;
  synopsis: string;
  posterUrl?: string;
  backdropUrl?: string;
  trailerUrl?: string;
  cast?: string;
  director?: string;
  tmdbId?: string;
  castMembers?: CastMember[];
  trailers?: TrailerVideo[];
  streamUrl?: string;
  gradient: string;
  episodes?: Episode[];
}

export interface OfflineDownloadItem {
  id: string;
  title: string;
  posterUrl: string;
  type: 'movie' | 'series';
  genre: string;
  subtitle: string;
  fileName: string;
  localUrl: string;
  status: 'downloading' | 'completed' | 'failed';
  progress: number;
  bytesWritten: number;
  totalBytes: number;
  error?: string;
}

export interface PlaylistConfig {
  id?: string;
  type: PlaylistType;
  name?: string;
  m3uUrl: string;
  epgUrl: string;
  xtreamHost: string;
  xtreamUser: string;
  xtreamPass: string;
  xtreamFormat?: 'm3u8' | 'ts';
  autoSyncOnStart?: boolean;
  loadEpg?: boolean;
  lastSyncedAt?: number;
}

export interface RemoteBinding {
  badge: string;
  button: string;
  action: string;
}

export const REMOTE_ACTIONS = [
  'Senderliste öffnen',
  'Schnellmenü öffnen',
  'Sender wechseln',
  'Vorheriger Sender',
  'Info-Leiste anzeigen',
  'TV-Guide öffnen',
  'Einstellungen öffnen',
  'Zu Favoriten',
  'Bild-in-Bild'
];

export const DEFAULT_REMOTE_BINDINGS: Record<RemoteContext, RemoteBinding[]> = {
  Player: [
    { badge: 'Enter', button: 'OK / Enter', action: 'Senderliste öffnen' },
    { badge: 'Space', button: 'OK (lang) / Leertaste', action: 'Schnellmenü öffnen' },
    { badge: '▲▼', button: 'Hoch / Runter', action: 'Sender wechseln' },
    { badge: '◀', button: 'Links (1× Ohne EPG, 2× Gruppen)', action: 'Senderliste öffnen' },
    { badge: '▶', button: 'Rechts (Senderinfo)', action: 'Info-Leiste anzeigen' },
    { badge: 'Esc', button: 'Zurück / Esc', action: 'TV-Guide öffnen' },
    { badge: 'M', button: 'Menü / M', action: 'Einstellungen öffnen' },
    { badge: 'F', button: 'Favoriten / F', action: 'Zu Favoriten' }
  ],
  'TV-Guide': [
    { badge: 'Enter', button: 'OK / Enter', action: 'Sender wechseln' },
    { badge: '▲▼', button: 'Hoch / Runter', action: 'Sender wechseln' },
    { badge: '◀', button: 'Links', action: 'Senderliste öffnen' },
    { badge: '▶', button: 'Rechts', action: 'Info-Leiste anzeigen' },
    { badge: 'Esc', button: 'Zurück / Esc', action: 'Einstellungen öffnen' }
  ],
  Allgemein: [
    { badge: 'Enter', button: 'OK / Enter', action: 'Senderliste öffnen' },
    { badge: 'M', button: 'Menü / M', action: 'Einstellungen öffnen' },
    { badge: 'P', button: 'PiP / P', action: 'Bild-in-Bild' }
  ]
};
