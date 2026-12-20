import { Channel, EpgProgram, VodItem } from './types';

const STREAM_BIG_BUCK = 'https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8';
const STREAM_SINTEL = 'https://bitdash-a.akamaihd.net/content/sintel/hls/playlist.m3u8';
const STREAM_TEARS = 'https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4';
const STREAM_ELEPHANT = 'https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4';

export const DEMO_CHANNELS: Channel[] = [
  { id: 'ard', catchupDays: 7, number: 1, name: 'ARD HD', group: 'Deutschland', streamUrl: STREAM_BIG_BUCK, badge: 'HD', show: 'Sportschau Live', timeRange: '20:15 – 22:00', nextShow: 'Tagesthemen', nextTime: '22:00 – 22:30', progress: 0.42 },
  { id: 'zdf', catchupDays: 7, number: 2, name: 'ZDF HD', group: 'Deutschland', streamUrl: STREAM_SINTEL, badge: 'HD', show: 'Der Bergdoktor', timeRange: '20:15 – 21:45', nextShow: 'heute journal', nextTime: '21:45 – 22:15', progress: 0.56 },
  { id: 'rtl', catchupDays: 7, number: 3, name: 'RTL HD', group: 'Deutschland', streamUrl: STREAM_BIG_BUCK, badge: 'HD', show: 'Wer wird Millionär?', timeRange: '20:15 – 22:15', nextShow: 'RTL Direkt', nextTime: '22:15 – 22:35', progress: 0.34 },
  { id: 'pro7', number: 4, name: 'ProSieben HD', group: 'Deutschland', streamUrl: STREAM_SINTEL, badge: 'HD', show: 'The Voice of Germany', timeRange: '20:15 – 22:45', nextShow: 'Galileo Spezial', nextTime: '22:45 – 23:30', progress: 0.28 },
  { id: 'sat1', number: 5, name: 'Sat.1 HD', group: 'Deutschland', streamUrl: STREAM_TEARS, badge: 'HD', show: 'Navy CIS', timeRange: '20:15 – 21:15', nextShow: 'Navy CIS: L.A.', nextTime: '21:15 – 22:15', progress: 0.65 },
  { id: 'vox', number: 6, name: 'VOX HD', group: 'Deutschland', streamUrl: STREAM_ELEPHANT, badge: 'HD', show: 'Das perfekte Dinner', timeRange: '19:00 – 20:15', nextShow: 'Prominent!', nextTime: '20:15 – 21:00', progress: 0.80 },
  { id: 'sport1', catchupDays: 7, number: 7, name: 'Sport Live 4K', group: 'Sport', streamUrl: STREAM_BIG_BUCK, badge: '4K', show: 'Fußball Live: Topspiel', timeRange: '20:30 – 22:30', nextShow: 'Analyse & Highlights', nextTime: '22:30 – 23:15', progress: 0.22 },
  { id: 'kino1', number: 8, name: 'Kino Premiere', group: 'Kino', streamUrl: STREAM_TEARS, badge: '4K', show: 'Der Horizont', timeRange: '20:00 – 22:10', nextShow: 'Die Schatten', nextTime: '22:10 – 00:15', progress: 0.48 },
  { id: 'doku1', number: 9, name: 'Welt Doku HD', group: 'Doku', streamUrl: STREAM_SINTEL, badge: 'HD', show: 'Geheimnisse der Tiefsee', timeRange: '20:15 – 21:15', nextShow: 'Unser Planet 4K', nextTime: '21:15 – 22:10', progress: 0.51 },
  { id: 'kids1', number: 10, name: 'Junior TV', group: 'Kinder', streamUrl: STREAM_BIG_BUCK, badge: 'HD', show: 'Abenteuerwald', timeRange: '20:00 – 20:45', nextShow: 'Kleine Entdecker', nextTime: '20:45 – 21:15', progress: 0.72 }
];

