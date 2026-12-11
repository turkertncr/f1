import { useEffect, useState, useMemo, useCallback, useRef } from 'react';
import { motion, AnimatePresence } from 'framer-motion';
import { ChevronDown, Plus, X, BarChart3, Maximize2, Contrast, Zap } from 'lucide-react';
import { getDrivers, getLaps, getPace, getDriverStints } from '../services/api';
import ComparisonPanel from './ComparisonPanel';
import type { ComparisonEntry } from './ComparisonPanel';
import type { Driver, Lap, Pace, Stint, TimedLap } from '../types';
import { hasLapTime } from '../types';
import { Card, CardHeader, ColorSwatch, LoadingState, PageHeader, Spinner } from './ui';
import BarChart from './charts/BarChart';
import { formatLapTime, niceTicks } from './charts/scale';
import { useElementWidth } from '../hooks/useElementWidth';
import softTyre from '../../assets/SOFT.svg';
import mediumTyre from '../../assets/MEDIUM.svg';
import hardTyre from '../../assets/HARD.svg';
import intermediateTyre from '../../assets/INTERMEDIATE.svg';
import wetTyre from '../../assets/WET.svg';

interface Props {
    sessionKey: string;
    sessionType: string;
    meetingName: string;
    sessionName: string;
    onBack: () => void;
}

// ── Shared Types ─────────────────────────────────────────────────────────────
export interface FetchState {
    laps: TimedLap[];
    loadingLaps: boolean;
    error: string | null;
}

export interface Selection {
    id: string;
    driver: Driver | null;
    color: string;
}

const MAX_COMPARISON_LAPS = 6;

// Comparison entries are keyed by driver, not by selection slot, so a lap stays attributed to
// its driver even after that slot switches to someone else (a driver can only be in one slot).
const entryKey = (driver: Driver) => `driver-${driver.driver_number}`;

// ── Multi-series Lap Time Chart ──────────────────────────────────────────────
interface LapTimeSeries {
    id: string;
    driver: Driver;
    laps: TimedLap[];
    color: string;
}

interface LapTimeChartProps {
    series: LapTimeSeries[];
    selectedLaps: Record<string, number[]>;
    onToggleLap: (id: string, lap: Lap) => void;
    totalSelected: number;
}

interface HoveredLap {
    x: number;
    y: number;
    color: string;
    name: string;
    lap: number;
    time: number;
    pit: boolean;
    selected: boolean;
}

const LAP_CHART_H = 360;
const LAP_M = { t: 12, r: 16, b: 28, l: 64 };

