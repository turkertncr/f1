import { useEffect, useState } from 'react';
import { getDriverProgression } from '../services/api';
import type { DriverProgressionRound } from '../types';

/** Cumulative driver points after each Grand Prix of a season, sorted by round. */
export function useDriverProgression(year: number) {
    const [rounds, setRounds] = useState<DriverProgressionRound[]>([]);
    const [loading, setLoading] = useState(false);
    const [error, setError] = useState(false);

    useEffect(() => {
        const controller = new AbortController();
        const fetchProgression = async () => {
            setLoading(true);
            setError(false);
            try {
                const data = await getDriverProgression(year, controller.signal);
                setRounds([...data].sort((a, b) => a.round - b.round));
            } catch (err) {
                if (!controller.signal.aborted) {
                    console.error('Failed to fetch points progression', err);
                    setRounds([]);
                    setError(true);
                }
            } finally {
                if (!controller.signal.aborted) setLoading(false);
            }
        };
        fetchProgression();
        return () => controller.abort();
    }, [year]);

    return { rounds, loading, error };
}
