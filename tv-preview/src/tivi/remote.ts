import { useEffect, useRef } from 'react';

export type Press = 'short' | 'double' | 'long';
export const LONG_PRESS_MS = 500;
export const DOUBLE_PRESS_MS = 300;

/** Remote keys arrive under several names; every state machine works with one name per button. */
export function remoteKey(key: string): string {
  if (key === 'Backspace' || key === 'GoBack' || key === 'BrowserBack') return 'Escape';
  if (key === 'Select' || key === 'Accept') return 'Enter';
  return key;
}

/**
 * Turns raw key down/up into short, double and long presses.
 * A long press fires while the key is still held and never adds a short press on release.
 * A key that listens for double presses delays its short press until the double window ends.
 */
export function createPressEngine(onPress: (key: string, press: Press) => void, wantsDouble: (key: string) => boolean = () => false) {
  const held = new Map<string, { timer: ReturnType<typeof setTimeout>; long: boolean }>();
  const waiting = new Map<string, ReturnType<typeof setTimeout>>();
  return {
    isHeld: (key: string) => held.has(key),
    down(key: string) {
      if (held.has(key)) return;
      const prior = waiting.get(key);
      const state = { long: false, timer: setTimeout(() => { state.long = true; onPress(key, 'long'); }, LONG_PRESS_MS) };
      // A second key-down reserves the first tap; its short callback must not fire while holding the second tap.
      if (prior) clearTimeout(prior);
      held.set(key, state);
    },
    up(key: string) {
      const state = held.get(key);
      if (!state) return;
      held.delete(key);
      clearTimeout(state.timer);
      if (state.long) { waiting.delete(key); return; }
      const first = waiting.get(key);
      if (first) { clearTimeout(first); waiting.delete(key); onPress(key, 'double'); }
      else if (wantsDouble(key)) waiting.set(key, setTimeout(() => { waiting.delete(key); onPress(key, 'short'); }, DOUBLE_PRESS_MS));
      else onPress(key, 'short');
    },
    dispose() {
      held.forEach(s => clearTimeout(s.timer)); held.clear();
      waiting.forEach(t => clearTimeout(t)); waiting.clear();
    },
  };
}

/**
 * Captures the keys `wants` claims and reports them as presses. Keys it does not claim keep
 * their normal behaviour, so lists and menus still move focus on key down.
 */
export function useRemotePresses(enabled: boolean, wants: (key: string, event: KeyboardEvent) => boolean,
  onPress: (key: string, press: Press) => void, wantsDouble: (key: string) => boolean = () => false) {
  const latest = useRef({ wants, onPress, wantsDouble });
  latest.current = { wants, onPress, wantsDouble };
  useEffect(() => {
    if (!enabled) return;
    const engine = createPressEngine((k, p) => latest.current.onPress(k, p), k => latest.current.wantsDouble(k));
    const down = (e: KeyboardEvent) => {
      if (e.ctrlKey || e.metaKey || e.altKey) return;
      const key = remoteKey(e.key);
      const held = engine.isHeld(key);
      if (!held && !latest.current.wants(key, e)) return;
      e.preventDefault(); e.stopPropagation();
      if (!held) engine.down(key);
    };
    const up = (e: KeyboardEvent) => {
      const key = remoteKey(e.key);
      if (!engine.isHeld(key)) return;
      e.preventDefault(); e.stopPropagation();
      engine.up(key);
    };
    window.addEventListener('keydown', down, true);
    window.addEventListener('keyup', up, true);
    return () => { window.removeEventListener('keydown', down, true); window.removeEventListener('keyup', up, true); engine.dispose(); };
  }, [enabled]);
}

export const isTyping = (el: EventTarget | null) => {
  const node = el as HTMLElement | null;
  return !!node && (['INPUT', 'TEXTAREA', 'SELECT'].includes(node.tagName) || node.isContentEditable);
};
