import React, { useEffect, useRef, useState } from 'react';
import { ArrowUpDown, Check, Copy, Eye, EyeOff, FolderPlus, Lock, Settings, Star, Trash2, X } from 'lucide-react';
import type { Channel } from '../types';
import { ALL_CHANNELS, FAVORITES, type Library } from '../library';

export function ChannelsDrawer({
  channel,
  isFavorite,
  onToggleFavorite,
  onManageFavorites,
  onCreateGroup,
  onCopyChannels,
  onReorderChannels,
  onOpenSettings,
  onClose,
}: {
  channel: Channel;
  isFavorite: boolean;
  onToggleFavorite: () => void;
  onManageFavorites: () => void;
  onCreateGroup: () => void;
  onCopyChannels: () => void;
  onReorderChannels: () => void;
  onOpenSettings: () => void;
  onClose: () => void;
}) {
  const [sub, setSub] = useState<'root' | 'group_options'>('root');
  const firstRef = useRef<HTMLButtonElement>(null);

  useEffect(() => {
    firstRef.current?.focus();
  }, [sub]);

  return (
    <aside
      role="dialog"
      aria-label="Sendermenü"
      data-testid="channels-drawer"
      className="fixed inset-y-0 right-0 z-[90] w-[min(340px,90vw)] glass-strong border-l border-white/15 p-5 flex flex-col gap-3"
      onKeyDown={(e) => {
        if (e.key === 'Escape' || e.key === 'Backspace') {
          e.preventDefault();
          e.stopPropagation();
          if (sub === 'group_options') setSub('root');
          else onClose();
        }
      }}
    >
      <div className="flex items-center justify-between border-b border-white/10 pb-3">
        <div className="min-w-0">
          <div className="text-xs text-white/60">{sub === 'root' ? 'Sendermenü' : 'Gruppenoptionen'}</div>
          <div className="text-base font-semibold truncate">{channel.name}</div>
        </div>
        <button onClick={onClose} aria-label="Menü schließen" className="p-1.5 rounded-full bg-white/10 hover:bg-white/20 cursor-pointer">
          <X className="w-4 h-4" />
        </button>
      </div>

      {sub === 'root' ? (
        <div className="flex flex-col gap-1.5">
          <button ref={firstRef} onClick={onToggleFavorite} className="w-full text-left px-3.5 py-3 rounded-xl bg-white/10 hover:bg-white/20 tv-tile flex items-center gap-3 text-sm font-medium cursor-pointer">
            <Star className={`w-4 h-4 ${isFavorite ? 'fill-yellow-400 text-yellow-400' : ''}`} />
            <span>{isFavorite ? 'Aus Favoriten entfernen' : 'Zu Favoriten hinzufügen'}</span>
          </button>
          <button onClick={onManageFavorites} className="w-full text-left px-3.5 py-3 rounded-xl bg-white/10 hover:bg-white/20 tv-tile flex items-center gap-3 text-sm font-medium cursor-pointer">
            <Star className="w-4 h-4" />
            <span>Favoriten verwalten</span>
          </button>
          <button onClick={onCreateGroup} className="w-full text-left px-3.5 py-3 rounded-xl bg-white/10 hover:bg-white/20 tv-tile flex items-center gap-3 text-sm font-medium cursor-pointer">
            <FolderPlus className="w-4 h-4" />
            <span>Gruppe erstellen</span>
          </button>
          <button onClick={onCopyChannels} className="w-full text-left px-3.5 py-3 rounded-xl bg-white/10 hover:bg-white/20 tv-tile flex items-center gap-3 text-sm font-medium cursor-pointer">
            <Copy className="w-4 h-4" />
            <span>Sender kopieren</span>
          </button>
          <button onClick={() => setSub('group_options')} className="w-full text-left px-3.5 py-3 rounded-xl bg-white/10 hover:bg-white/20 tv-tile flex items-center gap-3 text-sm font-medium cursor-pointer">
            <ArrowUpDown className="w-4 h-4" />
            <span>Gruppenoptionen</span>
          </button>
          <button onClick={onOpenSettings} className="w-full text-left px-3.5 py-3 rounded-xl bg-white/10 hover:bg-white/20 tv-tile flex items-center gap-3 text-sm font-medium cursor-pointer">
            <Settings className="w-4 h-4" />
            <span>Einstellungen</span>
          </button>
        </div>
      ) : (
        <div className="flex flex-col gap-1.5">
          <button ref={firstRef} onClick={onReorderChannels} className="w-full text-left px-3.5 py-3 rounded-xl bg-white/10 hover:bg-white/20 tv-tile flex items-center gap-3 text-sm font-medium cursor-pointer">
            <ArrowUpDown className="w-4 h-4" />
            <span>Sendersortierung → Manuell → Neu anordnen</span>
          </button>
          <button onClick={() => setSub('root')} className="w-full text-left px-3.5 py-2.5 rounded-xl bg-white/5 hover:bg-white/15 text-xs text-white/75 cursor-pointer">
            ← Zurück
          </button>
        </div>
      )}
    </aside>
  );
}

