import React, { useEffect, useRef, useState } from 'react';
import { Clock, Lock, Plus, X } from 'lucide-react';
import type { HistoryEntry } from '../library';

const fmtTime = (ms: number) =>
  new Date(ms).toLocaleTimeString('de-DE', { hour: '2-digit', minute: '2-digit' });

export function ToastBar({ message }: { message: string }) {
  if (!message) return null;
  return (
    <div
      role="status"
      aria-live="polite"
      data-testid="tv-toast"
      className="fixed bottom-6 left-1/2 -translate-x-1/2 z-[120] glass-strong rounded-full px-5 py-2.5 text-sm font-medium text-white shadow-xl pointer-events-none"
    >
      {message}
    </div>
  );
}

export function PinDialog({
  title,
  subtitle,
  expectedPin,
  onSuccess,
  onCancel,
}: {
  title: string;
  subtitle?: string;
  expectedPin: string;
  onSuccess: () => void;
  onCancel: () => void;
}) {
  const [value, setValue] = useState('');
  const [error, setError] = useState('');
  const inputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    inputRef.current?.focus();
  }, []);

  const submit = (pin: string) => {
    if (pin === expectedPin) {
      onSuccess();
    } else {
      setError('Falsche PIN. Bitte erneut versuchen.');
      setValue('');
    }
  };

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label={title}
      data-testid="pin-dialog"
      className="fixed inset-0 z-[110] bg-black/75 flex items-center justify-center p-4"
      onKeyDown={(e) => {
        if (e.key === 'Escape') {
          e.preventDefault();
          e.stopPropagation();
          onCancel();
        }
      }}
    >
      <div className="glass-strong rounded-3xl p-6 w-full max-w-sm space-y-4">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2 font-semibold text-lg">
            <Lock className="w-5 h-5 accent-text" />
            <span>{title}</span>
          </div>
          <button onClick={onCancel} aria-label="Schließen" className="p-1.5 rounded-full bg-white/10 hover:bg-white/20 cursor-pointer">
            <X className="w-4 h-4" />
          </button>
        </div>
        {subtitle && <p className="text-xs text-white/70">{subtitle}</p>}
        <input
          ref={inputRef}
          type="password"
          inputMode="numeric"
          maxLength={6}
          aria-label="PIN eingeben"
          value={value}
          onChange={(e) => {
            setError('');
            setValue(e.target.value.replace(/\D/g, ''));
          }}
          onKeyDown={(e) => {
            if (e.key === 'Enter') {
              e.preventDefault();
              submit(value);
            }
          }}
          placeholder="PIN (Standard: 0000)"
          className="field text-center tracking-[0.5em] text-xl font-bold"
        />
        {error && <p className="text-xs text-red-400">{error}</p>}
        <div className="grid grid-cols-3 gap-2" aria-label="PIN-Ziffern">
          {['1', '2', '3', '4', '5', '6', '7', '8', '9', 'Löschen', '0', 'OK'].map(digit => <button
            key={digit}
            onClick={() => {
              if (digit === 'OK') submit(value);
              else if (digit === 'Löschen') setValue(v => v.slice(0, -1));
              else setValue(v => v.length < 6 ? v + digit : v);
            }}
            className="rounded-xl bg-white/10 py-2 text-sm font-semibold"
          >{digit}</button>)}
        </div>
        <div className="flex justify-end gap-2">
          <button onClick={onCancel} className="px-4 py-2 rounded-full bg-white/10 hover:bg-white/20 text-xs font-semibold cursor-pointer">
            Abbrechen
          </button>
          <button onClick={() => submit(value)} className="px-5 py-2 rounded-full pill-active text-xs font-semibold cursor-pointer">
            Bestätigen
          </button>
        </div>
      </div>
    </div>
  );
}

