import { useEffect, useMemo, useState } from "react";
import { getCircuit, getLocation } from "../services/api.ts";
import type { Circuit, Delta, Location } from "../types.ts";

/** One selected lap. The first entry is the delta reference. */
export interface TrackLap {
    driver_number: number;
    lap_number: number;
    color: string;
    label: string;
}

interface Props {
    sessionKey: number;
    /** Any lap of the session works: its location trace only anchors start/finish and direction. */
    baseDriverNumber: number;
    baseLapNumber: number;
    laps: TrackLap[];
    /** Distance-aligned delta for the current selection, or null (single lap / loading / failed). */
    delta: Delta | null;
    /** 0–1 position along the lap to mark with a dot (shared hover from the telemetry charts). */
    hoveredPct?: number | null;
}

type P = { x: number; y: number };

const BIN_METERS = 100;       // dominance resolution
const RESAMPLE_POINTS = 2000; // evenly spaced points along the outline

// ── geometry helpers ─────────────────────────────────────────────────────────

const d2 = (a: P, b: P) => (a.x - b.x) ** 2 + (a.y - b.y) ** 2;

function nearestIndex(pts: P[], p: P): number {
    let best = 0;
    for (let i = 1; i < pts.length; i++) if (d2(pts[i], p) < d2(pts[best], p)) best = i;
    return best;
}

/** Start the outline at the lap's start/finish point and run it in the lap's direction; returns a closed loop. */
function alignOutline(outline: P[], lap: P[]): P[] {
    let pts = outline;
    if (pts.length > 2 && d2(pts[0], pts[pts.length - 1]) < 1) pts = pts.slice(0, -1); // drop duplicate closing point
    if (lap.length < 10) return [...pts, pts[0]];

    const s = nearestIndex(pts, lap[0]);
    pts = [...pts.slice(s), ...pts.slice(0, s)];

    // A point ~10% into the lap should sit near the front of the outline, not the back.
    const probe = nearestIndex(pts, lap[Math.floor(lap.length * 0.1)]);
    if (probe > pts.length / 2) pts = [pts[0], ...pts.slice(1).reverse()];

    return [...pts, pts[0]];
}

/** Resample a polyline to n points spaced at equal arc length. */
function resample(pts: P[], n: number): P[] {
    const cum = [0];
    for (let i = 1; i < pts.length; i++) cum.push(cum[i - 1] + Math.sqrt(d2(pts[i], pts[i - 1])));
    const total = cum[cum.length - 1];
    if (total === 0) return pts;

    const out: P[] = [];
    let j = 1;
    for (let k = 0; k < n; k++) {
        const target = (k / (n - 1)) * total;
        while (j < cum.length - 1 && cum[j] < target) j++;
        const t = (target - cum[j - 1]) / (cum[j] - cum[j - 1] || 1);
        out.push({ x: pts[j - 1].x + t * (pts[j].x - pts[j - 1].x), y: pts[j - 1].y + t * (pts[j].y - pts[j - 1].y) });
    }
    return out;
}

/** Counter-clockwise rotation in Y-up space (MultiViewer's `rotation` convention). */
function rotate(p: P, deg: number, c: P): P {
    const r = (deg * Math.PI) / 180, cos = Math.cos(r), sin = Math.sin(r);
    return { x: (p.x - c.x) * cos - (p.y - c.y) * sin + c.x, y: (p.x - c.x) * sin + (p.y - c.y) * cos + c.y };
}

// ── dominance ────────────────────────────────────────────────────────────────

/**
 * For each BIN_METERS window, the index into `laps` of the lap that lost the least time in it.
 * Time lost in [a, b] relative to the reference is deltas[b] - deltas[a]; the reference itself loses 0.
 */
function dominance(delta: Delta, laps: TrackLap[]): number[] {
    const lapIndex = (driver: number, lap: number) =>
        laps.findIndex(l => l.driver_number === driver && l.lap_number === lap);

    const refIdx = lapIndex(delta.reference.driver_number, delta.reference.lap_number);
    const comps = delta.comparisons
        .map(c => ({ idx: lapIndex(c.driver_number, c.lap_number), deltas: c.deltas }))
        .filter(c => c.idx >= 0 && c.deltas.length > 1);
    if (refIdx < 0 || comps.length === 0) return [];

    const len = Math.max(...comps.map(c => c.deltas.length));
    const step = Math.max(1, Math.round(BIN_METERS / (delta.step_meters || 1)));
    const at = (arr: number[], i: number) => arr[Math.min(i, arr.length - 1)] ?? 0;

    const winners: number[] = [];
    for (let a = 0; a < len - 1; a += step) {
        const b = Math.min(a + step, len - 1);
        let best = refIdx, bestLost = 0;
        for (const c of comps) {
            const lost = at(c.deltas, b) - at(c.deltas, a);
            if (lost < bestLost) { bestLost = lost; best = c.idx; }
        }
        winners.push(best);
    }
    return winners;
}