export function GroupsDrawer({
  group,
  isCustom,
  isBlocked,
  allGroups,
  hiddenGroups,
  onDeleteGroup,
  onToggleHidden,
  onReorderGroups,
  onToggleBlock,
  onClose,
}: {
  group: string;
  isCustom: boolean;
  isBlocked: boolean;
  allGroups: string[];
  hiddenGroups: string[];
  onDeleteGroup: () => void;
  onToggleHidden: (g: string) => void;
  onReorderGroups: () => void;
  onToggleBlock: () => void;
  onClose: () => void;
}) {
  const [sub, setSub] = useState<'root' | 'manage' | 'confirm_delete'>('root');
  const firstRef = useRef<HTMLButtonElement>(null);

  useEffect(() => {
    firstRef.current?.focus();
  }, [sub]);

  return (
    <aside
      role="dialog"
      aria-label="Gruppenmenü"
      data-testid="groups-drawer"
      className="fixed inset-y-0 right-0 z-[90] w-[min(360px,90vw)] glass-strong border-l border-white/15 p-5 flex flex-col gap-3"
      onKeyDown={(e) => {
        if (e.key === 'Escape' || e.key === 'Backspace') {
          e.preventDefault();
          e.stopPropagation();
          if (sub !== 'root') setSub('root');
          else onClose();
        }
      }}
    >
      <div className="flex items-center justify-between border-b border-white/10 pb-3">
        <div className="min-w-0">
          <div className="text-xs text-white/60">{sub === 'manage' ? 'Gruppen verwalten → TV' : 'Gruppenmenü'}</div>
          <div className="text-base font-semibold truncate">{group}</div>
        </div>
        <button onClick={onClose} aria-label="Menü schließen" className="p-1.5 rounded-full bg-white/10 hover:bg-white/20 cursor-pointer">
          <X className="w-4 h-4" />
        </button>
      </div>

      {sub === 'root' && (
        <div className="flex flex-col gap-1.5">
          {isCustom && (
            <button ref={firstRef} onClick={() => setSub('confirm_delete')} className="w-full text-left px-3.5 py-3 rounded-xl bg-white/10 hover:bg-red-500/30 tv-tile flex items-center gap-3 text-sm font-medium cursor-pointer">
              <Trash2 className="w-4 h-4" />
              <span>Gruppe löschen</span>
            </button>
          )}
          <button ref={!isCustom ? firstRef : undefined} onClick={() => setSub('manage')} className="w-full text-left px-3.5 py-3 rounded-xl bg-white/10 hover:bg-white/20 tv-tile flex items-center gap-3 text-sm font-medium cursor-pointer">
            <Eye className="w-4 h-4" />
            <span>Gruppen verwalten → TV</span>
          </button>
          <button onClick={onToggleBlock} className="w-full text-left px-3.5 py-3 rounded-xl bg-white/10 hover:bg-white/20 tv-tile flex items-center gap-3 text-sm font-medium cursor-pointer">
            <Lock className="w-4 h-4" />
            <span>{isBlocked ? 'Gruppensperre aufheben' : 'Gruppe sperren'}</span>
          </button>
        </div>
      )}

      {sub === 'confirm_delete' && (
        <div className="space-y-3">
          <p className="text-sm text-white/80">Gruppe „{group}“ wirklich löschen?</p>
          <div className="flex gap-2">
            <button ref={firstRef} onClick={onDeleteGroup} className="px-4 py-2 rounded-full bg-red-500 text-white text-xs font-semibold cursor-pointer">
              Löschen bestätigen
            </button>
            <button onClick={() => setSub('root')} className="px-4 py-2 rounded-full bg-white/10 text-xs font-semibold cursor-pointer">
              Abbrechen
            </button>
          </div>
        </div>
      )}

      {sub === 'manage' && (
        <div className="flex-1 flex flex-col gap-2 min-h-0">
          <button ref={firstRef} onClick={onReorderGroups} className="w-full text-left px-3.5 py-2.5 rounded-xl pill-active flex items-center gap-2 text-xs font-semibold cursor-pointer">
            <ArrowUpDown className="w-4 h-4" />
            <span>Gruppensortierung → Manuell → Neu anordnen</span>
          </button>
          <div className="flex-1 overflow-y-auto space-y-1 pr-1">
            {allGroups.filter((g) => g !== FAVORITES && g !== ALL_CHANNELS).map((g) => {
              const hidden = hiddenGroups.includes(g);
              return (
                <button
                  key={g}
                  onClick={() => onToggleHidden(g)}
                  className="w-full text-left px-3 py-2 rounded-xl bg-white/10 hover:bg-white/20 tv-tile flex items-center justify-between text-xs font-medium cursor-pointer"
                >
                  <span className={hidden ? 'opacity-45 line-through' : ''}>{g}</span>
                  <span className="flex items-center gap-1 text-[11px] opacity-80">
                    {hidden ? <EyeOff className="w-3.5 h-3.5" /> : <Eye className="w-3.5 h-3.5" />}
                    {hidden ? 'Aus' : 'Ein'}
                  </span>
                </button>
              );
            })}
          </div>
        </div>
      )}
    </aside>
  );
}

