import { useEffect, useState, useMemo, useCallback, useRef } from 'react';
import { X, Trash2 } from 'lucide-react';
import { getCarData, getDelta } from '../services/api';
import ComparativeTrackMap, { type TrackLap } from './TrackDashboard';
import type {Driver, CarData, TimedLap, Delta} from '../types';
import { Card, CardHeader, ColorSwatch, LoadingState, Spinner } from './ui';
import { formatLapTime } from './charts/scale';

// ── Types ────────────────────────────────────────────────────────────────────
export interface ComparisonEntry {
    selectionId: string;
    driver: Driver;
    lap: TimedLap;
    color: string;
}

interface Props {
    sessionKey: string;
    entries: ComparisonEntry[];
    onRemoveEntry: (selectionId: string, lapNumber: number) => void;
    onClearAll: () => void;
    onColorChange: (selectionId: string, newColor: string) => void;
    readOnly?: boolean;
    /** Lets colors be changed even when readOnly hides remove / clear. Defaults to !readOnly. */
    allowColorChange?: boolean;
}

interface EntryCarData {
    carData: CarData[];
    loading: boolean;
}

// ── Telemetry Chart ──────────────────────────────────────────────────────────
interface Series {
    id: string;
    data: number[];
    color: string;
    label: string;
}

interface ChartProps {
    series: Series[];
    label: string;
    unit?: string;
    min?: number;
    max?: number;
    boolean?: boolean;
    height?: number;
    hoveredPct?: number | null;
    onHover?: (pct: number | null) => void;
    sub?: string;
    /** Formats values in the tooltip and axis labels. Defaults to whole numbers. */
    format?: (v: number) => string;
}