/** Split evenly spaced points into same-colour runs; consecutive runs share their boundary point. */
function colourRuns(pts: P[], winners: number[], laps: TrackLap[]) {
    const runs: { color: string; pts: P[] }[] = [];
    pts.forEach((p, i) => {
        const bin = Math.min(winners.length - 1, Math.floor((i / (pts.length - 1)) * winners.length));
        const color = laps[winners[bin]]?.color ?? 'var(--baseline)';
        const last = runs[runs.length - 1];
        if (last?.color === color) last.pts.push(p);
        else runs.push({ color, pts: last ? [last.pts[last.pts.length - 1], p] : [p] });
    });
    return runs;
}

// Screen space: SVG is Y-down, track data is Y-up.
const toPath = (pts: P[]) => pts.map((p, i) => `${i ? 'L' : 'M'}${p.x.toFixed(1)} ${(-p.y).toFixed(1)}`).join('');

// ── component ────────────────────────────────────────────────────────────────

export default function ComparativeTrackMap({ sessionKey, baseDriverNumber, baseLapNumber, laps, delta, hoveredPct }: Props) {
    const [circuit, setCircuit] = useState<{ key: number; data: Circuit | null } | null>(null);
    const [lap, setLap] = useState<{ key: string; data: Location[] } | null>(null);

    // Circuit layout: once per session. null data = not available (fall back to the lap trace).
    useEffect(() => {
        const controller = new AbortController();
        getCircuit(sessionKey, controller.signal)
            .then(data => setCircuit({ key: sessionKey, data }))
            .catch(() => { if (!controller.signal.aborted) setCircuit({ key: sessionKey, data: null }); });
        return () => controller.abort();
    }, [sessionKey]);

    const lapKey = `${sessionKey}:${baseDriverNumber}:${baseLapNumber}`;
    useEffect(() => {
        const controller = new AbortController();
        getLocation(sessionKey, baseDriverNumber, baseLapNumber, controller.signal)
            .then(data => setLap({ key: lapKey, data }))
            .catch(() => { if (!controller.signal.aborted) setLap({ key: lapKey, data: [] }); });
        return () => controller.abort();
    }, [sessionKey, baseDriverNumber, baseLapNumber, lapKey]);

    const circuitData = circuit?.key === sessionKey ? circuit.data : undefined; // undefined = loading
    const lapData = lap?.key === lapKey ? lap.data : undefined;

    const geometry = useMemo(() => {
        if (circuitData === undefined || lapData === undefined) return null;
        const lapPts: P[] = lapData.map(p => ({ x: p.x, y: p.y }));

        const outline: P[] = circuitData && circuitData.x.length > 2
            ? circuitData.x.map((x, i) => ({ x, y: circuitData.y[i] }))
            : lapPts;
        if (outline.length < 3) return null;

        // Align in raw coordinates (same space as OpenF1 locations), then rotate.
        const pts = resample(alignOutline(outline, lapPts), RESAMPLE_POINTS);
        const rotation = circuitData?.rotation ?? 0;

        const xs = pts.map(p => p.x), ys = pts.map(p => p.y);
        const c = { x: (Math.min(...xs) + Math.max(...xs)) / 2, y: (Math.min(...ys) + Math.max(...ys)) / 2 };
        const track = pts.map(p => rotate(p, rotation, c));

        const rx = track.map(p => p.x), ry = track.map(p => p.y);
        const minX = Math.min(...rx), maxX = Math.max(...rx), minY = Math.min(...ry), maxY = Math.max(...ry);
        const span = Math.max(maxX - minX, maxY - minY);

        const labelOffset = span * 0.045;
        const corners = (circuitData?.corners ?? []).map(k => {
            const at = rotate(k.trackPosition, rotation, c);
            const a = ((k.angle + rotation) * Math.PI) / 180;
            return { n: k.number, at, label: { x: at.x + labelOffset * Math.cos(a), y: at.y + labelOffset * Math.sin(a) } };
        });

        // Start/finish tick: perpendicular to the direction of travel at the first point.
        const ahead = track[Math.min(5, track.length - 1)];
        const dx = ahead.x - track[0].x, dy = ahead.y - track[0].y, dl = Math.hypot(dx, dy) || 1;
        const tick = span * 0.02;
        const startLine = [
            { x: track[0].x - (dy / dl) * tick, y: track[0].y + (dx / dl) * tick },
            { x: track[0].x + (dy / dl) * tick, y: track[0].y - (dx / dl) * tick },
        ];

        const pad = span * 0.08;
        return {
            track, corners, startLine, span,
            viewBox: `${minX - pad} ${-maxY - pad} ${maxX - minX + pad * 2} ${maxY - minY + pad * 2}`,
        };
    }, [circuitData, lapData]);

    const winners = useMemo(() => (delta && laps.length > 1 ? dominance(delta, laps) : []), [delta, laps]);

    const runs = useMemo(() => {
        if (!geometry) return [];
        if (winners.length === 0) return [{ color: laps.length === 1 ? laps[0].color : 'var(--baseline)', pts: geometry.track }];
        return colourRuns(geometry.track, winners, laps);
    }, [geometry, winners, laps]);

    const share = useMemo(() => {
        const counts = new Array(laps.length).fill(0);
        winners.forEach(w => counts[w]++);
        return counts.map(c => (winners.length ? Math.round((c / winners.length) * 100) : 0));
    }, [winners, laps.length]);

    if (circuitData === null && lapData !== undefined && lapData.length === 0) return (
        <div className="flex items-center justify-center h-full text-sm text-ink-3">No track data for this lap</div>
    );

    if (!geometry) return (
        <div className="flex items-center justify-center gap-2 h-full text-sm text-ink-3">
            <span className="spinner" aria-hidden="true" />
            Loading track…
        </div>
    );

    const { track, corners, startLine, span, viewBox } = geometry;
    const stroke = span * 0.014;
    const outlineStroke = stroke * 1.7;
    const labelR = span * 0.016;
    const marker = hoveredPct != null
        ? track[Math.round(Math.min(1, Math.max(0, hoveredPct)) * (track.length - 1))]
        : null;

    return (
        <div className="flex flex-col h-full w-full">
            <svg viewBox={viewBox} className="w-full flex-1 min-h-0">
                {/* White border under the coloured runs */}
                <path d={toPath(track)} fill="none" stroke="var(--ink)" strokeWidth={outlineStroke}
                      strokeLinecap="round" strokeLinejoin="round" />
                {runs.map((r, i) => (
                    <path key={i} d={toPath(r.pts)} fill="none" stroke={r.color} strokeWidth={stroke}
                          strokeLinecap="butt" strokeLinejoin="round" />
                ))}
                <path d={toPath(startLine)} stroke="var(--ink)" strokeWidth={stroke * 0.6} strokeLinecap="round" />

                {corners.map(k => (
                    <g key={k.n}>
                        <line x1={k.at.x} y1={-k.at.y} x2={k.label.x} y2={-k.label.y}
                              stroke="var(--ink-3)" strokeWidth={span * 0.002} />
                        <circle cx={k.label.x} cy={-k.label.y} r={labelR} fill="#111" stroke="var(--ink-3)"
                                strokeWidth={span * 0.002} />
                        <text x={k.label.x} y={-k.label.y} fill="var(--ink)" fontSize={labelR * 1.15}
                              fontWeight={600} textAnchor="middle" dominantBaseline="central">
                            {k.n}
                        </text>
                    </g>
                ))}

                {marker && (
                    <circle cx={marker.x} cy={-marker.y} r={stroke * 1.1} fill="var(--ink)"
                            stroke="#111" strokeWidth={stroke * 0.45} pointerEvents="none" />
                )}
            </svg>

            {winners.length > 0 && (
                <div className="flex flex-wrap justify-center gap-x-4 gap-y-1 pt-2 text-[12px]">
                    {laps.map((l, i) => (
                        <span key={`${l.driver_number}-${l.lap_number}`} className="flex items-center gap-1.5">
                            <span className="w-2.5 h-2.5 rounded-full" style={{ background: l.color }} />
                            <span className="font-medium">{l.label}</span>
                            <span className="text-ink-3 tabular-nums">{share[i]}%</span>
                        </span>
                    ))}
                </div>
            )}
        </div>
    );
}
