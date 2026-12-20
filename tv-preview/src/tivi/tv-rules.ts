import type { Channel, EpgProgram } from './types';
export function filterChannels(channels: Channel[], group: string, favorites: Set<string>, query = ''): Channel[] {
  const text = query.trim().toLocaleLowerCase('de');
  return channels.filter(c => (group === 'Favoriten' ? favorites.has(c.id) : ['Alle', 'Alle Kanäle', 'Alle Sender'].includes(group) || c.group === group)
    && (!text || `${c.name} ${c.number}`.toLocaleLowerCase('de').includes(text)));
}
export function startupChannel(channels: Channel[], lastId: string | null, enabled: boolean): Channel | undefined {
  return enabled ? channels.find(c => c.id === lastId) : undefined;
}
export function programInfo(programs: EpgProgram[], now: number) {
  const current = programs.find(p => p.startMs <= now && p.endMs > now);
  const next = programs.filter(p => p.startMs > now).sort((a,b) => a.startMs - b.startMs)[0];
  return { current, next, progress: current ? Math.max(0, Math.min(100, (now - current.startMs) / (current.endMs - current.startMs) * 100)) : 0,
    remaining: current ? Math.ceil((current.endMs - now) / 60000) : 0 };
}