export const DEMO_VOD: VodItem[] = [
  { id: 'm1', title: 'Der Horizont', type: 'movie', genre: 'Sci-Fi', year: '2025', rating: '8.4', quality: '4K HDR', durationOrSeasons: '128 Min.', synopsis: 'Eine Crew bricht an den Rand des Sonnensystems auf und entdeckt ein Signal, das alles verändert.', streamUrl: STREAM_SINTEL, gradient: 'from-slate-600/60 to-zinc-950' },
  { id: 'm2', title: 'Die Schatten', type: 'movie', genre: 'Thriller', year: '2024', rating: '8.5', quality: '4K UHD', durationOrSeasons: '124 Min.', synopsis: 'In einer verregneten Großstadt deckt ein Ermittler ein Netzwerk aus falschen Identitäten auf.', streamUrl: STREAM_TEARS, gradient: 'from-amber-900/55 to-zinc-950' },
  { id: 'm3', title: 'Zeitreise', type: 'movie', genre: 'Sci-Fi', year: '2024', rating: '7.5', quality: '4K', durationOrSeasons: '112 Min.', synopsis: 'Ein Physiker baut eine Brücke zwischen Jahrzehnten – und zahlt dafür einen hohen Preis.', streamUrl: STREAM_BIG_BUCK, gradient: 'from-indigo-900/55 to-zinc-950' },
  { id: 'm4', title: 'Gegenwind', type: 'movie', genre: 'Action', year: '2025', rating: '7.9', quality: 'HD', durationOrSeasons: '108 Min.', synopsis: 'Ein ehemaliger Pilot wird in eine spektakuläre Rettungsmission über den Alpen verwickelt.', streamUrl: STREAM_ELEPHANT, gradient: 'from-cyan-900/50 to-zinc-950' },
  { id: 'm5', title: 'Das Echo', type: 'movie', genre: 'Drama', year: '2024', rating: '8.1', quality: '4K', durationOrSeasons: '118 Min.', synopsis: 'Nach zehn Jahren begegnen sich zwei Menschen erneut und merken, dass nichts vergessen ist.', streamUrl: STREAM_SINTEL, gradient: 'from-stone-700/60 to-zinc-950' },
  {
    id: 's1', title: 'Nachtschicht Europa', type: 'series', genre: 'Thriller', year: '2025', rating: '8.7', quality: '4K HDR', durationOrSeasons: '2 Staffeln',
    synopsis: 'Ein flächendeckender Blackout stürzt den Kontinent ins Chaos. Eine Spezialeinheit jagt im Dunkeln eine unsichtbare Bedrohung.',
    gradient: 'from-slate-700/65 to-zinc-950',
    episodes: [
      { id: 's1e1', season: 1, number: 1, title: 'Der Ausfall', duration: '48 Min.', streamUrl: STREAM_BIG_BUCK, progress: 1 },
      { id: 's1e2', season: 1, number: 2, title: 'Signale', duration: '51 Min.', streamUrl: STREAM_SINTEL, progress: 1 },
      { id: 's1e3', season: 1, number: 3, title: 'Grenzgebiet', duration: '46 Min.', streamUrl: STREAM_TEARS, progress: 0.45 },
      { id: 's1e4', season: 1, number: 4, title: 'Schattennetz', duration: '49 Min.', streamUrl: STREAM_ELEPHANT, progress: 0 }
    ]
  },
  {
    id: 's2', title: 'Nordlichter', type: 'series', genre: 'Drama', year: '2024', rating: '8.3', quality: '4K', durationOrSeasons: '1 Staffel',
    synopsis: 'Eine Küstenstadt in Norwegen steht vor einem Rätsel, als das Polarlicht wochenlang nicht verschwindet.',
    gradient: 'from-teal-900/60 to-zinc-950',
    episodes: [
      { id: 's2e1', season: 1, number: 1, title: 'Himmel aus Glas', duration: '44 Min.', streamUrl: STREAM_SINTEL, progress: 0.6 },
      { id: 's2e2', season: 1, number: 2, title: 'Eisgrenze', duration: '47 Min.', streamUrl: STREAM_BIG_BUCK, progress: 0 }
    ]
  },
  {
    id: 's3', title: 'Unser Planet 4K', type: 'series', genre: 'Doku', year: '2025', rating: '9.1', quality: '4K HDR', durationOrSeasons: '1 Staffel',
    synopsis: 'Atemberaubende Naturaufnahmen aus den entlegensten Regionen der Erde in höchster Bildqualität.',
    gradient: 'from-emerald-900/55 to-zinc-950',
    episodes: [
      { id: 's3e1', season: 1, number: 1, title: 'Tiefsee', duration: '52 Min.', streamUrl: STREAM_BIG_BUCK, progress: 0.25 },
      { id: 's3e2', season: 1, number: 2, title: 'Hochgebirge', duration: '50 Min.', streamUrl: STREAM_SINTEL, progress: 0 }
    ]
  }
];

const DEMO_TITLES = ['Morgenmagazin', 'Nachrichten', 'Die Reportage', 'Quiz am Abend', 'Spielfilm', 'Talk um zehn', 'Sport aktuell', 'Naturwunder', 'Krimi-Zeit', 'Wetter & Verkehr'];
/** Demo programme guide from three days back to tomorrow, so archive and history screens have content. */
export function demoEpg(now = Date.now()): Record<string, EpgProgram[]> {
  const day = new Date(now); day.setHours(0, 0, 0, 0);
  const epg: Record<string, EpgProgram[]> = {};
  DEMO_CHANNELS.forEach((ch, c) => {
    const list: EpgProgram[] = [];
    for (let t = day.getTime() - 3 * 86_400_000, i = 0; t < day.getTime() + 2 * 86_400_000; i++) {
      const length = (60 + ((i + c) % 3) * 30) * 60_000;
      const live = t <= now && t + length > now;
      list.push({ id: `${ch.id}_${t}`, channelKey: ch.name.toLowerCase(), title: live && ch.show ? ch.show : DEMO_TITLES[(i + c * 3) % DEMO_TITLES.length] ?? 'Sendung',
        description: `Demo-Sendung auf ${ch.name}.`, startMs: t, endMs: t + length });
      t += length;
    }
    epg[ch.name.toLowerCase()] = list;
  });
  return epg;
}
