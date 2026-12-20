import React, { useLayoutEffect, useRef, useState } from 'react';
export function visibleRange(count: number, height: number, scroll: number, rowHeight: number) {
  const start = Math.max(0, Math.floor(scroll / rowHeight) - 4);
  return { start, end: Math.min(count, Math.ceil((scroll + height) / rowHeight) + 4) };
}
export function VirtualList<T>({ items, rowHeight, render, className = '', listKey = '', initialIndex = 0 }: {
  items: T[]; rowHeight: number; render: (item: T, index: number) => React.ReactNode; className?: string; listKey?: string; initialIndex?: number;
}) {
  const ref = useRef<HTMLDivElement>(null);
  const pendingFocus = useRef<{ index: number; column: number } | null>(null);
  const [viewport, setViewport] = useState({ height: 600, scroll: 0 });
  useLayoutEffect(() => {
    const el = ref.current;
    if (!el) return;
    el.scrollTop = Math.max(0, initialIndex) * rowHeight;
    const update = () => setViewport({ height: el.clientHeight, scroll: el.scrollTop });
    const observer = new ResizeObserver(update);
    observer.observe(el); update();
    return () => observer.disconnect();
  }, [listKey]);
  useLayoutEffect(() => {
    const pending = pendingFocus.current;
    if (!pending) return;
    const buttons = ref.current?.querySelector(`[data-row-index="${pending.index}"]`)?.querySelectorAll<HTMLElement>('button, [tabindex="0"]');
    const target = buttons?.[pending.column] ?? buttons?.[0];
    if (target) { target.focus({ preventScroll: true }); pendingFocus.current = null; }
  }, [viewport]);
  const { start, end } = visibleRange(items.length, viewport.height, viewport.scroll, rowHeight);
  return <div ref={ref} data-virtual-list className={className} style={{ overflowY: 'auto', minHeight: 0 }}
    onScroll={e => setViewport({ height: e.currentTarget.clientHeight, scroll: e.currentTarget.scrollTop })}
    onKeyDown={e => {
      if (e.key !== 'ArrowUp' && e.key !== 'ArrowDown') return;
      const target = e.target as HTMLElement;
      const row = target.closest<HTMLElement>('[data-row-index]');
      if (!row) return;
      const current = pendingFocus.current?.index ?? Number(row.dataset['rowIndex']);
      const next = current + (e.key === 'ArrowDown' ? 1 : -1);
      if (next < 0 || next >= items.length) return;
      e.preventDefault(); e.stopPropagation();
      const controls = Array.from(row.querySelectorAll<HTMLElement>('button, [tabindex="0"]'));
      const column = Math.max(0, controls.indexOf(target));
      pendingFocus.current = { index: next, column };
      const el = ref.current!;
      const top = next * rowHeight;
      if (top < el.scrollTop) el.scrollTop = top;
      if (top + rowHeight > el.scrollTop + el.clientHeight) el.scrollTop = top + rowHeight - el.clientHeight;
      setViewport({ height: el.clientHeight, scroll: el.scrollTop });
    }}>
    <div style={{ height: items.length * rowHeight, position: 'relative' }}>
      {items.slice(start, end).map((item, offset) => <div key={start + offset} data-row-index={start + offset}
        style={{ position: 'absolute', top: (start + offset) * rowHeight, height: rowHeight, left: 0, right: 0, paddingBottom: 4 }}>{render(item, start + offset)}</div>)}
    </div>
  </div>;
}