function TelemetryChart({ series, label, unit = '', min, max, boolean: isBool, height, hoveredPct, onHover, sub, format }: ChartProps) {
    if (series.length === 0 || series.every(s => s.data.length === 0)) return null;

    let globalMin = min;
    let globalMax = max;

    if (globalMin === undefined || globalMax === undefined) {
        const allValues: number[] = [];
        series.forEach(s => allValues.push(...s.data));
        if (allValues.length > 0) {
            if (globalMin === undefined) globalMin = Math.min(...allValues);
            if (globalMax === undefined) globalMax = Math.max(...allValues);
        } else {
            globalMin = 0;
            globalMax = 100;
        }
    }

    const lo = globalMin;
    const hi = globalMax;
    const range = (hi - lo) || 1;

    const W = 800;
    const renderedH = isBool ? 48 : (height ?? 160);
    const H = isBool ? 60 : renderedH + 20;
    const pad = 8;
    const unitText = unit ? ` ${unit}` : '';
    const fmt = format ?? ((v: number) => v.toFixed(0));

    return (
        <Card>
            <CardHeader title={label} sub={sub} />

            <div className="relative border-l border-b border-baseline">
                {!isBool && (
                    <div className="absolute inset-0 flex flex-col justify-between py-[8px] pointer-events-none">
                        <div className="w-full h-px bg-grid" />
                        <div className="w-full h-px bg-grid" />
                        <div className="w-full h-px bg-grid" />
                    </div>
                )}

                <svg viewBox={`0 0 ${W} ${H}`} className="relative block w-full overflow-visible" style={{ height: renderedH }} preserveAspectRatio="none">
                    {series.map(s => {
                        if (s.data.length === 0) return null;
                        const pts = s.data.map((v, i) => {
                            const x = pad + (i / (s.data.length - 1)) * (W - pad * 2);
                            const y = H - pad - ((v - lo) / range) * (H - pad * 2);
                            return `${x},${y}`;
                        });
                        return (
                            <polyline
                                key={s.id}
                                points={pts.join(' ')}
                                fill="none"
                                stroke={s.color}
                                strokeWidth={1.5}
                                vectorEffect="non-scaling-stroke"
                                strokeLinejoin="round"
                                strokeLinecap="round"
                            />
                        );
                    })}

                    {hoveredPct != null && (
                        <line
                            x1={pad + hoveredPct * (W - pad * 2)}
                            y1={0}
                            x2={pad + hoveredPct * (W - pad * 2)}
                            y2={H}
                            stroke="var(--baseline)"
                            strokeWidth="1"
                            vectorEffect="non-scaling-stroke"
                        />
                    )}
                </svg>

                {hoveredPct != null && !isBool && series.map(s => {
                    if (s.data.length === 0) return null;
                    const idx = Math.round(hoveredPct * (s.data.length - 1));
                    const val = s.data[idx];
                    if (val == null) return null;
                    const xPct = ((pad + (idx / (s.data.length - 1)) * (W - pad * 2)) / W) * 100;
                    const yPct = ((H - pad - ((val - lo) / range) * (H - pad * 2)) / H) * 100;
                    return (
                        <div
                            key={s.id}
                            className="absolute z-10 pointer-events-none w-2.5 h-2.5 rounded-full"
                            style={{
                                left: `${xPct}%`,
                                top: `${yPct}%`,
                                transform: 'translate(-50%, -50%)',
                                backgroundColor: s.color,
                                boxShadow: '0 0 0 2px var(--surface)',
                            }}
                        />
                    );
                })}

                <div
                    className="absolute inset-0 z-20 cursor-crosshair"
                    onMouseMove={(e) => {
                        if (!onHover) return;
                        const rect = e.currentTarget.getBoundingClientRect();
                        const x = e.clientX - rect.left;
                        const pct = Math.max(0, Math.min(1, x / rect.width));
                        onHover(pct);
                    }}
                    onMouseLeave={() => onHover && onHover(null)}
                />

                {hoveredPct != null && (
                    <div
                        className="tooltip"
                        style={{
                            left: `${hoveredPct * 100}%`,
                            top: '50%',
                            transform: `translate(${hoveredPct > 0.8 ? 'calc(-100% - 14px)' : '14px'}, -50%)`
                        }}
                    >
                        <div className="tip-head">{(hoveredPct * 100).toFixed(1)}% of lap</div>
                        {series.map(s => {
                            if (s.data.length === 0) return null;
                            const idx = Math.round(hoveredPct * (s.data.length - 1));
                            const val = s.data[idx];
                            return (
                                <div key={s.id} className="tip-row">
                                    <i style={{ backgroundColor: s.color }} />
                                    <span>{s.label}</span>
                                    <b>{isBool ? (val ? 'On' : 'Off') : (val != null ? `${fmt(val)}${unitText}` : '')}</b>
                                </div>
                            );
                        })}
                    </div>
                )}

                {!isBool && (
                    <div className="absolute inset-y-0 left-0 flex flex-col justify-between py-0.5 pl-2 pointer-events-none z-10 text-[11px] text-ink-3 tabular-nums">
                        <span>{format ? format(hi) : hi}{unitText}</span>
                        <span>{format ? format(lo) : lo}{unitText}</span>
                    </div>
                )}
            </div>
        </Card>
    );
}

// ── Sector Times Table ───────────────────────────────────────────────────────
function SectorTimesTable({ entries }: { entries: ComparisonEntry[] }) {
    const sectorCount = Math.max(...entries.map(e => e.lap.sectors?.length || 0), 0);
    if (sectorCount === 0) return null;

    const bestSectors: (number | null)[] = [];
    for (let i = 0; i < sectorCount; i++) {
        const times = entries.map(e => e.lap.sectors?.[i]).filter((t): t is number => t != null && t > 0);
        bestSectors.push(times.length > 0 ? Math.min(...times) : null);
    }

    const durations = entries.map(e => e.lap.duration);
    const bestTotal = durations.length > 0 ? Math.min(...durations) : null;

    return (
        <Card>
            <CardHeader title="Sector times" sub="Purple marks the best time in each column" />
            <div className="overflow-x-auto">
                <table className="data-table">
                    <thead>
                        <tr>
                            <th>Driver</th>
                            <th className="num">Lap</th>
                            {Array.from({ length: sectorCount }).map((_, i) => (
                                <th key={i} className="num">S{i + 1}</th>
                            ))}
                            <th className="num">Total</th>
                        </tr>
                    </thead>
                    <tbody>
                        {entries.map(entry => (
                            <tr key={`${entry.selectionId}-${entry.lap.lap_number}`}>
                                <td>
                                    <span className="inline-block w-2 h-2 rounded-full mr-2.5" style={{ backgroundColor: entry.color }} />
                                    <span className="font-medium">{entry.driver.name_acronym}</span>
                                </td>
                                <td className="num text-ink-3">{entry.lap.lap_number}</td>
                                {Array.from({ length: sectorCount }).map((_, i) => {
                                    const sec = entry.lap.sectors?.[i];
                                    const isBest = sec != null && sec > 0 && bestSectors[i] != null && Math.abs(sec - bestSectors[i]!) < 0.0005;
                                    return (
                                        <td key={i} className={`num ${isBest ? 'text-fastest font-semibold' : ''}`}>
                                            {sec != null && sec > 0 ? sec.toFixed(3) : '–'}
                                        </td>
                                    );
                                })}
                                <td className={`num ${bestTotal != null && Math.abs(entry.lap.duration - bestTotal) < 0.0005 ? 'text-fastest font-semibold' : ''}`}>
                                    {formatLapTime(entry.lap.duration)}
                                </td>
                            </tr>
                        ))}
                    </tbody>
                </table>
            </div>
        </Card>
    );
}

