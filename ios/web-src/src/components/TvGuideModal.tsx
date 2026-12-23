import React, { useMemo, useState } from 'react';
import { Bell, BellRing, Calendar, Play, RotateCcw, X } from 'lucide-react';
import { Channel, EpgProgram } from '../types';

interface Props {
  channels: Channel[];
  epgMap: Record<string, EpgProgram[]>;
  epgOffsetMin?: number;
  nowMs: number;
  reminders: Set<string>;
  cleanTitle: (raw: string) => string;
  onClose: () => void;
  onPlayChannel: (ch: Channel) => void;
  onPlayCatchup?: (ch: Channel, prog: EpgProgram) => void;
  onToggleReminder: (ch: Channel, prog: EpgProgram) => void;
}

const fmtTime = (ms: number) =>
  new Date(ms).toLocaleTimeString('de-DE', { hour: '2-digit', minute: '2-digit' });

export const TvGuideModal: React.FC<Props> = ({
  channels,
  epgMap,
  epgOffsetMin = 0,
  nowMs,
  reminders,
  cleanTitle,
  onClose,
  onPlayChannel,
  onPlayCatchup,
  onToggleReminder
}) => {
  const [selectedChId, setSelectedChId] = useState<string>(channels[0]?.id || '');
  const channelsWithEpg = useMemo(() => channels.slice(0, 60), [channels]);
  const activeChannel = useMemo(
    () => channelsWithEpg.find((c) => c.id === selectedChId) || channelsWithEpg[0],
    [channelsWithEpg, selectedChId]
  );

  const programs = useMemo(() => {
    if (!activeChannel) return [];
    const list =
      epgMap[(activeChannel.tvgId || '').toLowerCase()] ||
      epgMap[activeChannel.name.toLowerCase()] ||
      epgMap[activeChannel.id] ||
      [];
    const offsetMs = epgOffsetMin * 60_000;
    const windowStart = nowMs - 2 * 3600_000;
    const windowEnd = nowMs + 12 * 3600_000;
    return list
      .map((p) => ({ ...p, startMs: p.startMs + offsetMs, endMs: p.endMs + offsetMs }))
      .filter((p) => p.endMs > windowStart && p.startMs < windowEnd)
      .sort((a, b) => a.startMs - b.startMs);
  }, [activeChannel, epgMap, epgOffsetMin, nowMs]);

  return (
    <div
      className="fixed inset-0 z-30 bg-[#0a0a0d] flex flex-col"
      style={{ paddingTop: 'max(12px, env(safe-area-inset-top))', paddingBottom: 'max(12px, env(safe-area-inset-bottom))' }}
    >
      <div className="px-4 pb-3 flex items-center justify-between border-b border-white/10">
        <div className="flex items-center gap-2">
          <Calendar size={18} className="text-sky-300" />
          <h2 className="text-lg font-bold text-white">TV-Guide &amp; Erinnerungen</h2>
        </div>
        <button
          aria-label="Schließen"
          onClick={onClose}
          className="w-9 h-9 rounded-full bg-white/10 border border-white/15 flex items-center justify-center text-white"
        >
          <X size={18} />
        </button>
      </div>

      {/* Horizontal channel strip */}
      <div className="px-4 py-3 flex gap-2 overflow-x-auto no-scrollbar border-b border-white/10">
        {channelsWithEpg.map((ch) => {
          const active = ch.id === activeChannel?.id;
          return (
            <button
              key={ch.id}
              onClick={() => setSelectedChId(ch.id)}
              className={`px-3.5 py-2 rounded-2xl border text-xs font-semibold shrink-0 flex items-center gap-2 transition-colors ${
                active ? 'bg-white text-black border-white' : 'bg-white/8 text-white/85 border-white/10'
              }`}
            >
              {ch.logoUrl && <img src={ch.logoUrl} alt="" className="w-5 h-5 rounded object-contain bg-black/20" />}
              <span className="max-w-[130px] truncate">{cleanTitle(ch.name)}</span>
            </button>
          );
        })}
      </div>

      {/* Timeline list for selected channel */}
      <div className="flex-1 overflow-y-auto px-4 py-3 space-y-2.5">
        {activeChannel && (
          <div className="flex items-center justify-between pb-1">
            <div className="min-w-0">
              <div className="text-base font-bold text-white truncate">{cleanTitle(activeChannel.name)}</div>
              <div className="text-xs text-white/50 truncate">{activeChannel.group}</div>
            </div>
            <button
              onClick={() => {
                onClose();
                onPlayChannel(activeChannel);
              }}
              className="btn-pill pill-active text-xs font-semibold px-3.5 py-2 shrink-0"
            >
              <Play size={14} fill="currentColor" /> Live ansehen
            </button>
          </div>
        )}

        {programs.length > 0 ? (
          programs.map((p) => {
            const isNow = p.startMs <= nowMs && p.endMs > nowMs;
            const isFuture = p.startMs > nowMs;
            const remKey = `${activeChannel?.id}_${p.id}`;
            const hasReminder = reminders.has(remKey);
            const pct = isNow ? Math.min(100, Math.max(0, ((nowMs - p.startMs) / Math.max(1, p.endMs - p.startMs)) * 100)) : 0;
            return (
              <div
                key={p.id}
                className={`rounded-2xl border p-3.5 space-y-1.5 ${
                  isNow ? 'bg-white/12 border-white/25' : 'bg-white/5 border-white/10'
                }`}
              >
                <div className="flex items-start justify-between gap-3">
                  <div className="min-w-0 flex-1">
                    <div className="flex items-center gap-2">
                      <span className="text-xs font-mono text-white/65">
                        {fmtTime(p.startMs)} – {fmtTime(p.endMs)}
                      </span>
                      {isNow && (
                        <span className="px-2 py-0.5 rounded-full bg-rose-500 text-white text-[10px] font-bold uppercase">
                          Live
                        </span>
                      )}
                    </div>
                    <div className="text-sm font-semibold text-white mt-0.5">{p.title}</div>
                    {p.description && <p className="text-xs text-white/60 line-clamp-2 mt-0.5">{p.description}</p>}
                  </div>
                  {isFuture && activeChannel && (
                    <button
                      onClick={() => onToggleReminder(activeChannel, p)}
                      aria-label="Erinnerung"
                      className={`w-9 h-9 rounded-full border flex items-center justify-center shrink-0 active:scale-95 ${
                        hasReminder
                          ? 'bg-amber-400/20 border-amber-400/50 text-amber-300'
                          : 'bg-white/8 border-white/15 text-white/70'
                      }`}
                      title="5 Minuten vorher erinnern"
                    >
                      {hasReminder ? <BellRing size={16} /> : <Bell size={16} />}
                    </button>
                  )}
                  {p.endMs <= nowMs && activeChannel?.tvArchive && onPlayCatchup && (
                    <button
                      onClick={() => {
                        onClose();
                        onPlayCatchup(activeChannel, p);
                      }}
                      className="px-3 py-1.5 rounded-full bg-sky-500/20 border border-sky-400/40 text-sky-300 text-xs font-semibold flex items-center gap-1.5 shrink-0 active:scale-95"
                    >
                      <RotateCcw size={13} /> Nachholen
                    </button>
                  )}
                </div>
                {isNow && (
                  <div className="h-1 rounded-full bg-white/15 overflow-hidden">
                    <div className="h-full bg-white" style={{ width: `${Math.round(pct)}%` }} />
                  </div>
                )}
              </div>
            );
          })
        ) : (
          <div className="glass rounded-2xl p-6 text-center text-sm text-white/55">
            Für diesen Sender liegen aktuell keine EPG-Programmdaten vor.
          </div>
        )}
      </div>
    </div>
  );
};