function LapTimeChart({ series, selectedLaps, onToggleLap, totalSelected }: LapTimeChartProps) {
    const [hideOutliers, setHideOutliers] = useState(false);
    const [hovered, setHovered] = useState<HoveredLap | null>(null);
    const [ref, W] = useElementWidth<HTMLDivElement>();

    const allValidLaps = useMemo(() => {
        return series.flatMap(s => s.laps);
    }, [series]);

    const chartSeries = useMemo(() => {
        if (allValidLaps.length === 0) return [];
        const minDur = Math.min(...allValidLaps.map(l => l.duration));
        const cutoff = minDur * 1.5;
        return series.map(s => ({
            ...s,
            laps: s.laps.map(l => ({
                ...l,
                isValid: (!hideOutliers || !l.outlier) && l.duration <= (hideOutliers ? minDur * 1.07 : cutoff)
            }))
        }));
    }, [series, allValidLaps, hideOutliers]);

    if (allValidLaps.length === 0) return null;

    const validDurations = chartSeries.flatMap(s => s.laps.filter(l => l.isValid).map(l => l.duration));
    const lo = validDurations.length ? Math.min(...validDurations) : 0;
    const hi = validDurations.length ? Math.max(...validDurations) : 100;
    const ticks = niceTicks(lo, hi, 5);
    const yMin = ticks[0];
    const yMax = ticks[ticks.length - 1];
    const yRange = (yMax - yMin) || 1;

    const allLapNums = allValidLaps.map(l => l.lap_number);
    const minLap = Math.min(...allLapNums);
    const maxLap = Math.max(...allLapNums);
    const xRange = Math.max(maxLap - minLap, 1);

    const H = LAP_CHART_H;
    const plotW = Math.max(0, W - LAP_M.l - LAP_M.r);
    const plotH = H - LAP_M.t - LAP_M.b;
    const X = (lap: number) => LAP_M.l + ((lap - minLap) / xRange) * plotW;
    const Y = (dur: number) => LAP_M.t + (1 - (dur - yMin) / yRange) * plotH;

    // Lap labels: pick a step so labels stay ~44px apart, always show the last lap
    const lapStep = [1, 2, 5, 10, 20, 50].find(s => (plotW / (xRange / s)) >= 44) ?? 50;
    const lapLabels: number[] = [];
    for (let lap = minLap; lap <= maxLap; lap++) {
        if ((lap === minLap || lap % lapStep === 0) && maxLap - lap >= lapStep * 0.6) lapLabels.push(lap);
    }
    lapLabels.push(maxLap);

    const formatTick = (dur: number) => formatLapTime(dur).slice(0, -2);

    return (
        <Card className="mb-4">
            <CardHeader
                title="Lap times"
                sub={`Click a lap to add it to the comparison · ${totalSelected}/${MAX_COMPARISON_LAPS} selected`}
                action={
                    <button onClick={() => setHideOutliers(h => !h)} className={`btn btn-sm ${hideOutliers ? 'on' : ''}`}>
                        {hideOutliers ? 'Outliers hidden' : 'Hide outliers'}
                    </button>
                }
            />

            {series.length > 1 && (
                <div className="legend mb-2">
                    {series.map(s => (
                        <span key={s.id}><i style={{ backgroundColor: s.color }} />{s.driver.name_acronym}</span>
                    ))}
                </div>
            )}

            <div ref={ref} className="relative w-full" style={{ height: H }}>
                {W > 0 && (
                    <svg width={W} height={H} className="block overflow-visible" role="img" aria-label="Lap times by lap">
                        {ticks.map((t, i) => (
                            <g key={t}>
                                <line x1={LAP_M.l} x2={W - LAP_M.r} y1={Y(t)} y2={Y(t)} stroke={i === 0 ? 'var(--baseline)' : 'var(--grid)'} shapeRendering="crispEdges" />
                                <text x={LAP_M.l - 8} y={Y(t)} textAnchor="end" dominantBaseline="middle" fill="var(--ink-3)" fontSize={11} className="tabular-nums">
                                    {formatTick(t)}
                                </text>
                            </g>
                        ))}

                        {lapLabels.map(lap => (
                            <text key={lap} x={X(lap)} y={H - 8} textAnchor="middle" fill="var(--ink-3)" fontSize={11} className="tabular-nums">
                                {lap}
                            </text>
                        ))}

                        {chartSeries.map(s => {
                            const paths: string[] = [];
                            let currentPath: string[] = [];
                            s.laps.forEach(l => {
                                if (l.isValid) {
                                    currentPath.push(`${X(l.lap_number).toFixed(1)},${Y(l.duration).toFixed(1)}`);
                                } else if (currentPath.length > 0) {
                                    paths.push(currentPath.join(' '));
                                    currentPath = [];
                                }
                            });
                            if (currentPath.length > 0) paths.push(currentPath.join(' '));
                            return paths.map((pts, i) => (
                                <polyline key={`${s.id}-${i}`} points={pts} fill="none" stroke={s.color} strokeWidth={2} strokeLinejoin="round" strokeLinecap="round" />
                            ));
                        })}

                        {chartSeries.map(s => {
                            const selectedSet = new Set(selectedLaps[s.id] || []);
                            return (
                                <g key={`pts-${s.id}`}>
                                    {s.laps.map(l => {
                                        if (!l.isValid) return null;
                                        const x = X(l.lap_number);
                                        const y = Y(l.duration);
                                        const isSelected = selectedSet.has(l.lap_number);
                                        const isPit = l.is_pit_lap;
                                        const canSelect = isSelected || totalSelected < MAX_COMPARISON_LAPS;
                                        const isHovered = hovered?.name === s.driver.name_acronym && hovered.lap === l.lap_number;

                                        return (
                                            <g
                                                key={l.lap_number}
                                                onClick={() => canSelect && onToggleLap(s.id, l)}
                                                onPointerEnter={() => setHovered({ x, y, color: s.color, name: s.driver.name_acronym, lap: l.lap_number, time: l.duration, pit: isPit, selected: isSelected })}
                                                onPointerLeave={() => setHovered(null)}
                                                className={canSelect ? 'cursor-pointer' : 'cursor-not-allowed'}
                                            >
                                                <circle cx={x} cy={y} r={9} fill="transparent" />
                                                <circle
                                                    cx={x}
                                                    cy={y}
                                                    r={isSelected ? 6 : isHovered ? 5 : 3.5}
                                                    fill={isSelected ? 'var(--ink)' : isPit ? 'var(--ink-3)' : s.color}
                                                    stroke={isSelected ? s.color : 'var(--surface)'}
                                                    strokeWidth={isSelected ? 3 : 1.5}
                                                />
                                            </g>
                                        );
                                    })}
                                </g>
                            );
                        })}
                    </svg>
                )}

                {hovered && (
                    <div
                        className="tooltip"
                        style={{
                            top: Math.max(0, hovered.y - 56),
                            ...(hovered.x > W - 180 ? { right: W - hovered.x + 14 } : { left: hovered.x + 14 }),
                        }}
                    >
                        <div className="tip-head">Lap {hovered.lap}{hovered.pit ? ' · pit' : ''}</div>
                        <div className="tip-row"><i style={{ backgroundColor: hovered.color }} /><span>{hovered.name}</span><b>{formatLapTime(hovered.time)}</b></div>
                        <div className="text-ink-3 mt-1">{hovered.selected ? 'Click to remove' : 'Click to compare'}</div>
                    </div>
                )}
            </div>
        </Card>
    );
}

