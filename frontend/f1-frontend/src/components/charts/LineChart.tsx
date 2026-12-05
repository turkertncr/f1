import { useState } from 'react';
import { useElementWidth } from '../../hooks/useElementWidth';
import { niceTicks } from './scale';

export interface LineSeries {
    key: string;
    name: string;
    /** One value per x label; null leaves a gap. */
    values: (number | null)[];
    color: string;
}

interface Props {
    series: LineSeries[];
    /** Short axis labels, one per point. */
    xLabels: string[];
    /** Longer labels for the tooltip header; defaults to xLabels. */
    xTitles?: string[];
    ariaLabel: string;
    height?: number;
    yMin?: number;
    formatY?: (v: number) => string;
    formatTip?: (v: number) => string;
}

const M = { t: 10, r: 14, b: 26, l: 40 };

/** Multi-series line chart with a crosshair tooltip. */
export default function LineChart({ series, xLabels, xTitles, ariaLabel, height = 280, yMin, formatY = String, formatTip }: Props) {
    const [ref, width] = useElementWidth<HTMLDivElement>();
    const [hover, setHover] = useState<number | null>(null);
    const tip = formatTip ?? formatY;

    const n = xLabels.length;
    const all = series.flatMap(s => s.values).filter((v): v is number => v != null);
    const ticks = niceTicks(yMin ?? (all.length ? Math.min(...all) : 0), all.length ? Math.max(...all) : 1);
    const y0 = ticks[0];
    const y1 = ticks[ticks.length - 1];
    const plotW = Math.max(0, width - M.l - M.r);
    const plotH = height - M.t - M.b;
    const X = (i: number) => M.l + (n > 1 ? (i / (n - 1)) * plotW : plotW / 2);
    const Y = (v: number) => M.t + (1 - (v - y0) / ((y1 - y0) || 1)) * plotH;

    // Show every k-th x label so they stay ~44px apart; always show the last one
    const every = Math.max(1, Math.ceil(n / Math.max(2, Math.floor(plotW / 44))));
    const showLabel = (i: number) => i === n - 1 || (i % every === 0 && n - 1 - i >= every * 0.7);

    const pathFor = (values: (number | null)[]) => {
        let d = '';
        let pen = false;
        values.forEach((v, i) => {
            if (v == null) { pen = false; return; }
            d += `${pen ? 'L' : 'M'}${X(i).toFixed(1)} ${Y(v).toFixed(1)}`;
            pen = true;
        });
        return d;
    };

    const lastIndex = (values: (number | null)[]) => {
        for (let i = values.length - 1; i >= 0; i--) if (values[i] != null) return i;
        return -1;
    };

    const hoverRows = hover == null ? [] : series
        .filter(s => s.values[hover] != null)
        .map(s => ({ s, v: s.values[hover] as number }))
        .sort((a, b) => b.v - a.v);
    const tipX = hover == null ? 0 : X(hover);
    const flip = tipX > width - 180;

    return (
        <div>
            {series.length > 1 && (
                <div className="legend mb-2">
                    {series.map(s => <span key={s.key}><i style={{ backgroundColor: s.color }} />{s.name}</span>)}
                </div>
            )}
            <div ref={ref} className="relative w-full" style={{ height }}>
                {width > 0 && n > 0 && (
                    <svg
                        width={width}
                        height={height}
                        role="img"
                        aria-label={ariaLabel}
                        className="block overflow-visible"
                        onPointerMove={(e) => {
                            const rx = e.clientX - e.currentTarget.getBoundingClientRect().left;
                            const i = Math.round(((rx - M.l) / (plotW || 1)) * (n - 1));
                            setHover(Math.max(0, Math.min(n - 1, i)));
                        }}
                        onPointerLeave={() => setHover(null)}
                    >
                        {ticks.map((t, i) => (
                            <g key={t}>
                                <line x1={M.l} x2={width - M.r} y1={Y(t)} y2={Y(t)} stroke={i === 0 ? 'var(--baseline)' : 'var(--grid)'} shapeRendering="crispEdges" />
                                <text x={M.l - 8} y={Y(t)} textAnchor="end" dominantBaseline="middle" fill="var(--ink-3)" fontSize={11} className="tabular-nums">
                                    {formatY(t)}
                                </text>
                            </g>
                        ))}

                        {xLabels.map((label, i) => showLabel(i) && (
                            <text key={i} x={X(i)} y={height - 8} textAnchor="middle" fill="var(--ink-3)" fontSize={11}>
                                {label}
                            </text>
                        ))}

                        {series.map(s => (
                            <path key={s.key} d={pathFor(s.values)} fill="none" stroke={s.color} strokeWidth={2} strokeLinejoin="round" strokeLinecap="round" />
                        ))}

                        {series.map(s => {
                            const i = lastIndex(s.values);
                            return i >= 0 && (
                                <circle key={`end-${s.key}`} cx={X(i)} cy={Y(s.values[i] as number)} r={4} fill={s.color} stroke="var(--surface)" strokeWidth={2} />
                            );
                        })}

                        {hover != null && (
                            <g pointerEvents="none">
                                <line x1={X(hover)} x2={X(hover)} y1={M.t} y2={M.t + plotH} stroke="var(--baseline)" />
                                {hoverRows.map(({ s, v }) => (
                                    <circle key={`h-${s.key}`} cx={X(hover)} cy={Y(v)} r={4.5} fill={s.color} stroke="var(--surface)" strokeWidth={2} />
                                ))}
                            </g>
                        )}

                        {/* Transparent layer so the whole plot area receives pointer events */}
                        <rect x={M.l} y={0} width={plotW} height={height} fill="transparent" />
                    </svg>
                )}

                {hover != null && hoverRows.length > 0 && (
                    <div className="tooltip" style={{ top: M.t, ...(flip ? { right: width - tipX + 14 } : { left: tipX + 14 }) }}>
                        <div className="tip-head">{(xTitles ?? xLabels)[hover]}</div>
                        {hoverRows.map(({ s, v }) => (
                            <div key={s.key} className="tip-row"><i style={{ backgroundColor: s.color }} /><span>{s.name}</span><b>{tip(v)}</b></div>
                        ))}
                    </div>
                )}
            </div>
        </div>
    );
}