export function SettingsDrawer({
  lib,
  onChange,
  onToast,
  onClose,
}: {
  lib: Library;
  onChange: (updater: (prev: Library) => Library) => void;
  onToast: (msg: string) => void;
  onClose: () => void;
}) {
  const [section, setSection] = useState<'root' | 'groups' | 'names' | 'parental' | 'history'>('root');
  const [pinVerified, setPinVerified] = useState(false);
  const [pinInput, setPinInput] = useState('');
  const [oldPin, setOldPin] = useState('');
  const [newPin, setNewPin] = useState('');
  const [confirmPin, setConfirmPin] = useState('');
  const firstRef = useRef<HTMLButtonElement>(null);

  useEffect(() => {
    firstRef.current?.focus();
  }, [section, pinVerified]);

  const changePin = () => {
    if (oldPin !== lib.pin) return onToast('Alte PIN ist nicht korrekt');
    if (newPin.length < 4 || newPin !== confirmPin) return onToast('Neue PIN stimmt nicht überein (mind. 4 Ziffern)');
    onChange((prev) => ({ ...prev, pin: newPin }));
    setOldPin('');
    setNewPin('');
    setConfirmPin('');
    onToast('PIN geändert');
  };

  return (
    <aside
      role="dialog"
      aria-label="Schnell-Einstellungen"
      data-testid="settings-drawer"
      className="fixed inset-y-0 right-0 z-[95] w-[min(390px,92vw)] glass-strong border-l border-white/15 p-5 flex flex-col gap-3 overflow-y-auto"
      onKeyDown={(e) => {
        if (e.key === 'Escape' || e.key === 'Backspace') {
          const el = e.target as HTMLElement | null;
          if (el && ['INPUT', 'TEXTAREA'].includes(el.tagName) && e.key === 'Backspace') return;
          e.preventDefault();
          e.stopPropagation();
          if (section !== 'root') setSection('root');
          else onClose();
        }
      }}
    >
      <div className="flex items-center justify-between border-b border-white/10 pb-3">
        <div>
          <div className="text-xs text-white/60">Einstellungen</div>
          <div className="text-base font-semibold">
            {section === 'root'
              ? 'TV-Optionen'
              : section === 'groups'
              ? 'Darstellung → Gruppen'
              : section === 'names'
              ? 'Sendernamen-Editor'
              : section === 'parental'
              ? 'Kindersicherung'
              : 'Verlauf & Zuletzt gesehen'}
          </div>
        </div>
        <button onClick={onClose} aria-label="Einstellungen schließen" className="p-1.5 rounded-full bg-white/10 hover:bg-white/20 cursor-pointer">
          <X className="w-4 h-4" />
        </button>
      </div>

      {section === 'root' && (
        <div className="flex flex-col gap-1.5">
          <button ref={firstRef} onClick={() => setSection('groups')} className="w-full text-left px-3.5 py-3 rounded-xl bg-white/10 hover:bg-white/20 tv-tile text-sm font-medium cursor-pointer">
            Darstellung → Gruppen
          </button>
          <button onClick={() => setSection('names')} className="w-full text-left px-3.5 py-3 rounded-xl bg-white/10 hover:bg-white/20 tv-tile text-sm font-medium cursor-pointer">
            Darstellung → TV-Guide → Sendernamen-Editor
          </button>
          <button onClick={() => setSection('parental')} className="w-full text-left px-3.5 py-3 rounded-xl bg-white/10 hover:bg-white/20 tv-tile text-sm font-medium cursor-pointer">
            Kindersicherung
          </button>
          <button onClick={() => setSection('history')} className="w-full text-left px-3.5 py-3 rounded-xl bg-white/10 hover:bg-white/20 tv-tile text-sm font-medium cursor-pointer">
            Verlauf &amp; Zuletzt gesehen
          </button>
        </div>
      )}

      {section === 'groups' && (
        <div className="space-y-2">
          <button
            ref={firstRef}
            onClick={() => onChange((p) => ({ ...p, hideFavorites: !p.hideFavorites }))}
            className="w-full px-3.5 py-3 rounded-xl bg-white/10 hover:bg-white/20 tv-tile flex items-center justify-between text-sm cursor-pointer"
          >
            <span>Favoriten anzeigen</span>
            <span>{lib.hideFavorites ? 'Aus' : 'Ein'}</span>
          </button>
          <button
            onClick={() => onChange((p) => ({ ...p, hideAll: !p.hideAll }))}
            className="w-full px-3.5 py-3 rounded-xl bg-white/10 hover:bg-white/20 tv-tile flex items-center justify-between text-sm cursor-pointer"
          >
            <span>Alle Kanäle anzeigen</span>
            <span>{lib.hideAll ? 'Aus' : 'Ein'}</span>
          </button>
        </div>
      )}

      {section === 'names' && (
        <div className="space-y-3">
          <button
            ref={firstRef}
            onClick={() => onChange((p) => ({ ...p, cleanNames: !p.cleanNames }))}
            className="w-full px-3.5 py-3 rounded-xl bg-white/10 hover:bg-white/20 tv-tile flex items-center justify-between text-sm cursor-pointer"
          >
            <span>Sendernamen-Editor</span>
            <span>{lib.cleanNames ? 'Ein' : 'Aus'}</span>
          </button>
          <div className="space-y-1">
            <label className="text-xs text-white/70 block">Präfixe entfernen (kommagetrennt)</label>
            <input
              aria-label="Präfixe entfernen"
              value={lib.prefixes}
              onChange={(e) => onChange((p) => ({ ...p, prefixes: e.target.value }))}
              placeholder="z. B. DE | , 4K | "
              className="field"
            />
          </div>
          <div className="space-y-1">
            <label className="text-xs text-white/70 block">Suffixe entfernen (kommagetrennt)</label>
            <input
              aria-label="Suffixe entfernen"
              value={lib.suffixes}
              onChange={(e) => onChange((p) => ({ ...p, suffixes: e.target.value }))}
              placeholder="z. B.  SD,  HD"
              className="field"
            />
          </div>
        </div>
      )}

      {section === 'parental' && !pinVerified && (
        <div className="space-y-3">
          <p className="text-xs text-white/70">Bitte PIN eingeben, um die Kindersicherung zu öffnen (Standard: 0000).</p>
          <input
            type="password"
            inputMode="numeric"
            aria-label="Kindersicherungs-PIN"
            value={pinInput}
            onChange={(e) => setPinInput(e.target.value.replace(/\D/g, ''))}
            onKeyDown={(e) => {
              if (e.key === 'Enter') {
                if (pinInput === lib.pin) {
                  setPinVerified(true);
                  setPinInput('');
                } else {
                  onToast('Falsche PIN');
                }
              }
            }}
            placeholder="0000"
            className="field text-center tracking-[0.4em]"
          />
          <button
            ref={firstRef}
            onClick={() => {
              if (pinInput === lib.pin) {
                setPinVerified(true);
                setPinInput('');
              } else {
                onToast('Falsche PIN');
              }
            }}
            className="w-full py-2.5 rounded-full pill-active text-xs font-semibold cursor-pointer"
          >
            PIN bestätigen
          </button>
        </div>
      )}

      {section === 'parental' && pinVerified && (
        <div className="space-y-3">
          <button
            ref={firstRef}
            onClick={() => onChange((p) => ({ ...p, parental: !p.parental }))}
            className="w-full px-3.5 py-3 rounded-xl bg-white/10 hover:bg-white/20 tv-tile flex items-center justify-between text-sm cursor-pointer"
          >
            <span>Kindersicherung aktiv</span>
            <span>{lib.parental ? 'Ein' : 'Aus'}</span>
          </button>
          <div className="glass rounded-2xl p-3.5 space-y-2">
            <div className="text-xs font-semibold">PIN ändern</div>
            <p className="text-[11px] text-amber-300/90">Hinweis: Die PIN kann nicht zurückgesetzt werden. Bitte sicher merken.</p>
            <input type="password" inputMode="numeric" placeholder="Alte PIN" value={oldPin} onChange={(e) => setOldPin(e.target.value.replace(/\D/g, ''))} className="field" />
            <input type="password" inputMode="numeric" placeholder="Neue PIN" value={newPin} onChange={(e) => setNewPin(e.target.value.replace(/\D/g, ''))} className="field" />
            <input type="password" inputMode="numeric" placeholder="Neue PIN bestätigen" value={confirmPin} onChange={(e) => setConfirmPin(e.target.value.replace(/\D/g, ''))} className="field" />
            <button onClick={changePin} className="w-full py-2 rounded-full pill-active text-xs font-semibold flex items-center justify-center gap-1 cursor-pointer">
              <Check className="w-3.5 h-3.5" /> PIN speichern
            </button>
          </div>
        </div>
      )}

      {section === 'history' && (
        <div className="space-y-3">
          <div className="space-y-1">
            <label className="text-xs text-white/70 block">Zuletzt gesehene Sender (Standard: 10)</label>
            <input
              type="number"
              min={1}
              max={30}
              value={lib.recentCount}
              onChange={(e) => onChange((p) => ({ ...p, recentCount: Math.max(1, Math.min(30, Number(e.target.value) || 10)) }))}
              className="field"
            />
          </div>
          <div className="space-y-1">
            <label className="text-xs text-white/70 block">Verlauf erst speichern ab (Sekunden)</label>
            <input
              type="number"
              min={1}
              max={300}
              value={lib.historyMinSeconds}
              onChange={(e) => onChange((p) => ({ ...p, historyMinSeconds: Math.max(1, Math.min(300, Number(e.target.value) || 10)) }))}
              className="field"
            />
          </div>
          <div className="space-y-1">
            <label className="text-xs text-white/70 block">Verlauf aufbewahren (Tage)</label>
            <input
              type="number"
              min={1}
              max={30}
              value={lib.historyDays}
              onChange={(e) => onChange((p) => ({ ...p, historyDays: Math.max(1, Math.min(30, Number(e.target.value) || 7)) }))}
              className="field"
            />
          </div>
        </div>
      )}

      {section !== 'root' && (
        <button onClick={() => setSection('root')} className="mt-auto px-3.5 py-2.5 rounded-xl bg-white/10 hover:bg-white/20 text-xs font-semibold cursor-pointer">
          ← Zurück
        </button>
      )}
    </aside>
  );
}