// ── Race Pace Chart ──────────────────────────────────────────────────────────
function RacePaceChart({ paceData, loading }: { paceData: Pace[]; loading: boolean }) {
    if (loading) {
        return (
            <Card className="mb-4">
                <CardHeader title="Race pace" />
                <LoadingState label="Loading pace data…" />
            </Card>
        );
    }

    // Filter out drivers with 0 pace and sort ascending (fastest first)
    const sorted = [...paceData].filter(p => p.pace > 0).sort((a, b) => a.pace - b.pace);
    if (sorted.length === 0) return null;

    const bestPace = sorted[0].pace;

    return (
        <Card className="mb-4">
            <CardHeader title="Race pace" sub="Average lap time excluding outliers · bar shows gap to the fastest driver" />
            <BarChart
                ariaLabel="Race pace, gap to fastest driver"
                valueTitle="Gap"
                labelWidth={56}
                format={v => `+${v.toFixed(3)}`}
                items={sorted.map((entry, i) => {
                    const gap = entry.pace - bestPace;
                    return {
                        key: String(entry.driver.driver_number),
                        label: entry.driver.name_acronym,
                        value: gap,
                        valueLabel: i === 0 ? formatLapTime(entry.pace) : `+${gap.toFixed(3)}`,
                        color: `#${entry.driver.team_colour || '555555'}`,
                        tip: [['Driver', entry.driver.full_name], ['Avg lap', formatLapTime(entry.pace)]],
                    };
                })}
            />
        </Card>
    );
}

function DriverPicker({ drivers, selected, onSelect, disabledNumbers }: { drivers: Driver[]; selected: Driver | null; onSelect: (d: Driver) => void; disabledNumbers?: Set<number> }) {
    const [open, setOpen] = useState(false);
    return (
        <div className="relative z-50 w-full">
            <button onClick={() => setOpen(o => !o)} className="select w-full text-left bg-none! flex items-center justify-between gap-2 pr-2.5!">
                {selected ? (
                    <span className="font-medium truncate">{selected.full_name}</span>
                ) : (
                    <span className="text-ink-3">Select driver…</span>
                )}
                <ChevronDown className={`w-3.5 h-3.5 shrink-0 text-ink-3 transition-transform ${open ? 'rotate-180' : ''}`} />
            </button>
            <AnimatePresence>
                {open && (
                    <motion.div
                        initial={{ opacity: 0 }}
                        animate={{ opacity: 1 }}
                        exit={{ opacity: 0 }}
                        transition={{ duration: 0.1 }}
                        className="absolute top-full mt-1 left-0 w-64 bg-raised border border-line-strong rounded-lg overflow-hidden shadow-xl shadow-black/40 max-h-72 overflow-y-auto py-1"
                    >
                        {drivers.map(d => {
                            const isDisabled = disabledNumbers?.has(d.driver_number) ?? false;
                            return (
                                <button
                                    key={d.driver_number}
                                    onClick={() => { if (!isDisabled) { onSelect(d); setOpen(false); } }}
                                    disabled={isDisabled}
                                    className={`w-full flex items-center px-3 py-2 text-left ${isDisabled ? 'opacity-35 cursor-not-allowed' : 'hover:bg-hover cursor-pointer'}`}
                                >
                                    <span className="team-bar" style={{ backgroundColor: `#${d.team_colour || '555'}` }} />
                                    <span className="font-medium">{d.full_name}</span>
                                    <span className="text-ink-3 text-xs ml-auto tabular-nums">{d.driver_number}</span>
                                </button>
                            );
                        })}
                    </motion.div>
                )}
            </AnimatePresence>
        </div>
    );
}

