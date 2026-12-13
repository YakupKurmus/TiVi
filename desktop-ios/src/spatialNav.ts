import { useEffect } from 'react';

export type NavDirection = 'up' | 'down' | 'left' | 'right';

function isVisible(el: HTMLElement): boolean {
  if (el.offsetParent === null) {
    const style = window.getComputedStyle(el);
    if (style.position !== 'fixed') return false;
  }
  const style = window.getComputedStyle(el);
  if (style.display === 'none' || style.visibility === 'hidden' || style.opacity === '0') {
    return false;
  }
  const r = el.getBoundingClientRect();
  return r.width > 1 && r.height > 1;
}

function getFocusableElements(root: ParentNode): HTMLElement[] {
  const nodes = Array.from(
    root.querySelectorAll<HTMLElement>(
      'button:not([disabled]):not([tabindex="-1"]), a[href]:not([tabindex="-1"]), input:not([disabled]):not([type="hidden"]):not([tabindex="-1"]), select:not([disabled]):not([tabindex="-1"]), [data-dpad="true"]:not([tabindex="-1"])'
    )
  );
  return nodes.filter((el) => {
    if (el.getAttribute('aria-hidden') === 'true') return false;
    return isVisible(el);
  });
}

function findNextElement(current: HTMLElement, dir: NavDirection, candidates: HTMLElement[]): HTMLElement | null {
  const curRect = current.getBoundingClientRect();
  const cx = curRect.left + curRect.width / 2;
  const cy = curRect.top + curRect.height / 2;

  let best: HTMLElement | null = null;
  let bestScore = Infinity;

  for (const el of candidates) {
    if (el === current) continue;
    const r = el.getBoundingClientRect();
    const tx = r.left + r.width / 2;
    const ty = r.top + r.height / 2;
    const dx = tx - cx;
    const dy = ty - cy;

    let primary = 0;
    let secondary = 0;
    let overlapping = false;

    if (dir === 'right') {
      if (dx <= 4) continue;
      primary = dx;
      secondary = Math.abs(dy);
      overlapping = r.top < curRect.bottom && r.bottom > curRect.top;
    } else if (dir === 'left') {
      if (dx >= -4) continue;
      primary = -dx;
      secondary = Math.abs(dy);
      overlapping = r.top < curRect.bottom && r.bottom > curRect.top;
    } else if (dir === 'down') {
      if (dy <= 4) continue;
      primary = dy;
      secondary = Math.abs(dx);
      overlapping = r.left < curRect.right && r.right > curRect.left;
    } else {
      if (dy >= -4) continue;
      primary = -dy;
      secondary = Math.abs(dx);
      overlapping = r.left < curRect.right && r.right > curRect.left;
    }

    // Strongly favor elements aligned along the travel axis (overlapping projection),
    // like moving directly up/down inside a sidebar or jumping across to the adjacent pane.
    const sameZone =
      current.dataset.navZone && el.dataset.navZone && current.dataset.navZone === el.dataset.navZone;
    const score =
      primary +
      secondary * (overlapping ? 0.65 : 2.8) +
      (sameZone && (dir === 'up' || dir === 'down') ? -120 : 0);

    if (score < bestScore) {
      bestScore = score;
      best = el;
    }
  }
  return best;
}

/**
 * Dedicated 2D Spatial Navigation (D-Pad Focus Engine).
 * Enables full remote-control navigation (Up/Down/Left/Right/Enter/Back)
 * across sidebars, group lists, virtualized channel lists, EPG grids, and VOD shelves.
 */
export function useSpatialNavigation(enabled: boolean, onBack?: () => void) {
  useEffect(() => {
    if (!enabled) return;

    const enableDpadMode = () => document.body.classList.add('dpad-mode');
    const disableDpadMode = () => document.body.classList.remove('dpad-mode');

    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.metaKey || e.ctrlKey || e.altKey) return;

      const dirMap: Record<string, NavDirection> = {
        ArrowUp: 'up',
        ArrowDown: 'down',
        ArrowLeft: 'left',
        ArrowRight: 'right'
      };
      const dir = dirMap[e.key];
      const active = document.activeElement as HTMLElement | null;
      const isTyping = !!active && (active.tagName === 'INPUT' || active.tagName === 'TEXTAREA' || active.tagName === 'SELECT');

      if (e.key === 'Escape' || e.key === 'GoBack' || e.key === 'BrowserBack') {
        if (isTyping) {
          active?.blur();
          return;
        }
        if (onBack) {
          e.preventDefault();
          enableDpadMode();
          onBack();
        }
        return;
      }

      if (!dir) return;

      // Inside text inputs, keep Left/Right for caret movement
      if (isTyping && (dir === 'left' || dir === 'right')) return;

      enableDpadMode();
      const candidates = getFocusableElements(document);
      if (!candidates.length) return;

      if (!active || active === document.body || !candidates.includes(active)) {
        e.preventDefault();
        const preferred =
          document.querySelector<HTMLElement>('[data-nav-initial="true"]') ||
          document.querySelector<HTMLElement>('.pill-active') ||
          candidates[0];
        preferred?.focus({ preventScroll: false });
        preferred?.scrollIntoView({ block: 'nearest', inline: 'nearest' });
        return;
      }

      const next = findNextElement(active, dir, candidates);
      if (next) {
        e.preventDefault();
        next.focus({ preventScroll: false });
        next.scrollIntoView({ block: 'nearest', inline: 'nearest' });
      }
    };

    window.addEventListener('keydown', handleKeyDown);
    window.addEventListener('mousemove', disableDpadMode, { passive: true });
    window.addEventListener('pointerdown', disableDpadMode, { passive: true });

    return () => {
      window.removeEventListener('keydown', handleKeyDown);
      window.removeEventListener('mousemove', disableDpadMode);
      window.removeEventListener('pointerdown', disableDpadMode);
    };
  }, [enabled, onBack]);
}
