import React, { useEffect, useMemo, useRef, useState } from 'react';
import { Clock, Lock, Play, Star, Tv, Settings, ArrowUpDown, Check, Copy } from 'lucide-react';
import type { Channel, EpgProgram } from '../types';
import { useHlsVideo } from '../hooks';
import { useSpatialNavigation } from '../navigation';
import { isTyping, useRemotePresses } from '../remote';
import { ALL_CHANNELS, FAVORITES, allGroupNames, cleanName, copyChannels, createGroup, deleteGroup, groupChannels, hasCatchup, isLocked, moveItem, programsOf, toggle, visibleGroupNames, type Library } from '../library';
import { VirtualList } from './VirtualList';
import { ChannelsDrawer, GroupsDrawer, SettingsDrawer } from './TvDrawers';
import { CreateGroupDialog, PinDialog, ToastBar } from './TvDialogs';

interface Props {
  channels: Channel[]; epg: Record<string, EpgProgram[]>; group: string; onGroup: (g: string) => void;
  favorites: Set<string>; onFavorite: (id: string) => void;
  library: Library; onLibrary: React.Dispatch<React.SetStateAction<Library>>;
  activeChannel: Channel | null; previewUrl: string; playingProgram: EpgProgram | null;
  onPreview: (ch: Channel, prog?: EpgProgram) => void; onFullscreen: (ch: Channel, prog?: EpgProgram) => void;
  onSection: (section: 'movies' | 'series' | 'search' | 'settings') => void;
  unlocked: Set<string>; onUnlock: (g: string) => void;
  initialFocus: 'epg' | 'groups';
}
const fmt = (ms: number) => new Date(ms).toLocaleTimeString('de-DE', { hour: '2-digit', minute: '2-digit' });
const labelStyle = 'w-full text-left px-3 py-3 rounded-xl text-sm font-medium hover:bg-white/10 cursor-pointer';

