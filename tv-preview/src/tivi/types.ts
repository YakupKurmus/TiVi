export type AppTab = 'live' | 'movies' | 'series' | 'search' | 'settings';
export type PlaylistType = 'demo' | 'm3u' | 'xtream';
export type RemoteContext = 'Player' | 'TV-Guide' | 'Allgemein';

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
  description?: string | undefined;
  startMs: number;
  endMs: number;
}

export interface Channel {
  id: string;
  number: number;
  name: string;
  group: string;
  streamUrl: string;
  logoUrl?: string | undefined;
  tvgId?: string | undefined;
  badge: string;
  show?: string | undefined;
  timeRange?: string | undefined;
  nextShow?: string | undefined;
  nextTime?: string | undefined;
  progress?: number | undefined;
  /** Days of archive the provider keeps for this channel; 0 or missing means live only. */
  catchupDays?: number | undefined;
  catchupSource?: string | undefined;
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
  posterUrl?: string | undefined;
  streamUrl?: string | undefined;
  gradient: string;
  episodes?: Episode[] | undefined;
}

export interface PlaylistConfig {
  type: PlaylistType;
  name?: string | undefined;
  m3uUrl: string;
  epgUrl: string;
  xtreamHost: string;
  xtreamUser: string;
  xtreamPass: string;
  xtreamFormat?: 'm3u8' | 'ts' | undefined;
  autoSyncOnStart?: boolean | undefined;
  loadEpg?: boolean | undefined;
  lastSyncedAt?: number | undefined;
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
    { badge: '◀', button: 'Links (1× Sender+EPG, 2× Gruppen)', action: 'Senderliste öffnen' },
    { badge: '▶', button: 'Rechts', action: 'Info-Leiste anzeigen' },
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
