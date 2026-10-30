import {useEffect, useState} from 'react';
import {Activity} from 'lucide-react';
import {getResults} from '../services/api';
import type {Result} from '../types';
import {Card, CardHeader, EmptyState, LoadingState, PageHeader, Tile} from './ui';

interface Props {
    sessionKey: string;
    sessionType: string;
    meetingName: string;
    sessionName: string;
    onBack: () => void;
    onOpenCarData: () => void;
}

const isQualifying = (sessionType: string) => {
    return sessionType.toLowerCase().includes('qualifying');
};

const formatGap = (gap: string[] | null, duration: number[] | null, position: number, dnf: boolean, dns: boolean, dsq: boolean) => {
    if (dnf) return "DNF";
    if (dsq) return "DSQ";
    if (dns) return "DNS";
    if (position === 1) { // @ts-ignore
      return formatDurationToTime(duration, false);
    }
    if (!gap || gap.length === 0) return "-";

    let ret = gap[0];
    if (ret.at(0) != "+") {
        ret = "+" + ret;
    }
    return ret;
};

const formatDurationToTime = (duration: number | undefined, is_quali : boolean): string => {
    if (duration === undefined || duration === null || duration <= 0) return "-";

    const totalSeconds = duration;
    const minutes = Math.floor(totalSeconds / 60);
    const seconds = totalSeconds % 60;
    const hours = Math.floor(minutes / 60);

    if (is_quali) return `${minutes%60}:${seconds.toFixed(3).padStart(6, '0')}`; // m:ss.sss
    return `${hours}:${minutes%60}:${seconds.toFixed(3).padStart(6, '0')}`; // h:mm:ss.sss
};

const teamColor = (hex: string | null | undefined) => (hex ? (hex.startsWith('#') ? hex : `#${hex}`) : '#555555');

export default function ResultDashboard({ sessionKey, sessionType, meetingName, sessionName, onBack, onOpenCarData }: Props) {
    const [results, setResults] = useState<Result[]>([]);
    const [loading, setLoading] = useState<boolean>(true);

    useEffect(() => {
        const controller = new AbortController();

        const fetchData = async () => {
            setLoading(true);
            try {
                const data = await getResults(parseInt(sessionKey), controller.signal);
                if (!controller.signal.aborted) setResults(data);
            } catch (err) {
                console.error("Error fetching race data:", err);
            } finally {
                if (!controller.signal.aborted) setLoading(false);
            }
        };

        fetchData();

        return () => {
            controller.abort();
        };
    }, [sessionKey]);

    const qualifying = isQualifying(sessionType);

    // Time / gap text for a classified position (index is 0-based)
    const timeText = (entry: Result, index: number) =>
        qualifying
            ? formatDurationToTime(entry.duration?.[0], true)
            : formatGap(entry.gap_to_leader, entry.duration, index + 1, entry.dnf, entry.dns, entry.dsq);

    const podium = results.slice(0, 3);
    const retirements = results.filter(r => r.dnf || r.dns || r.dsq).length;

    return (
        <div className="max-w-[1280px] mx-auto px-4 pb-10">
            <PageHeader
                back={{ label: 'Overview', onClick: onBack }}
                title={meetingName}
                sub={sessionType && sessionType !== sessionName ? `${sessionName} · ${sessionType}` : sessionName}
                actions={
                    <button onClick={onOpenCarData} className="btn">
                        <Activity className="w-3.5 h-3.5" />
                        Telemetry
                    </button>
                }
            />

            {loading ? (
                <Card><LoadingState label={`Loading ${sessionName} results…`} /></Card>
            ) : results.length === 0 ? (
                <Card><EmptyState>No results available for this session</EmptyState></Card>
            ) : (
                <>
                    <div className="grid grid-cols-2 lg:grid-cols-4 gap-4 mb-4">
                        {podium.map((entry, i) => (
                            <Tile
                                key={entry.driver.driver_number}
                                label={i === 0 ? (qualifying ? 'Pole position' : 'Winner') : `P${i + 1}`}
                                value={entry.driver.full_name.split(' ').slice(-1)[0]}
                                meta={`${entry.driver.team_name} · ${timeText(entry, i)}`}
                            />
                        ))}
                        <Tile
                            label={qualifying ? 'Drivers' : 'Retirements'}
                            value={qualifying ? results.length : retirements}
                            meta={qualifying ? 'Set a time in this session' : 'DNF, DNS or DSQ'}
                        />
                    </div>

                    <Card>
                        <CardHeader title={`${sessionName} classification`} sub={`${results.length} drivers`} />
                        <div className="overflow-x-auto">
                            <table className="data-table">
                                <thead>
                                    <tr>
                                        <th className="pos">#</th>
                                        <th>Driver</th>
                                        <th className="hidden md:table-cell">Team</th>
                                        <th className="num">No.</th>
                                        {!qualifying && <th className="num hidden sm:table-cell">Laps</th>}
                                        <th className="num">{qualifying ? 'Best time' : 'Time / gap'}</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    {results.map((entry, index) => {
                                        const { driver, dnf, dns, dsq } = entry;
                                        const out = dnf || dns || dsq;
                                        const time = timeText(entry, index);
                                        return (
                                            <tr key={driver.driver_number}>
                                                <td className="pos">{index + 1}</td>
                                                <td>
                                                    <span className="team-bar" style={{ backgroundColor: teamColor(driver.team_colour) }} />
                                                    <span className="font-medium">{driver.full_name}</span>
                                                    <span className="ml-1.5 text-xs text-ink-3">{driver.name_acronym}</span>
                                                </td>
                                                <td className="hidden md:table-cell text-ink-3">{driver.team_name}</td>
                                                <td className="num text-ink-3">{driver.driver_number}</td>
                                                {!qualifying && <td className="num hidden sm:table-cell">{entry.laps || '-'}</td>}
                                                <td className={`num ${out ? 'text-bad' : qualifying && index === 0 ? 'text-fastest font-semibold' : index === 0 ? 'font-semibold' : ''}`}>
                                                    {time}
                                                </td>
                                            </tr>
                                        );
                                    })}
                                </tbody>
                            </table>
                        </div>
                    </Card>
                </>
            )}

            <p className="text-ink-3 text-xs mt-6">Data powered by OpenF1 API</p>
        </div>
    );
}