// ── Main Comparison Panel ────────────────────────────────────────────────────
export default function ComparisonPanel({ sessionKey, entries, onRemoveEntry, onClearAll, onColorChange, readOnly = false, allowColorChange }: Props) {
    const canChangeColor = allowColorChange ?? !readOnly;
    const [dataMap, setDataMap] = useState<Record<string, EntryCarData>>({});
    const [hoveredPct, setHoveredPct] = useState<number | null>(null);
    // data is null when the request for that key failed
    const [delta, setDelta] = useState<{ key: string; data: Delta | null } | null>(null);
    const fetchedKeys = useRef<Set<string>>(new Set());
    const controllersRef = useRef<Map<string, AbortController>>(new Map());

    // Abort all in-flight requests only on true unmount
    useEffect(() => {
        const controllers = controllersRef.current;
        const keys = fetchedKeys.current;
        return () => {
            controllers.forEach(c => c.abort());
            controllers.clear();
            keys.clear();
        };
    }, []);

    // Fetch car data for each entry (no cleanup — avoids aborting on dep changes)
    useEffect(() => {
        entries.forEach(entry => {
            const key = `${entry.selectionId}-${entry.lap.lap_number}`;
            if (fetchedKeys.current.has(key)) return;
            fetchedKeys.current.add(key);

            setDataMap(prev => ({ ...prev, [key]: { carData: [], loading: true } }));

            const controller = new AbortController();
            controllersRef.current.set(key, controller);

            getCarData(parseInt(sessionKey), entry.driver.driver_number, entry.lap.lap_number, controller.signal)
                .then(data => {
                    setDataMap(prev => ({ ...prev, [key]: { carData: data, loading: false } }));
                })
                .catch(() => {
                    fetchedKeys.current.delete(key);
                    setDataMap(prev => {
                        const next = { ...prev };
                        delete next[key];
                        return next;
                    });
                })
                .finally(() => {
                    controllersRef.current.delete(key);
                });
        });

        // Clean up stale keys (entries that were removed)
        const activeKeys = new Set(entries.map(e => `${e.selectionId}-${e.lap.lap_number}`));
        fetchedKeys.current.forEach(k => {
            if (!activeKeys.has(k)) {
                fetchedKeys.current.delete(k);
                const ctrl = controllersRef.current.get(k);
                if (ctrl) { ctrl.abort(); controllersRef.current.delete(k); }
                setDataMap(prev => {
                    const next = { ...prev };
                    delete next[k];
                    return next;
                });
            }
        });
    }, [entries, sessionKey]);

    // One delta request covers every selected lap; the first entry is the reference.
    // Keyed on driver/lap only, so color changes don't refetch.
    const deltaKey = useMemo(
        () => entries.map(e => `${e.driver.driver_number}-${e.lap.lap_number}`).join(','),
        [entries]
    );

    useEffect(() => {
        if (!deltaKey.includes(',')) return; // need at least two laps
        const pairs = deltaKey.split(',').map(p => p.split('-').map(Number));
        const controller = new AbortController();

        getDelta(parseInt(sessionKey), pairs.map(p => p[0]), pairs.map(p => p[1]), controller.signal)
            .then(data => setDelta({ key: `${sessionKey}:${deltaKey}`, data }))
            .catch(() => { if (!controller.signal.aborted) setDelta({ key: `${sessionKey}:${deltaKey}`, data: null }); });

        return () => controller.abort();
    }, [deltaKey, sessionKey]);

    const deltaLoading = deltaKey.includes(',') && delta?.key !== `${sessionKey}:${deltaKey}`;

    // Derive chart series
    const validEntries = useMemo(() => {
        return entries.filter(e => {
            const key = `${e.selectionId}-${e.lap.lap_number}`;
            return dataMap[key]?.carData.length > 0;
        });
    }, [entries, dataMap]);

    const makeLabel = useCallback((e: ComparisonEntry) => `${e.driver.name_acronym} L${e.lap.lap_number}`, []);

    const deltaSeries = useMemo<Series[]>(() => {
        // Ignore a response that belongs to an older selection
        if (!delta?.data || delta.key !== `${sessionKey}:${deltaKey}`) return [];
        const { reference, comparisons } = delta.data;
        const find = (driver: number, lap: number) =>
            entries.find(e => e.driver.driver_number === driver && e.lap.lap_number === lap);

        const out: Series[] = [];
        const ref = find(reference.driver_number, reference.lap_number);
        const len = Math.max(0, ...comparisons.map(c => c.deltas.length));
        if (ref && len > 0) {
            out.push({ id: 'delta-ref', color: ref.color, label: `${makeLabel(ref)} (ref)`, data: new Array(len).fill(0) });
        }
        comparisons.forEach(c => {
            const e = find(c.driver_number, c.lap_number);
            if (!e) return;
            out.push({ id: `${e.selectionId}-${e.lap.lap_number}`, color: e.color, label: makeLabel(e), data: c.deltas });
        });
        return out;
    }, [delta, deltaKey, sessionKey, entries, makeLabel]);

    // Symmetric range around zero, rounded up to the next 0.5 s
    const deltaRange = useMemo(() => {
        const maxAbs = Math.max(0, ...deltaSeries.flatMap(s => s.data.map(Math.abs)));
        return Math.max(0.5, Math.ceil(maxAbs * 2) / 2);
    }, [deltaSeries]);

    const deltaRef = deltaSeries.find(s => s.id === 'delta-ref');

    const speedSeries = useMemo(() => validEntries.map(e => ({
        id: `${e.selectionId}-${e.lap.lap_number}`, color: e.color, label: makeLabel(e),
        data: dataMap[`${e.selectionId}-${e.lap.lap_number}`].carData.map(d => d.speed ?? 0)
    })), [validEntries, dataMap, makeLabel]);

    const throttleSeries = useMemo(() => validEntries.map(e => ({
        id: `${e.selectionId}-${e.lap.lap_number}`, color: e.color, label: makeLabel(e),
        data: dataMap[`${e.selectionId}-${e.lap.lap_number}`].carData.map(d => d.throttle ?? 0)
    })), [validEntries, dataMap, makeLabel]);

    const gearSeries = useMemo(() => validEntries.map(e => ({
        id: `${e.selectionId}-${e.lap.lap_number}`, color: e.color, label: makeLabel(e),
        data: dataMap[`${e.selectionId}-${e.lap.lap_number}`].carData.map(d => d.gear ?? 0)
    })), [validEntries, dataMap, makeLabel]);

    const brakeSeries = useMemo(() => validEntries.map(e => ({
        id: `${e.selectionId}-${e.lap.lap_number}`, color: e.color, label: makeLabel(e),
        data: dataMap[`${e.selectionId}-${e.lap.lap_number}`].carData.map(d => d.brake ? 1 : 0)
    })), [validEntries, dataMap, makeLabel]);

    // Order matches the delta request: entries[0] is the reference
    const lapsForMap = useMemo<TrackLap[]>(() => entries.map(e => ({
        driver_number: e.driver.driver_number,
        lap_number: e.lap.lap_number,
        color: e.color,
        label: makeLabel(e),
    })), [entries, makeLabel]);

    // Ignore a delta that belongs to an older selection
    const deltaForMap = delta?.key === `${sessionKey}:${deltaKey}` ? delta.data : null;

    const isLoading = entries.some(e => {
        const key = `${e.selectionId}-${e.lap.lap_number}`;
        return dataMap[key]?.loading;
    }) || deltaLoading;

    return (
        <div className="flex flex-col gap-4">
            {/* Header */}
            <div className="flex flex-wrap items-center justify-between gap-3">
                <div className="flex items-center gap-3">
                    <h2 className="text-[18px] font-semibold tracking-tight">Lap comparison</h2>
                    {isLoading && <Spinner />}
                </div>
                {!readOnly && (
                    <button onClick={onClearAll} className="btn btn-sm">
                        <Trash2 className="w-3.5 h-3.5" /> Clear all
                    </button>
                )}
            </div>

            {/* Selected lap tags */}
            <div className="flex flex-wrap gap-1.5">
                {entries.map(entry => (
                    <div key={`${entry.selectionId}-${entry.lap.lap_number}`} className="chip">
                        <ColorSwatch
                            color={entry.color}
                            onChange={canChangeColor ? (c => onColorChange(entry.selectionId, c)) : undefined}
                        />
                        <span className="font-medium">{entry.driver.name_acronym}</span>
                        <span className="text-ink-3 tabular-nums">Lap {entry.lap.lap_number}</span>
                        {!readOnly && (
                            <button
                                onClick={() => onRemoveEntry(entry.selectionId, entry.lap.lap_number)}
                                aria-label="Remove lap"
                                className="p-0.5 text-ink-3 hover:text-ink cursor-pointer"
                            >
                                <X className="w-3 h-3" />
                            </button>
                        )}
                    </div>
                ))}
            </div>

            {/* Sector Times (left) + Track Map (right), above the charts */}
            <div className="flex flex-col lg:flex-row gap-4 lg:items-start">
                <div className="flex-1 min-w-0">
                    <SectorTimesTable entries={entries} />
                </div>
                <Card className="w-full lg:w-1/2 xl:w-5/12">
                    <CardHeader title="Speed dominance" sub="Track colored by the fastest selected lap at each point" />
                    <div className="h-[300px] flex items-center justify-center">
                        {validEntries.length > 0 ? (
                            <ComparativeTrackMap
                                sessionKey={parseInt(sessionKey)}
                                baseDriverNumber={validEntries[0].driver.driver_number}
                                baseLapNumber={validEntries[0].lap.lap_number}
                                laps={lapsForMap}
                                delta={deltaForMap}
                                hoveredPct={hoveredPct}
                            />
                        ) : (
                            <LoadingState label="Loading telemetry…" className="" />
                        )}
                    </div>
                </Card>
            </div>

            {/* Telemetry Charts */}
            <div className="flex flex-col gap-4">
                <TelemetryChart series={speedSeries} label="Speed" unit="km/h" min={0} max={380} height={360} hoveredPct={hoveredPct} onHover={setHoveredPct} />
                {entries.length > 1 && (
                    <TelemetryChart
                        series={deltaSeries}
                        label="Delta"
                        sub={deltaRef ? `Gap to ${deltaRef.label.replace(' (ref)', '')} — above zero is slower` : undefined}
                        unit="s"
                        min={-deltaRange}
                        max={deltaRange}
                        height={240}
                        format={v => `${v > 0 ? '+' : ''}${v.toFixed(3)}`}
                        hoveredPct={hoveredPct}
                        onHover={setHoveredPct}
                    />
                )}
                <TelemetryChart series={throttleSeries} label="Throttle" unit="%" min={0} max={100} hoveredPct={hoveredPct} onHover={setHoveredPct} />
                <TelemetryChart series={gearSeries} label="Gear" min={0} max={8} hoveredPct={hoveredPct} onHover={setHoveredPct} />
                <TelemetryChart series={brakeSeries} label="Brake" min={0} max={1} boolean hoveredPct={hoveredPct} onHover={setHoveredPct} />
            </div>
        </div>
    );
}
