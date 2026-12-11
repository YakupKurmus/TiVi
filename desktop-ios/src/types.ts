export type AppTab = 'live' | 'movies' | 'series' | 'search' | 'settings';
export type PlaylistType = 'demo' | 'm3u' | 'xtream';
export type RemoteContext = 'Player' | 'TV-Guide' | 'Allgemein';

export interface Channel {
  id: string;
  number: number;
  name: string;
  group: string;
  streamUrl: string;
  logoUrl?: string;
  tvgId?: string;
  badge: string;
  show?: string;
  timeRange?: string;
  nextShow?: string;
  nextTime?: string;
  progress?: number;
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
  posterUrl?: string;
  streamUrl?: string;
  gradient: string;
  episodes?: Episode[];
}

export interface PlaylistConfig {
  type: PlaylistType;
  m3uUrl: string;
  epgUrl: string;
  xtreamHost: string;
  xtreamUser: string;
  xtreamPass: string;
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
    { badge: '◀', button: 'Links', action: 'Vorheriger Sender' },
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