export function CreateGroupDialog({
  onConfirm,
  onCancel,
}: {
  onConfirm: (name: string, scope: 'current' | 'all') => void;
  onCancel: () => void;
}) {
  const [scope, setScope] = useState<'current' | 'all'>('all');
  const [name, setName] = useState('');
  const inputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    inputRef.current?.focus();
  }, []);

  const submit = () => {
    if (!name.trim()) return;
    onConfirm(name.trim(), scope);
  };

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label="Gruppe erstellen"
      data-testid="create-group-dialog"
      className="fixed inset-0 z-[110] bg-black/75 flex items-center justify-center p-4"
      onKeyDown={(e) => {
        if (e.key === 'Escape') {
          e.preventDefault();
          e.stopPropagation();
          onCancel();
        }
      }}
    >
      <div className="glass-strong rounded-3xl p-6 w-full max-w-md space-y-4">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2 font-semibold text-lg">
            <Plus className="w-5 h-5 accent-text" />
            <span>Eigene Gruppe erstellen</span>
          </div>
          <button onClick={onCancel} aria-label="Schließen" className="p-1.5 rounded-full bg-white/10 hover:bg-white/20 cursor-pointer">
            <X className="w-4 h-4" />
          </button>
        </div>

        <div className="space-y-1.5">
          <div className="text-xs text-white/65">Geltungsbereich</div>
          <div className="grid grid-cols-2 gap-2">
            {([
              ['all', 'Alle Playlists'],
              ['current', 'Aktuelle Playlist'],
            ] as const).map(([id, label]) => (
              <button
                key={id}
                onClick={() => setScope(id)}
                className={`px-3 py-2 rounded-xl text-xs font-semibold cursor-pointer transition ${
                  scope === id ? 'pill-active' : 'bg-white/10 hover:bg-white/20'
                }`}
              >
                {label}
              </button>
            ))}
          </div>
        </div>

        <div className="space-y-1.5">
          <label className="text-xs text-white/65 block">Gruppenname</label>
          <input
            ref={inputRef}
            aria-label="Gruppenname"
            value={name}
            onChange={(e) => setName(e.target.value)}
            onKeyDown={(e) => {
              if (e.key === 'Enter') {
                e.preventDefault();
                submit();
              }
            }}
            placeholder="z. B. Meine Lieblingssender"
            className="field"
          />
        </div>

        <div className="flex justify-end gap-2">
          <button onClick={onCancel} className="px-4 py-2 rounded-full bg-white/10 hover:bg-white/20 text-xs font-semibold cursor-pointer">
            Abbrechen
          </button>
          <button onClick={submit} className="px-5 py-2 rounded-full pill-active text-xs font-semibold cursor-pointer">
            Fertig
          </button>
        </div>
      </div>
    </div>
  );
}

export function HistoryOverlay({
  entries,
  onSelect,
  onClose,
}: {
  entries: HistoryEntry[];
  onSelect: (entry: HistoryEntry) => void;
  onClose: () => void;
}) {
  const firstRef = useRef<HTMLButtonElement>(null);

  useEffect(() => {
    firstRef.current?.focus();
  }, [entries.length]);

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label="Verlauf"
      data-testid="history-overlay"
      className="fixed inset-0 z-[95] bg-black/65 flex items-center justify-center p-6"
      onKeyDown={(e) => {
        if (e.key === 'Escape' || e.key === 'Backspace') {
          e.preventDefault();
          e.stopPropagation();
          onClose();
        }
      }}
    >
      <div className="glass-strong rounded-3xl p-5 w-full max-w-lg max-h-[80vh] flex flex-col gap-3">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2 font-semibold text-lg">
            <Clock className="w-5 h-5 accent-text" />
            <span>Verlauf (Catch-up)</span>
          </div>
          <button onClick={onClose} aria-label="Verlauf schließen" className="p-1.5 rounded-full bg-white/10 hover:bg-white/20 cursor-pointer">
            <X className="w-4 h-4" />
          </button>
        </div>
        <div className="flex-1 overflow-y-auto space-y-1.5 pr-1">
          {entries.length === 0 ? (
            <p className="text-sm text-white/65 py-6 text-center">
              Noch keine Catch-up-Sendungen im Verlauf. Sender mit Archiv werden nach kurzer Wiedergabe gespeichert.
            </p>
          ) : (
            entries.map((entry, idx) => (
              <button
                key={`${entry.channelId}_${entry.startMs}_${idx}`}
                ref={idx === 0 ? firstRef : undefined}
                onClick={() => onSelect(entry)}
                className="w-full text-left px-3.5 py-2.5 rounded-2xl bg-white/10 hover:bg-white/20 tv-tile transition cursor-pointer flex items-center justify-between gap-3"
              >
                <div className="min-w-0">
                  <div className="text-sm font-semibold truncate">{entry.title}</div>
                  <div className="text-xs text-white/65 truncate">
                    {entry.channelName} • {fmtTime(entry.startMs)} – {fmtTime(entry.endMs)}
                  </div>
                </div>
                <span className="text-[11px] text-white/55 shrink-0">
                  {new Date(entry.watchedAt).toLocaleDateString('de-DE', { day: '2-digit', month: '2-digit' })}
                </span>
              </button>
            ))
          )}
        </div>
      </div>
    </div>
  );
}