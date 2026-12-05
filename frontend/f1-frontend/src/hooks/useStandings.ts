import { useEffect, useState } from 'react';
import { getDriverStandings, getTeamStandings } from '../services/api';
import type { DriverStanding, TeamStanding } from '../types';

/** Driver + constructor standings for a season, sorted by points (desc). */
export function useStandings(year: number) {
    const [drivers, setDrivers] = useState<DriverStanding[]>([]);
    const [teams, setTeams] = useState<TeamStanding[]>([]);
    const [loading, setLoading] = useState(false);
    const [error, setError] = useState(false);

    useEffect(() => {
        const controller = new AbortController();
        const fetchStandings = async () => {
            setLoading(true);
            setError(false);
            try {
                const [d, t] = await Promise.all([
                    getDriverStandings(year, controller.signal),
                    getTeamStandings(year, controller.signal),
                ]);
                setDrivers([...d].sort((a, b) => b.points - a.points));
                setTeams([...t].sort((a, b) => b.points - a.points));
            } catch (err) {
                if (!controller.signal.aborted) {
                    console.error('Failed to fetch standings', err);
                    setDrivers([]);
                    setTeams([]);
                    setError(true);
                }
            } finally {
                if (!controller.signal.aborted) setLoading(false);
            }
        };
        fetchStandings();
        return () => controller.abort();
    }, [year]);

    return { drivers, teams, loading, error };
}