export function TvGuide({ channels, epg, group, onGroup, favorites, onFavorite, library: lib, onLibrary, activeChannel, previewUrl,
  onPreview, onFullscreen, onSection, unlocked, onUnlock, initialFocus, playingProgram }: Props) {
  const scopeRef = useRef<HTMLDivElement>(null);
  const videoRef = useRef<HTMLVideoElement>(null);
  const [focusedChannel, setFocusedChannel] = useState<Channel | null>(activeChannel);
  const [focusedProgram, setFocusedProgram] = useState<EpgProgram | null>(null);
  const [query, setQuery] = useState('');
  const [offset, setOffset] = useState(0);
  const [menu, setMenu] = useState<'none' | 'channels' | 'groups' | 'settings'>('none');
  const [mainMenu, setMainMenu] = useState(false);
  const [mode, setMode] = useState<'normal' | 'favorites' | 'copy' | 'sort_channels' | 'sort_groups'>('normal');
  const [selected, setSelected] = useState<string[]>([]);
  const [copyStep, setCopyStep] = useState<'select' | 'target' | 'action'>('select');
  const [target, setTarget] = useState('');
  const [held, setHeld] = useState<string | null>(null);
  const [makingGroup, setMakingGroup] = useState(false);
  const [pinTask, setPinTask] = useState<{ group: string; action: 'unlock' | 'block' } | null>(null);
  const [toast, setToast] = useState('');
  const allGroups = useMemo(() => allGroupNames(channels, lib), [channels, lib]);
  const groups = useMemo(() => visibleGroupNames(channels, lib), [channels, lib]);
  const list = useMemo(() => groupChannels(channels, group, favorites, lib, query), [channels, group, favorites, lib, query]);
  const now = Date.now();
  const base = Math.floor(now / 1800_000) * 1800_000 + offset;
  const detailCh = focusedChannel ?? activeChannel ?? list[0];
  const detailProg = focusedProgram ?? programsOf(detailCh, epg).find(p => p.startMs <= now && p.endMs > now);
  const overlayOpen = menu !== 'none' || makingGroup || pinTask !== null;
  useSpatialNavigation(!makingGroup);
  useHlsVideo(videoRef, previewUrl);

  useEffect(() => { if (!toast) return; const timer = window.setTimeout(() => setToast(''), 3000); return () => window.clearTimeout(timer); }, [toast]);
  useEffect(() => {
    requestAnimationFrame(() => scopeRef.current?.querySelector<HTMLElement>(initialFocus === 'groups' ? '[data-tv-groups] button' : '[data-virtual-list] button')?.focus());
  }, [initialFocus]);
  useEffect(() => {
    if (groups.length && !groups.includes(group)) onGroup(groups[0] ?? ALL_CHANNELS);
  }, [groups, group]);

  const notifyFavorite = (id: string) => { onFavorite(id); setToast(favorites.has(id) ? 'Sender aus Favoriten entfernt' : 'Sender zu Favoriten hinzugefügt'); };
  const activate = (ch: Channel, prog?: EpgProgram) => {
    const locked = isLocked(ch, group, lib, unlocked);
    if (locked) { setPinTask({ group: locked, action: 'unlock' }); return; }
    if (mode === 'favorites') { notifyFavorite(ch.id); return; }
    if (mode === 'copy') { setSelected(ids => toggle(ids, ch.id)); return; }
    if (mode === 'sort_channels') { setHeld(id => id === ch.id ? null : ch.id); return; }
    const past = prog && prog.endMs < now && hasCatchup(ch) ? prog : undefined;
    if (ch.id === activeChannel?.id && previewUrl && (past?.id ?? null) === (playingProgram?.id ?? null)) onFullscreen(ch, past);
    else onPreview(ch, past);
  };
  const startMode = (next: typeof mode) => {
    setMenu('none'); setMode(next); setSelected([]); setCopyStep('select');
    setHeld(next === 'sort_channels' ? list[0]?.id ?? null : next === 'sort_groups' ? groups.find(g => ![FAVORITES, ALL_CHANNELS].includes(g)) ?? null : null);
    requestAnimationFrame(() => scopeRef.current?.querySelector<HTMLElement>(next === 'sort_groups' ? '[data-tv-groups] button' : '[data-virtual-list] button')?.focus());
  };
  const reorder = (delta: number) => {
    if (!held) return;
    if (mode === 'sort_channels') {
      const ids = list.map(c => c.id); const index = ids.indexOf(held); const next = moveItem(ids, index, index + delta);
      onLibrary(p => ({ ...p, channelOrder: { ...p.channelOrder, [group]: next } }));
    } else if (mode === 'sort_groups') {
      const movable = groups.filter(g => ![FAVORITES, ALL_CHANNELS].includes(g));
      const index = movable.indexOf(held); const next = moveItem(movable, index, index + delta);
      onLibrary(p => ({ ...p, groupOrder: next }));
    }
  };

  // Capture OK & Back for press timing. List arrows remain on keydown for fast scrolling.
  useRemotePresses(!makingGroup && pinTask === null, (key, e) => {
    if (isTyping(e.target)) return key === 'Escape';
    const el = e.target as HTMLElement;
    if (key === 'Escape') return true;
    if (overlayOpen) return false;
    if (key === 'Enter') return !!el.closest('[data-tv-channel], [data-tv-group]');
    if (key === 'ArrowLeft') return !!el.closest('[data-tv-groups]') || !!el.closest('[data-tv-channel]');
    if ((key === 'ArrowUp' || key === 'ArrowDown') && held && mode.startsWith('sort_')) return true;
    return false;
  }, (key, press) => {
    const el = document.activeElement as HTMLElement | null;
    if (key === 'Escape') {
      if (press === 'long') { if (activeChannel && previewUrl) onFullscreen(activeChannel); else { setMenu('none'); setMode('normal'); } }
      else if (menu !== 'none') setMenu('none');
      else if (mode !== 'normal') { setMode('normal'); setHeld(null); setToast('Änderungen gespeichert'); }
      else if (offset) setOffset(0);
      else if (mainMenu) setMainMenu(false);
      else scopeRef.current?.querySelector<HTMLElement>('[data-tv-groups] button')?.focus();
      return;
    }
    if ((key === 'ArrowUp' || key === 'ArrowDown') && held) { reorder(key === 'ArrowUp' ? -1 : 1); return; }
    if (key === 'ArrowLeft') {
      if (el?.closest('[data-tv-groups]')) {
        if (press === 'long') scopeRef.current?.querySelector<HTMLElement>('[data-tv-groups] button')?.focus();
        else { setMainMenu(true); requestAnimationFrame(() => scopeRef.current?.querySelector<HTMLElement>('[data-tv-main] button')?.focus()); }
      } else if (press === 'long' && hasCatchup(focusedChannel)) setOffset(v => v - 1800_000);
      else if (offset !== 0) setOffset(v => Math.min(0, v + 1800_000));
      else scopeRef.current?.querySelector<HTMLElement>('[data-tv-groups] button')?.focus();
      return;
    }
    if (key === 'Enter') {
      const g = el?.closest<HTMLElement>('[data-tv-group]')?.dataset['tvGroup'];
      if (g) {
        onGroup(g);
        if (press === 'long') setMenu('groups');
        else if (mode === 'sort_groups') setHeld(h => h === g ? null : g);
        else requestAnimationFrame(() => scopeRef.current?.querySelector<HTMLElement>('[data-virtual-list] button')?.focus());
      } else if (focusedChannel) {
        if (press === 'long') setMenu('channels');
        else activate(focusedChannel, focusedProgram ?? undefined);
      }
    }
  });

  const selectTarget = (g: string) => { setTarget(g); setCopyStep('action'); };
  useEffect(() => {
    if (mode !== 'copy' || copyStep === 'select') return;
    requestAnimationFrame(() => scopeRef.current?.querySelector<HTMLElement>('[aria-label="Sender kopieren"] button')?.focus());
  }, [copyStep, mode]);
  const applyCopy = (move: boolean) => {
    onLibrary(p => copyChannels(p, selected, target, group, move));
    setMode('normal'); setSelected([]); setToast(`${selected.length} Sender ${move ? 'verschoben' : 'kopiert'} nach ${target}`);
  };
  return <div ref={scopeRef} data-testid="tv-guide" className="h-full flex flex-col overflow-hidden">
    <div className="flex flex-1 min-h-0">
      <aside data-tv-main className={`${mainMenu ? 'w-48' : 'w-16'} shrink-0 bg-black/35 border-r border-white/10 p-2 flex flex-col gap-2 justify-between`}>
        <div className="text-xl font-bold accent-text px-2 py-3">{mainMenu ? 'TiVi' : 'tv'}</div>
        <div className="flex flex-col gap-1">
          <button aria-label="Hauptmenü" onClick={() => setMainMenu(v => !v)} className={labelStyle}>☰ {mainMenu && 'Hauptmenü'}</button>
          <button aria-label="Live TV" onClick={() => setMainMenu(false)} className={labelStyle}><Tv className="inline w-4 h-4" /> {mainMenu && 'Live TV'}</button>
          {(['search', 'movies', 'series'] as const).map((s, i) => <button key={s} aria-label={['Suche', 'Filme', 'Serien'][i]} onClick={() => onSection(s)} className={labelStyle}>{['⌕', '▷', '▤'][i]} {mainMenu && ['Suche', 'Filme', 'Serien'][i]}</button>)}
        </div>
        <div className="space-y-1">
          <button aria-label="TV-Optionen" onClick={() => setMenu('settings')} className={labelStyle}><Settings className="inline w-4 h-4" /> {mainMenu && 'TV-Optionen'}</button>
          <button aria-label="Playlist-Einstellungen" onClick={() => onSection('settings')} className={labelStyle}>⚙ {mainMenu && 'Playlist-Einstellungen'}</button>
        </div>
      </aside>
      <aside data-tv-groups aria-label="Gruppenliste" className="w-52 shrink-0 bg-black/25 border-r border-white/10 p-2 flex flex-col gap-1 overflow-y-auto">
        <div className="text-xs text-white/50 uppercase tracking-wider px-3 py-3">Sendergruppen</div>
        {groups.map(g => <button key={g} data-tv-group={g} onFocus={() => { if (mode !== 'sort_groups') onGroup(g); }} onClick={() => {
          if (mode === 'sort_groups') setHeld(h => h === g ? null : g); else onGroup(g);
        }} className={`${labelStyle} ${group === g ? 'pill-active' : ''} ${held === g ? 'ring-2 ring-cyan-300' : ''}`}>
          {lib.blockedGroups.includes(g) && <Lock className="inline w-3 h-3 mr-1" />}{g}{held === g && <ArrowUpDown className="inline w-3 h-3 ml-1" />}
        </button>)}
        <button onClick={() => setMakingGroup(true)} className="mt-3 px-3 py-2 text-xs text-white/65 rounded-lg bg-white/5">+ Eigene Gruppe</button>
      </aside>
      <div className="flex-1 min-w-0 flex flex-col p-4 gap-3 overflow-hidden">
        <div className="flex gap-4 h-48 shrink-0">
          <div className="aspect-video h-full rounded-xl border border-white/20 bg-black relative overflow-hidden">
            {previewUrl ? <video ref={videoRef} aria-label="Live-Vorschau" autoPlay playsInline className="w-full h-full object-contain" /> : <div className="w-full h-full flex flex-col items-center justify-center gap-2 text-white/50"><Tv className="w-10 h-10" /><span className="text-xs">OK startet die Vorschau</span></div>}
            <button aria-label="Vorschau im Vollbild öffnen" onClick={() => activeChannel && onFullscreen(activeChannel, playingProgram ?? undefined)} className="absolute inset-0 flex flex-col justify-between p-3 text-left">
              <span className="w-fit text-[10px] font-bold px-2 py-1 rounded bg-black/60">{previewUrl ? '● LIVE VORSCHAU' : 'VORSCHAU'}</span>
              <span className="text-xs font-semibold bg-black/50 rounded p-1">{activeChannel ? cleanName(activeChannel.name, lib) : 'Kein Sender'}</span>
            </button>
          </div>
          <div className="flex-1 min-w-0 flex flex-col justify-between">
            <div>
              <div className="text-xs text-white/60">{detailCh ? cleanName(detailCh.name, lib) : group}</div>
              <h2 className="text-2xl font-semibold mt-1 truncate">{detailProg?.title ?? detailCh?.show ?? 'TV-Guide'}</h2>
              <p className="text-xs text-white/65 mt-2">{detailProg ? `${fmt(detailProg.startMs)} – ${fmt(detailProg.endMs)}` : 'Keine EPG-Information'}</p>
              <p className="text-xs text-white/75 mt-2 line-clamp-3">{detailProg?.description ?? '1× OK: Live-Vorschau • erneut OK: Vollbild • OK halten: Sendermenü'}</p>
            </div>
            <div className="flex gap-2 items-center flex-wrap">
              <button onClick={() => detailCh && (setFocusedChannel(detailCh), setMenu('channels'))} className="chip text-xs">Sendermenü</button>
              <button onClick={() => setMenu('groups')} className="chip text-xs">Gruppenmenü</button>
              <button onClick={() => setOffset(v => v - 1800_000)} className="chip text-xs">← Früher</button>
              <button onClick={() => setOffset(0)} className="chip text-xs">Jetzt</button>
              <button onClick={() => setOffset(v => v + 1800_000)} className="chip text-xs">Später →</button>
            </div>
          </div>
        </div>
        {mode !== 'normal' && <div role="status" className="glass rounded-xl p-3 text-xs flex justify-between gap-2">
          <span>{mode === 'favorites' ? 'Favoriten verwalten: OK schaltet den Stern um' : mode === 'copy' ? `${selected.length} Sender markiert • OK auswählen • ▶ Zielgruppe` : `Manuell sortieren: OK greifen / ablegen • ↑↓ bewegen${held ? ' • Element gegriffen' : ''}`}</span>
          <button onClick={() => { setMode('normal'); setHeld(null); setToast('Änderungen gespeichert'); }} className="font-semibold accent-text">Fertig</button>
          {mode === 'copy' && <button onClick={() => setCopyStep('target')} className="font-semibold accent-text">Zielgruppe →</button>}
        </div>}
        <input aria-label="Sender filtern" placeholder="Sender filtern…" value={query} onChange={e => setQuery(e.target.value)} className="field shrink-0" />
        <div className="flex text-xs text-white/60 border-b border-white/10 pb-2 shrink-0"><div className="w-56 shrink-0">{new Date(base).toLocaleDateString('de-DE', { day: 'numeric', month: 'short' })} • {group}</div><div className="grid grid-cols-5 flex-1">{Array.from({length:5}, (_, i) => <span key={i}>{fmt(base + i * 1800_000)}</span>)}</div></div>
        <VirtualList items={list} rowHeight={64} listKey={group + query} className="flex-1" render={ch => {
          const progs = programsOf(ch, epg).filter(p => p.endMs > base && p.startMs < base + 9000_000);
          const locked = !!isLocked(ch, group, lib, unlocked);
          return <div className="flex gap-2 h-[60px]" onKeyDown={e => {
            if (mode === 'copy' && e.key === 'ArrowRight') { e.preventDefault(); e.stopPropagation(); setCopyStep('target'); }
          }}>
            <button data-tv-channel={ch.id} onFocus={() => { setFocusedChannel(ch); setFocusedProgram(null); }} onClick={() => activate(ch)} className={`w-56 shrink-0 px-3 rounded-xl flex gap-2 items-center text-left bg-white/5 ${held === ch.id ? 'ring-2 ring-cyan-300' : ''}`}>
              <span className="text-xs text-white/50 w-5">{ch.number}</span>
              <span className={`text-sm font-semibold truncate flex-1 ${ch.id === activeChannel?.id ? 'accent-text' : ''}`}>{cleanName(ch.name, lib)}</span>
              {hasCatchup(ch) && <Clock className="w-3.5 h-3.5 shrink-0 text-cyan-300" />}
              {locked && <Lock className="w-3.5 h-3.5 shrink-0 text-amber-300" />}
              {(favorites.has(ch.id) || mode === 'favorites') && <Star className={`w-3.5 h-3.5 shrink-0 ${favorites.has(ch.id) ? 'fill-yellow-400 text-yellow-400' : 'text-white/35'}`} />}
              {mode === 'copy' && <span className="border border-white/40 rounded w-4 h-4 shrink-0">{selected.includes(ch.id) && <Check className="w-3.5 h-3.5" />}</span>}
              {held === ch.id && <ArrowUpDown className="w-3.5 h-3.5 shrink-0" />}
            </button>
            <div className="flex-1 flex gap-1.5 overflow-x-auto no-scrollbar">
              {progs.length ? progs.map(p => <button key={p.id} data-tv-channel={ch.id} onFocus={() => { setFocusedChannel(ch); setFocusedProgram(p); }} onClick={() => activate(ch, p)} className={`min-w-44 flex-1 px-3 py-2 rounded-xl border border-white/10 text-left text-xs ${p.startMs <= now && p.endMs > now && ch.id === activeChannel?.id ? 'pill-active' : 'bg-white/5'}`}>
                <div className="truncate font-medium">{p.title}</div><div className="text-[10px] opacity-60 mt-1">{fmt(p.startMs)}{p.endMs < now && hasCatchup(ch) && ' ↶ Catch-up'}</div>
              </button>) : <button data-tv-channel={ch.id} onFocus={() => { setFocusedChannel(ch); setFocusedProgram(null); }} onClick={() => activate(ch)} className="flex-1 px-3 rounded-xl bg-white/5 border border-white/10 text-left text-xs">{ch.show ?? 'Keine Information'}</button>}
            </div>
          </div>;
        }} />
      </div>
    </div>
    {menu === 'channels' && detailCh && <ChannelsDrawer channel={detailCh} isFavorite={favorites.has(detailCh.id)} onToggleFavorite={() => notifyFavorite(detailCh.id)} onManageFavorites={() => startMode('favorites')} onCreateGroup={() => { setMenu('none'); setMakingGroup(true); }} onCopyChannels={() => startMode('copy')} onReorderChannels={() => startMode('sort_channels')} onOpenSettings={() => setMenu('settings')} onClose={() => setMenu('none')} />}
    {menu === 'groups' && <GroupsDrawer group={group} isCustom={lib.customGroups.some(g => g.name === group)} isBlocked={lib.blockedGroups.includes(group)} allGroups={allGroups} hiddenGroups={lib.hiddenGroups} onDeleteGroup={() => { onLibrary(p => deleteGroup(p, group)); setMenu('none'); onGroup(ALL_CHANNELS); setToast('Gruppe gelöscht'); }} onToggleHidden={g => onLibrary(p => ({...p, hiddenGroups: toggle(p.hiddenGroups, g)}))} onReorderGroups={() => startMode('sort_groups')} onToggleBlock={() => setPinTask({group, action:'block'})} onClose={() => setMenu('none')} />}
    {menu === 'settings' && <SettingsDrawer lib={lib} onChange={onLibrary} onToast={setToast} onClose={() => setMenu('none')} />}
    {makingGroup && <CreateGroupDialog onConfirm={name => {
      const next = createGroup(lib, name, allGroups);
      if (!next) { setToast('Gruppenname existiert bereits oder ist leer'); return; }
      onLibrary(next); setMakingGroup(false); setToast('Gruppe erstellt');
      if (mode === 'copy') { setTarget(name); setCopyStep('action'); }
    }} onCancel={() => setMakingGroup(false)} />}
    {pinTask && <PinDialog title={pinTask.action === 'unlock' ? 'Gruppe entsperren' : 'Gruppensperre'} subtitle={pinTask.group} expectedPin={lib.pin} onSuccess={() => {
      if (pinTask.action === 'unlock') { onUnlock(pinTask.group); setToast('Gruppe freigeschaltet'); }
      else { onLibrary(p => ({...p, parental:true, blockedGroups:toggle(p.blockedGroups, pinTask.group)})); setToast('Gruppensperre geändert'); }
      setPinTask(null);
    }} onCancel={() => setPinTask(null)} />}
    {mode === 'copy' && copyStep !== 'select' && <aside role="dialog" aria-label="Sender kopieren" className="fixed right-0 inset-y-0 z-[100] w-80 glass-strong p-5 flex flex-col gap-3">
      <h2 className="text-lg font-semibold">{copyStep === 'target' ? 'Zielgruppe auswählen' : target}</h2>
      {copyStep === 'target' ? <>
        {lib.customGroups.map(g => <button key={g.name} onClick={() => selectTarget(g.name)} className={labelStyle}>{g.name}</button>)}
        <button onClick={() => setMakingGroup(true)} className={labelStyle}>+ Gruppe erstellen</button>
      </> : <><button onClick={() => applyCopy(false)} className={labelStyle}><Copy className="w-4 h-4 inline mr-2" />Kopieren</button><button onClick={() => applyCopy(true)} className={labelStyle}>Verschieben</button></>}
      <button onClick={() => setCopyStep('select')} className="mt-auto chip">← Zurück zur Auswahl</button>
    </aside>}
    <ToastBar message={toast} />
  </div>;
}
