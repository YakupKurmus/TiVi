import { useEffect } from 'react';
export interface FocusRect { left: number; top: number; width: number; height: number }
export function focusScore(from: FocusRect, to: FocusRect, key: string): number {
  const dx = to.left + to.width / 2 - from.left - from.width / 2;
  const dy = to.top + to.height / 2 - from.top - from.height / 2;
  const horizontal = key === 'ArrowLeft' || key === 'ArrowRight';
  const primary = horizontal ? dx : dy;
  const positive = key === 'ArrowRight' || key === 'ArrowDown';
  if ((positive ? primary : -primary) < 1) return Infinity;
  const overlap = horizontal
    ? Math.min(from.top + from.height, to.top + to.height) - Math.max(from.top, to.top)
    : Math.min(from.left + from.width, to.left + to.width) - Math.max(from.left, to.left);
  return Math.abs(primary) + Math.abs(horizontal ? dy : dx) * 3 + (overlap <= 0 ? 10000 : 0);
}
export function useSpatialNavigation(enabled = true) {
  useEffect(() => {
    if (!enabled) return;
    const handler = (event: KeyboardEvent) => {
      if (event.defaultPrevented || event.ctrlKey || event.metaKey || event.altKey || !event.key.startsWith('Arrow')) return;
      const active = document.activeElement as HTMLElement | null;
      if (active && (['INPUT', 'TEXTAREA', 'SELECT'].includes(active.tagName) || active.isContentEditable)) return;
      const dialogs = Array.from(document.querySelectorAll<HTMLElement>('[role="dialog"]')).filter(el => el.getClientRects().length);
      const scope = dialogs.at(-1) ?? document;
      const candidates = Array.from(scope.querySelectorAll<HTMLElement>('button:not(:disabled), a[href], [tabindex="0"], input, select')).filter(el => el.getClientRects().length && el.getBoundingClientRect().width > 0);
      if (!active || !candidates.includes(active)) {
        const first = candidates.find(el => el.closest('[data-virtual-list]')) ?? candidates[0];
        first?.focus();
        event.preventDefault();
        return;
      }
      const rect = active.getBoundingClientRect();
      const next = candidates.filter(el => el !== active).map(el => ({ el, score: focusScore(rect, el.getBoundingClientRect(), event.key) })).sort((a,b) => a.score - b.score)[0];
      event.preventDefault();
      if (next && Number.isFinite(next.score)) { next.el.focus(); next.el.scrollIntoView({ block: 'nearest', inline: 'nearest' }); }
    };
    window.addEventListener('keydown', handler);
    return () => window.removeEventListener('keydown', handler);
  }, [enabled]);
}
export function nextChannel(channels: readonly { id: string }[], id: string | undefined, delta: number): number {
  if (!channels.length) return -1;
  const index = Math.max(0, channels.findIndex(ch => ch.id === id));
  return ((index + delta) % channels.length + channels.length) % channels.length;
}
