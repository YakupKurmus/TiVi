import { normalizeTitleForMatch } from './parsers';
import { CastMember, TrailerVideo, VodItem } from './types';

const TMDB_BASE = 'https://api.themoviedb.org/3';
const TMDB_IMG_BACKDROP = 'https://image.tmdb.org/t/p/w1280';
const TMDB_IMG_PROFILE = 'https://image.tmdb.org/t/p/w185';
const TMDB_KEY_STORAGE = 'tivi_tmdb_api_key_v1';

export function loadTmdbApiKey(): string {
  try {
    return (localStorage.getItem(TMDB_KEY_STORAGE) || '').trim();
  } catch {
    return '';
  }
}

export function saveTmdbApiKey(key: string) {
  try {
    const cleaned = key.trim();
    if (cleaned) localStorage.setItem(TMDB_KEY_STORAGE, cleaned);
    else localStorage.removeItem(TMDB_KEY_STORAGE);
  } catch {
    // Ignore storage error
  }
}

export interface TmdbEnrichment {
  backdropUrl?: string;
  synopsis?: string;
  rating?: string;
  castMembers?: CastMember[];
  trailers?: TrailerVideo[];
  tmdbId?: string;
}

const memCache = new Map<string, TmdbEnrichment>();

export async function fetchTmdbEnrichment(item: VodItem, apiKey: string): Promise<TmdbEnrichment | null> {
  const key = apiKey.trim();
  if (!key) return null;

  const cacheKey = `${item.type}:${item.tmdbId || normalizeTitleForMatch(item.title)}:${item.year}`;
  const cached = memCache.get(cacheKey);
  if (cached) return cached;

  const mediaType = item.type === 'series' ? 'tv' : 'movie';
  let tmdbId = item.tmdbId;

  const authHeaders: Record<string, string> = {};
  const isBearer = key.length > 45 || key.includes('.');
  const qp = (extra = '') => {
    const base = isBearer ? '' : `api_key=${encodeURIComponent(key)}`;
    return [base, extra].filter(Boolean).join('&');
  };
  if (isBearer) {
    authHeaders['Authorization'] = `Bearer ${key}`;
  }

  try {
    if (!tmdbId) {
      const cleanQuery = normalizeTitleForMatch(item.title);
      if (!cleanQuery) return null;
      const yearParam = item.year && /^\d{4}$/.test(item.year)
        ? `&${mediaType === 'movie' ? 'year' : 'first_air_date_year'}=${item.year}`
        : '';
      const searchRes = await fetch(
        `${TMDB_BASE}/search/${mediaType}?${qp(`query=${encodeURIComponent(cleanQuery)}&language=de-DE${yearParam}`)}`,
        { headers: authHeaders }
      );
      if (!searchRes.ok) return null;
      const searchJson = await searchRes.json();
      const first = searchJson?.results?.[0];
      if (!first?.id) return null;
      tmdbId = String(first.id);
    }

    const detailRes = await fetch(
      `${TMDB_BASE}/${mediaType}/${encodeURIComponent(tmdbId)}?${qp('append_to_response=credits,videos&language=de-DE&include_video_language=de,en,null')}`,
      { headers: authHeaders }
    );
    if (!detailRes.ok) return null;
    const d = await detailRes.json();

    const castArr: CastMember[] = Array.isArray(d?.credits?.cast)
      ? d.credits.cast.slice(0, 18).map((c: any) => ({
          name: String(c.name || ''),
          character: typeof c.character === 'string' ? c.character : undefined,
          profileUrl: c.profile_path ? `${TMDB_IMG_PROFILE}${c.profile_path}` : undefined
        })).filter((c: CastMember) => Boolean(c.name))
      : [];

    const videosRaw: any[] = Array.isArray(d?.videos?.results) ? d.videos.results : [];
    const trailers: TrailerVideo[] = videosRaw
      .filter((v) => v?.site === 'YouTube' && v?.key && ['Trailer', 'Teaser', 'Clip'].includes(v.type))
      .slice(0, 10)
      .map((v) => ({
        title: String(v.name || 'Trailer'),
        kind: String(v.type || 'Trailer'),
        url: `https://www.youtube.com/watch?v=${encodeURIComponent(v.key)}`,
        thumb: `https://i.ytimg.com/vi/${encodeURIComponent(v.key)}/hqdefault.jpg`
      }));

    const result: TmdbEnrichment = {
      tmdbId,
      backdropUrl: d.backdrop_path ? `${TMDB_IMG_BACKDROP}${d.backdrop_path}` : undefined,
      synopsis: typeof d.overview === 'string' && d.overview.trim() ? d.overview.trim() : undefined,
      rating: typeof d.vote_average === 'number' && d.vote_average > 0 ? d.vote_average.toFixed(1) : undefined,
      castMembers: castArr.length ? castArr : undefined,
      trailers: trailers.length ? trailers : undefined
    };

    memCache.set(cacheKey, result);
    return result;
  } catch {
    return null;
  }
}