// ── Compound color config ────────────────────────────────────────────────────
const compoundConfig: Record<string, {
    color: string;
    darkText: boolean;
    label: string;
    fullLabel: string;
    icon?: string;
}> = {
    SOFT:         { color: '#e8002d', darkText: false, label: 'S', fullLabel: 'Soft',   icon: softTyre },
    MEDIUM:       { color: '#ffd700', darkText: true,  label: 'M', fullLabel: 'Medium', icon: mediumTyre },
    HARD:         { color: '#d9d9d9', darkText: true,  label: 'H', fullLabel: 'Hard',   icon: hardTyre },
    INTERMEDIATE: { color: '#39b54a', darkText: false, label: 'I', fullLabel: 'Inter',  icon: intermediateTyre },
    WET:          { color: '#0067ff', darkText: false, label: 'W', fullLabel: 'Wet',    icon: wetTyre },
    TEST_UNKNOWN: { color: '#8a8a8a', darkText: true,  label: '?', fullLabel: 'Unknown' },
    UNKNOWN:      { color: '#8a8a8a', darkText: true,  label: '?', fullLabel: 'Unknown' },
};

// ── Stint cache types ────────────────────────────────────────────────────────
interface StintCacheEntry {
    stints: Stint[];
    loading: boolean;
}
type StintCache = Record<number, StintCacheEntry>;

// ── Inline Stints (pure render, data supplied via cache) ─────────────────────
function InlineStints({ stints, loading }: { stints: Stint[]; loading: boolean }) {
    if (loading) {
        return (
            <div className="flex items-center gap-2 text-xs text-ink-3">
                <Spinner /> Loading stints…
            </div>
        );
    }

    if (stints.length === 0) return null;

    const totalLaps = Math.max(...stints.map(s => s.lap_end));

    return (
        <div className="flex items-center gap-3 min-w-0">
            <span className="text-xs text-ink-3 shrink-0">Stints</span>
            <div className="flex gap-[2px] h-6 rounded overflow-hidden flex-1 min-w-[120px]">
                {stints.map(stint => {
                    const cfg = compoundConfig[stint.compound] || compoundConfig.MEDIUM;
                    const widthPct = ((stint.lap_end - stint.lap_start + 1) / totalLaps) * 100;
                    const laps = stint.lap_end - stint.lap_start + 1;
                    const textColor = cfg.darkText ? 'rgba(0,0,0,0.72)' : 'rgba(255,255,255,0.92)';

                    return (
                        <div
                            key={stint.stint_number}
                            style={{ width: `${widthPct}%`, minWidth: 24, backgroundColor: cfg.color }}
                            className="flex items-center justify-center gap-1 overflow-hidden cursor-default"
                            title={`${cfg.fullLabel} · Laps ${stint.lap_start}–${stint.lap_end}${stint.tyre_age > 0 ? ` · +${stint.tyre_age} laps old` : ''}`}
                        >
                            {cfg.icon ? (
                                <img src={cfg.icon} alt={`${cfg.fullLabel} tyre`} className="w-4 h-4 object-contain shrink-0" />
                            ) : (
                                <span className="text-[10px] font-bold leading-none" style={{ color: textColor }}>{cfg.label}</span>
                            )}
                            {widthPct > 8 && (
                                <span className="text-[11px] font-semibold leading-none tabular-nums" style={{ color: textColor }}>
                                    {laps}L
                                </span>
                            )}
                        </div>
                    );
                })}
            </div>
        </div>
    );
}

// ── SelectionItem Component ──────────────────────────────────────────────────
interface SelectionItemProps {
    sessionKey: string;
    drivers: Driver[];
    selection: Selection;
    onUpdate: (selection: Selection) => void;
    onRemove: () => void;
    canRemove: boolean;
    onDataLoaded: (id: string, data: FetchState) => void;
    zIndex: number;
    usedDriverNumbers: Set<number>;
    onSelectFastestLap: (selectionId: string) => void;
    stintCache: StintCache;
}

