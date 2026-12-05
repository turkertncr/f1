import { useCallback, useRef, useState } from 'react';

/**
 * Tracks an element's rendered width so SVG charts can draw at real pixel
 * size (crisp 1px gridlines, text that doesn't scale with the chart).
 * Uses a callback ref, so it also works for elements that mount later.
 */
export function useElementWidth<T extends HTMLElement>() {
    const [width, setWidth] = useState(0);
    const observer = useRef<ResizeObserver | null>(null);

    const ref = useCallback((el: T | null) => {
        observer.current?.disconnect();
        observer.current = null;
        if (!el) return;
        const ro = new ResizeObserver(([entry]) => setWidth(Math.round(entry.contentRect.width)));
        ro.observe(el);
        observer.current = ro;
    }, []);

    return [ref, width] as const;
}
