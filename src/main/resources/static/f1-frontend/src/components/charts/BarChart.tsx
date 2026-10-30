import { useState } from 'react';
import { useElementWidth } from '../../hooks/useElementWidth';

export interface BarItem {
    key: string;
    label: string;
    value: number;
    /** Text at the bar tip; defaults to format(value). */
    valueLabel?: string;
    /** Bar fill; defaults to the first chart series color. */
    color?: string;
    /** Extra tooltip rows: [label, value]. */
    tip?: [string, string][];
}

interface Props {
    items: BarItem[];
    ariaLabel: string;
    valueTitle?: string;
    format?: (v: number) => string;
    labelWidth?: number;
}

const ROW = 28;
const THICK = 16;
const R = 4;
const PAD = 4;
const RIGHT = 56;

/** Horizontal bar chart: square at the baseline, 4px rounded tip, value label at the tip. */
export default function BarChart({ items, ariaLabel, valueTitle = 'Value', format = String, labelWidth = 104 }: Props) {
    const [ref, width] = useElementWidth<HTMLDivElement>();
    const [hover, setHover] = useState<number | null>(null);

    const height = PAD * 2 + ROW * items.length;
    const max = Math.max(1e-9, ...items.map(d => d.value));
    const plotW = Math.max(0, width - labelWidth - RIGHT);
    const barLen = (v: number) => Math.max(R + 1, (v / max) * plotW);

    const hovered = hover != null ? items[hover] : null;
    const tipX = hovered ? labelWidth + barLen(hovered.value) + 14 : 0;
    const flip = tipX > width - 170;

    return (
        <div ref={ref} className="relative w-full">
            {width > 0 && (
                <svg width={width} height={height} role="img" aria-label={ariaLabel} className="block overflow-visible">
                    <line x1={labelWidth} x2={labelWidth} y1={PAD} y2={height - PAD} stroke="var(--baseline)" shapeRendering="crispEdges" />
                    {items.map((d, i) => {
                        const y = PAD + i * ROW + (ROW - THICK) / 2;
                        const len = barLen(d.value);
                        const path = `M${labelWidth} ${y}h${len - R}a${R} ${R} 0 0 1 ${R} ${R}v${THICK - 2 * R}a${R} ${R} 0 0 1 -${R} ${R}h-${len - R}z`;
                        return (
                            <g key={d.key} opacity={hover == null || hover === i ? 1 : 0.35}>
                                <path d={path} fill={d.color ?? 'var(--series-1)'} />
                                <text x={labelWidth - 10} y={y + THICK / 2} textAnchor="end" dominantBaseline="middle" fill="var(--ink-2)" fontSize={12}>
                                    {d.label}
                                </text>
                                <text x={labelWidth + len + 6} y={y + THICK / 2} dominantBaseline="middle" fill="var(--ink-2)" fontSize={12} className="tabular-nums">
                                    {d.valueLabel ?? format(d.value)}
                                </text>
                            </g>
                        );
                    })}
                    {items.map((d, i) => (
                        <rect
                            key={`hit-${d.key}`}
                            x={0} y={PAD + i * ROW} width={width} height={ROW}
                            fill="transparent"
                            onPointerEnter={() => setHover(i)}
                            onPointerLeave={() => setHover(null)}
                        />
                    ))}
                </svg>
            )}

            {hovered && (
                <div
                    className="tooltip"
                    style={{
                        top: PAD + (hover as number) * ROW - 6,
                        ...(flip ? { right: Math.max(0, width - tipX + 28) } : { left: tipX }),
                    }}
                >
                    <div className="tip-head">{hovered.label}</div>
                    <div className="tip-row"><span>{valueTitle}</span><b>{hovered.valueLabel ?? format(hovered.value)}</b></div>
                    {hovered.tip?.map(([k, v]) => (
                        <div key={k} className="tip-row"><span>{k}</span><b>{v}</b></div>
                    ))}
                </div>
            )}
        </div>
    );
}