function SelectionItem({ sessionKey, drivers, selection, onUpdate, onRemove, canRemove, onDataLoaded, zIndex, usedDriverNumbers, onSelectFastestLap, stintCache }: SelectionItemProps) {
    const [state, setState] = useState<FetchState>({
        laps: [], loadingLaps: false, error: null
    });

    const updateState = useCallback((update: Partial<FetchState>) => {
        setState(prev => ({ ...prev, ...update }));
    }, []);

    useEffect(() => {
        onDataLoaded(selection.id, state);
    }, [state, selection.id, onDataLoaded]);

    useEffect(() => {
        if (!selection.driver) return;
        const controller = new AbortController();
        getLaps(parseInt(sessionKey), selection.driver!.driver_number, controller.signal)
            .then(data => {
                updateState({ laps: data.filter(hasLapTime), loadingLaps: false });
            })
            .catch(() => { if (!controller.signal.aborted) updateState({ error: 'Failed to load laps', loadingLaps: false }); });

        return () => controller.abort();
    }, [selection.driver, sessionKey, updateState]);

    const bestLap = state.laps.length
        ? state.laps.reduce((best, lap) => lap.duration < best.duration ? lap : best)
        : null;

    const teamColor = selection.driver ? `#${selection.driver.team_colour || '555'}` : 'var(--line-strong)';

    return (
        <div className="card relative flex flex-wrap items-center gap-x-6 gap-y-3 py-3! pl-5! pr-12!" style={{ zIndex }}>
            <div className="absolute top-3 bottom-3 left-0 w-[3px] rounded-r" style={{ backgroundColor: teamColor }} />

            {/* Driver Picker */}
            <div className="w-56 shrink-0">
                <DriverPicker
                    drivers={drivers}
                    selected={selection.driver}
                    disabledNumbers={usedDriverNumbers}
                    onSelect={d => {
                        let hex = d.team_colour || '555555';
                        if (hex.length === 3) hex = hex.split('').map(c => c + c).join('');
                        else if (hex.length !== 6) hex = '555555';
                        updateState({ loadingLaps: true, error: null });
                        onUpdate({ ...selection, driver: d, color: `#${hex}` });
                    }}
                />
            </div>

            {/* Best Lap Info + Fastest Lap Button */}
            <div className="flex items-center gap-4 shrink-0">
                <div>
                    <div className="text-xs text-ink-3">Best lap</div>
                    <div className="font-semibold tabular-nums">{bestLap ? formatLapTime(bestLap.duration) : '–:––.–––'}</div>
                </div>
                {selection.driver && bestLap && !state.loadingLaps && (
                    <button onClick={() => onSelectFastestLap(selection.id)} title="Add fastest lap to the comparison" className="btn btn-sm">
                        <Zap className="w-3.5 h-3.5" />
                        Add fastest lap
                    </button>
                )}
                {state.loadingLaps && <Spinner />}
                {state.error && <span className="text-xs text-bad">{state.error}</span>}
            </div>

            {/* Inline Stints */}
            {selection.driver && (
                <div className="flex-1 min-w-[200px]">
                    <InlineStints
                        stints={stintCache[selection.driver.driver_number]?.stints ?? []}
                        loading={stintCache[selection.driver.driver_number]?.loading ?? true}
                    />
                </div>
            )}

            {canRemove && (
                <button onClick={onRemove} aria-label="Remove driver" className="btn btn-icon absolute right-3 top-1/2 -translate-y-1/2">
                    <X className="w-4 h-4" />
                </button>
            )}
        </div>
    );
}

