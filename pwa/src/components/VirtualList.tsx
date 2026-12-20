import React, { useEffect, useRef } from 'react';
import { useVirtualizer } from '@tanstack/react-virtual';

interface VirtualListProps<T> {
  items: T[];
  estimateSize: number;
  overscan?: number;
  gap?: number;
  className?: string;
  scrollToIndex?: number;
  empty?: React.ReactNode;
  getItemKey?: (item: T, index: number) => string | number;
  renderItem: (item: T, index: number) => React.ReactNode;
}

/**
 * High-performance virtualized list powered by TanStack Virtual.
 * Only renders rows visible inside the viewport (smooth scrolling for 50,000+ channels & EPG rows).
 */
export function VirtualList<T>({
  items,
  estimateSize,
  overscan = 8,
  gap = 4,
  className = '',
  scrollToIndex,
  empty,
  getItemKey,
  renderItem
}: VirtualListProps<T>) {
  const parentRef = useRef<HTMLDivElement | null>(null);

  const rowVirtualizer = useVirtualizer({
    count: items.length,
    getScrollElement: () => parentRef.current,
    estimateSize: () => estimateSize + gap,
    overscan,
    getItemKey: getItemKey ? (index) => getItemKey(items[index], index) : undefined
  });

  useEffect(() => {
    if (scrollToIndex != null && scrollToIndex >= 0 && scrollToIndex < items.length) {
      rowVirtualizer.scrollToIndex(scrollToIndex, { align: 'auto' });
    }
  }, [scrollToIndex, items.length, rowVirtualizer]);

  if (items.length === 0) {
    return <div className={className}>{empty}</div>;
  }

  return (
    <div ref={parentRef} className={`overflow-y-auto ${className}`}>
      <div
        style={{
          height: `${rowVirtualizer.getTotalSize()}px`,
          width: '100%',
          position: 'relative'
        }}
      >
        {rowVirtualizer.getVirtualItems().map((virtualRow) => {
          const item = items[virtualRow.index];
          return (
            <div
              key={virtualRow.key}
              data-index={virtualRow.index}
              style={{
                position: 'absolute',
                top: 0,
                left: 0,
                width: '100%',
                height: `${estimateSize}px`,
                transform: `translateY(${virtualRow.start}px)`
              }}
            >
              {renderItem(item, virtualRow.index)}
            </div>
          );
        })}
      </div>
    </div>
  );
}
