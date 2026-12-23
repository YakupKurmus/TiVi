import React, { useState } from 'react';
import { Lock, X } from 'lucide-react';

interface Props {
  title: string;
  expectedPin: string;
  onSuccess: () => void;
  onClose: () => void;
}

export const PinModal: React.FC<Props> = ({ title, expectedPin, onSuccess, onClose }) => {
  const [pin, setPin] = useState('');
  const [err, setErr] = useState(false);

  const pressDigit = (d: string) => {
    setErr(false);
    const next = pin + d;
    if (next.length >= 4) {
      if (next === expectedPin) {
        onSuccess();
      } else {
        setErr(true);
        setPin('');
      }
    } else {
      setPin(next);
    }
  };

  return (
    <div className="fixed inset-0 z-50 bg-black/80 backdrop-blur-2xl flex items-center justify-center p-6">
      <div className="glass-strong rounded-3xl w-full max-w-xs p-5 space-y-4 text-center border border-white/15">
        <div className="flex items-center justify-between">
          <span className="flex items-center gap-2 text-sm font-bold text-white">
            <Lock size={16} className="text-amber-400" /> {title}
          </span>
          <button onClick={onClose} aria-label="Schließen" className="p-1 text-white/60 hover:text-white">
            <X size={18} />
          </button>
        </div>

        <p className="text-xs text-white/60">
          {err ? 'Falsche PIN – bitte erneut versuchen.' : '4-stellige Kindersicherungs-PIN eingeben'}
        </p>

        <div className="flex justify-center gap-3 py-1">
          {[0, 1, 2, 3].map((i) => (
            <div
              key={i}
              className={`w-3.5 h-3.5 rounded-full border transition-colors ${
                pin.length > i
                  ? 'bg-white border-white'
                  : err
                  ? 'border-rose-400 bg-rose-400/20'
                  : 'border-white/30 bg-white/10'
              }`}
            />
          ))}
        </div>

        <div className="grid grid-cols-3 gap-2.5 pt-1">
          {['1', '2', '3', '4', '5', '6', '7', '8', '9', '', '0', '⌫'].map((key, idx) =>
            key === '' ? (
              <div key={idx} />
            ) : (
              <button
                key={key}
                onClick={() => (key === '⌫' ? setPin((p) => p.slice(0, -1)) : pressDigit(key))}
                className="h-12 rounded-2xl bg-white/10 hover:bg-white/18 text-lg font-semibold text-white active:scale-95 transition-transform"
              >
                {key}
              </button>
            )
          )}
        </div>
      </div>
    </div>
  );
};