// ── Main Dashboard ───────────────────────────────────────────────────────────
export default function CarDataDashboard({ sessionKey, sessionType, meetingName, sessionName, onBack }: Props) {
    const [drivers, setDrivers] = useState<Driver[]>([]);
    const [loadingDrivers, setLoadingDrivers] = useState(true);

    // OpenF1 reports both Race and Sprint sessions with session_type "Race"
    const isRaceSession = sessionType.toLowerCase() === 'race';

    const [paceData, setPaceData] = useState<Pace[]>([]);
    const [loadingPace, setLoadingPace] = useState(isRaceSession);

    const [selections, setSelections] = useState<Selection[]>([{ id: '1', driver: null, color: '#e50000' }]);
    const [fetchedData, setFetchedData] = useState<Record<string, FetchState>>({});

    // Stint cache: driver_number -> { stints, loading }
    const [stintCache, setStintCache] = useState<StintCache>({});
    const stintFetchedRef = useRef<Set<number>>(new Set());

    // Selected laps for comparison; each entry keeps its own driver until removed or cleared
    const [comparisonEntries, setComparisonEntries] = useState<ComparisonEntry[]>([]);

    // loadingDrivers starts true; sessionKey is fixed for the component's lifetime
    useEffect(() => {
        const controller = new AbortController();
        getDrivers(sessionKey, controller.signal)
            .then(data => setDrivers(data.sort((a, b) => a.driver_number - b.driver_number)))
            .catch(() => { })
            .finally(() => { if (!controller.signal.aborted) setLoadingDrivers(false); });
        return () => controller.abort();
    }, [sessionKey]);

    // Fetch pace data; loadingPace starts true, sessionKey is fixed for the component's lifetime
    useEffect(() => {
        if (!isRaceSession) return;
        const controller = new AbortController();
        getPace(parseInt(sessionKey), controller.signal)
            .then(data => setPaceData(data))
            .catch(() => {})
            .finally(() => { if (!controller.signal.aborted) setLoadingPace(false); });
        return () => controller.abort();
    }, [sessionKey, isRaceSession]);

    const handleDataLoaded = useCallback((id: string, data: FetchState) => {
        setFetchedData(prev => ({ ...prev, [id]: data }));
    }, []);

    // Fetch stints for any newly-selected driver (cached, no re-fetch)
    useEffect(() => {
        const driverNums = selections
            .filter(s => s.driver)
            .map(s => s.driver!.driver_number)
            .filter(num => !stintFetchedRef.current.has(num));

        if (driverNums.length === 0) return;

        const controllers: AbortController[] = [];

        for (const num of driverNums) {
            stintFetchedRef.current.add(num);
            setStintCache(prev => ({ ...prev, [num]: { stints: [], loading: true } }));

            const controller = new AbortController();
            controllers.push(controller);

            getDriverStints(num, parseInt(sessionKey), controller.signal)
                .then(data => {
                    setStintCache(prev => ({ ...prev, [num]: { stints: data, loading: false } }));
                })
                .catch(() => {
                    if (!controller.signal.aborted) {
                        setStintCache(prev => ({ ...prev, [num]: { stints: [], loading: false } }));
                    }
                });
        }

        return () => controllers.forEach(c => c.abort());
    }, [selections, sessionKey]);

    const addSelection = () => {
        setSelections(prev => [...prev, { id: Date.now().toString(), driver: null, color: '#e50000' }]);
    };

    const updateSelection = useCallback((sel: Selection) => {
        setSelections(prev => prev.map(s => s.id === sel.id ? sel : s));
        // Re-picking a driver who still has selected laps: keep their chips in the slot's colour
        if (sel.driver) {
            const key = entryKey(sel.driver);
            setComparisonEntries(prev => prev.some(e => e.selectionId === key && e.color !== sel.color)
                ? prev.map(e => e.selectionId === key ? { ...e, color: sel.color } : e)
                : prev);
        }
    }, []);

    const removeSelection = (id: string) => {
        setSelections(prev => prev.filter(s => s.id !== id));
        setFetchedData(prev => {
            const next = { ...prev };
            delete next[id];
            return next;
        });
    };

    // Total selected laps across all drivers
    const totalSelected = comparisonEntries.length;

    // Lap numbers selected for whichever driver each slot currently shows (for the lap chart)
    const selectedLaps = useMemo(() => {
        const out: Record<string, number[]> = {};
        for (const sel of selections) {
            if (!sel.driver) continue;
            const key = entryKey(sel.driver);
            out[sel.id] = comparisonEntries.filter(e => e.selectionId === key).map(e => e.lap.lap_number);
        }
        return out;
    }, [selections, comparisonEntries]);

    // Toggle a lap in/out of comparison
    const handleToggleLap = useCallback((id: string, lap: Lap) => {
        const sel = selections.find(s => s.id === id);
        if (!sel?.driver || !hasLapTime(lap)) return;
        const { driver, color } = sel;
        const key = entryKey(driver);

        setComparisonEntries(prev => {
            const isSame = (e: ComparisonEntry) => e.selectionId === key && e.lap.lap_number === lap.lap_number;
            if (prev.some(isSame)) return prev.filter(e => !isSame(e));
            if (prev.length >= MAX_COMPARISON_LAPS) return prev;
            return [...prev, { selectionId: key, driver, lap, color }];
        });
    }, [selections]);

    // Build lap time chart series
    const lapTimeSeries = selections.filter(s => s.driver && fetchedData[s.id]?.laps.length > 0).map(s => ({
        id: s.id,
        driver: s.driver!,
        laps: fetchedData[s.id].laps,
        color: s.color
    }));

    const handleRemoveComparisonEntry = useCallback((selectionId: string, lapNumber: number) => {
        setComparisonEntries(prev => prev.filter(e => !(e.selectionId === selectionId && e.lap.lap_number === lapNumber)));
    }, []);

    const handleClearAllComparisons = useCallback(() => {
        setComparisonEntries([]);
    }, []);

    // Set of driver numbers already in use (for deduplication)
    const usedDriverNumbers = useMemo(() => {
        return new Set(selections.filter(s => s.driver).map(s => s.driver!.driver_number));
    }, [selections]);

    // Colour change from a chip / ComparisonPanel (called with an entry key): recolour that driver's
    // laps, and their slot too if they're still selected
    const handleColorChange = useCallback((key: string, newColor: string) => {
        setComparisonEntries(prev => prev.map(e => e.selectionId === key ? { ...e, color: newColor } : e));
        setSelections(prev => prev.map(s => s.driver && entryKey(s.driver) === key ? { ...s, color: newColor } : s));
    }, []);

    // Select fastest lap for a driver
    const handleSelectFastestLap = useCallback((selectionId: string) => {
        const sel = selections.find(s => s.id === selectionId);
        const fetchState = fetchedData[selectionId];
        if (!sel?.driver || !fetchState || fetchState.laps.length === 0) return;
        const fastest = fetchState.laps.reduce((best, lap) => lap.duration < best.duration ? lap : best);
        const { driver, color } = sel;
        const key = entryKey(driver);

        setComparisonEntries(prev => {
            // Already selected? Skip
            if (prev.some(e => e.selectionId === key && e.lap.lap_number === fastest.lap_number)) return prev;
            if (prev.length >= MAX_COMPARISON_LAPS) return prev;
            return [...prev, { selectionId: key, driver, lap: fastest, color }];
        });
    }, [selections, fetchedData]);

    // Telemetry popup state
    const [showTelemetryPopup, setShowTelemetryPopup] = useState(false);
    const [highContrast, setHighContrast] = useState(false);
    // Snapshot of entries frozen at the moment the popup opens (static/read-only)
    const [snapshotEntries, setSnapshotEntries] = useState<ComparisonEntry[]>([]);

    const openTelemetryPopup = useCallback(() => {
        // Freeze the current entries so the popup is static
        setSnapshotEntries([...comparisonEntries]);
        setShowTelemetryPopup(true);
    }, [comparisonEntries]);

    const closeTelemetryPopup = useCallback(() => {
        setShowTelemetryPopup(false);
        setSnapshotEntries([]);
    }, []);

    // Color changes in the popup update the driver's color and the frozen snapshot
    const handlePopupColorChange = useCallback((selectionId: string, newColor: string) => {
        handleColorChange(selectionId, newColor);
        setSnapshotEntries(prev => prev.map(e => e.selectionId === selectionId ? { ...e, color: newColor } : e));
    }, [handleColorChange]);

    // ── BroadcastChannel sync with comparison page ─────────────────────────────
    const channelRef = useRef<BroadcastChannel | null>(null);

    useEffect(() => {
        const channel = new BroadcastChannel('f1-comparison');
        channelRef.current = channel;

        channel.onmessage = (event) => {
            const { type, payload } = event.data;
            if (type === 'remove-entry') {
                handleRemoveComparisonEntry(payload.selectionId, payload.lapNumber);
            } else if (type === 'clear-all') {
                handleClearAllComparisons();
            } else if (type === 'color-change') {
                handleColorChange(payload.selectionId, payload.newColor);
            } else if (type === 'request-data') {
                // Comparison page just opened, send current data
                channel.postMessage({
                    type: 'update',
                    payload: { sessionKey, entries: comparisonEntries }
                });
            }
        };

        return () => channel.close();
    }, [sessionKey, comparisonEntries, handleRemoveComparisonEntry, handleClearAllComparisons, handleColorChange]);

    // Broadcast entries whenever they change
    useEffect(() => {
        channelRef.current?.postMessage({
            type: 'update',
            payload: { sessionKey, entries: comparisonEntries }
        });
    }, [comparisonEntries, sessionKey]);

    return (
        <div className="max-w-[1280px] mx-auto px-4 pb-10">
            <PageHeader
                back={{ label: 'Results', onClick: onBack }}
                title={meetingName}
                sub={`${sessionName} · telemetry comparison`}
            />

            {/* Driver Selectors - Full Width */}
            <div className="flex flex-col gap-2 mb-4">
                {loadingDrivers ? (
                    <Card><LoadingState label="Loading drivers…" className="py-4" /></Card>
                ) : (
                    <>
                        {selections.map((sel, index) => (
                            <SelectionItem
                                key={sel.id}
                                sessionKey={sessionKey}
                                drivers={drivers}
                                selection={sel}
                                onUpdate={updateSelection}
                                onRemove={() => removeSelection(sel.id)}
                                canRemove={selections.length > 1}
                                onDataLoaded={handleDataLoaded}
                                zIndex={selections.length - index}
                                usedDriverNumbers={usedDriverNumbers}
                                onSelectFastestLap={handleSelectFastestLap}
                                stintCache={stintCache}
                            />
                        ))}
                        <button onClick={addSelection} className="btn self-start">
                            <Plus className="w-4 h-4" /> Add driver
                        </button>
                    </>
                )}
            </div>

            {/* Lap Time Chart */}
            {lapTimeSeries.length > 0 && (
                <LapTimeChart
                    series={lapTimeSeries}
                    selectedLaps={selectedLaps}
                    onToggleLap={handleToggleLap}
                    totalSelected={totalSelected}
                />
            )}

            {/* Selected laps summary + Visualize button */}
            {comparisonEntries.length > 0 && (
                <Card className="mb-4">
                    <CardHeader
                        title="Selected laps"
                        sub={`${comparisonEntries.length}/${MAX_COMPARISON_LAPS} laps`}
                        action={
                            <div className="flex items-center gap-2">
                                <button onClick={handleClearAllComparisons} className="btn btn-sm">Clear all</button>
                                <button onClick={openTelemetryPopup} className="btn btn-sm btn-primary">
                                    <BarChart3 className="w-3.5 h-3.5" />
                                    Visualize telemetry
                                </button>
                            </div>
                        }
                    />
                    <div className="flex flex-wrap gap-1.5">
                        {comparisonEntries.map(entry => (
                            <div key={`${entry.selectionId}-${entry.lap.lap_number}`} className="chip">
                                <ColorSwatch color={entry.color} onChange={c => handleColorChange(entry.selectionId, c)} />
                                <span className="font-medium">{entry.driver.name_acronym}</span>
                                <span className="text-ink-3 tabular-nums">Lap {entry.lap.lap_number}</span>
                                <button
                                    onClick={() => handleRemoveComparisonEntry(entry.selectionId, entry.lap.lap_number)}
                                    aria-label="Remove lap"
                                    className="p-0.5 text-ink-3 hover:text-ink cursor-pointer"
                                >
                                    <X className="w-3 h-3" />
                                </button>
                            </div>
                        ))}
                    </div>
                </Card>
            )}

            {/* Race Pace Chart */}
            {isRaceSession && <RacePaceChart paceData={paceData} loading={loadingPace} />}

            {/* Telemetry Popup Modal */}
            <AnimatePresence>
                {showTelemetryPopup && (
                    <motion.div
                        initial={{ opacity: 0 }}
                        animate={{ opacity: 1 }}
                        exit={{ opacity: 0 }}
                        transition={{ duration: 0.15 }}
                        className="fixed inset-0 z-[9999] flex items-center justify-center"
                    >
                        {/* Backdrop */}
                        <div className="absolute inset-0 bg-black/75" onClick={closeTelemetryPopup} />

                        {/* Modal */}
                        <div className="relative z-10 w-[95vw] h-[90vh] max-w-[1600px] bg-page border border-line rounded-xl overflow-hidden shadow-2xl shadow-black/50 flex flex-col">
                            {/* Popup Header */}
                            <div className="flex items-center justify-between gap-3 px-4 py-3 border-b border-line bg-surface shrink-0">
                                <h2 className="card-title">Telemetry analysis</h2>
                                <div className="flex items-center gap-2">
                                    <button onClick={() => setHighContrast(hc => !hc)} className={`btn btn-sm ${highContrast ? 'on' : ''}`}>
                                        <Contrast className="w-3.5 h-3.5" />
                                        High contrast {highContrast ? 'on' : 'off'}
                                    </button>
                                    <button onClick={() => window.open('/comparison', '_blank')} className="btn btn-sm">
                                        <Maximize2 className="w-3.5 h-3.5" />
                                        Open in new tab
                                    </button>
                                    <button onClick={closeTelemetryPopup} className="btn btn-sm">
                                        <X className="w-3.5 h-3.5" />
                                        Close
                                    </button>
                                </div>
                            </div>

                            {/* Static read-only ComparisonPanel */}
                            <div className={`flex-1 overflow-y-auto p-4 md:p-6 ${highContrast ? 'contrast-125 brightness-110' : ''}`}>
                                <ComparisonPanel
                                    sessionKey={sessionKey}
                                    entries={snapshotEntries}
                                    onRemoveEntry={() => {}}
                                    onClearAll={() => {}}
                                    onColorChange={handlePopupColorChange}
                                    readOnly
                                    allowColorChange
                                />
                            </div>
                        </div>
                    </motion.div>
                )}
            </AnimatePresence>

            <p className="text-ink-3 text-xs mt-6">Telemetry powered by OpenF1 API</p>
        </div>
    );
}
