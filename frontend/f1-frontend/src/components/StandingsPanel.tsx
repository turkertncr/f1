import { useState } from 'react';
import type { DriverProgressionRound, DriverStanding, TeamStanding } from '../types';
import { Card, CardHeader, EmptyState, LoadingState, SegToggle } from './ui';
import BarChart from './charts/BarChart';
import LineChart from './charts/LineChart';
import type { LineSeries } from './charts/LineChart';

interface StandingsProps<T> {
  year: number;
  standings: T[];
  loading: boolean;
  error: boolean;
}

const TOP = 10;

export function DriverStandingsCard({ year, standings, loading, error }: StandingsProps<DriverStanding>) {
  const [showAll, setShowAll] = useState(false);
  const leader = standings[0]?.points ?? 0;
  const rows = showAll ? standings : standings.slice(0, TOP);

  return (
    <Card>
      <CardHeader
        title="Driver standings"
        sub={showAll || standings.length <= TOP ? `${year} · all drivers` : `${year} · top ${TOP}`}
        action={standings.length > TOP && (
          <button className="btn btn-sm" onClick={() => setShowAll(s => !s)}>
            {showAll ? `Show top ${TOP}` : `Show all ${standings.length}`}
          </button>
        )}
      />
      {loading ? (
        <LoadingState label="Loading standings…" />
      ) : error || standings.length === 0 ? (
        <EmptyState>No standings available for {year}</EmptyState>
      ) : (
        <div className="overflow-x-auto">
          <table className="data-table">
            <thead>
              <tr>
                <th className="pos">#</th>
                <th>Driver</th>
                <th className="num">No.</th>
                <th className="num">Gap</th>
                <th className="num">Pts</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((s, i) => (
                <tr key={`${s.driver_number}-${s.full_name}`}>
                  <td className="pos">{i + 1}</td>
                  <td>
                    <span className="team-bar" style={{ backgroundColor: `#${s.team_color || '555555'}` }}></span>
                    <span className="font-medium">{s.full_name ?? `Driver #${s.driver_number}`}</span>
                  </td>
                  <td className="num text-ink-3">{s.driver_number}</td>
                  <td className="num text-ink-3">{i === 0 ? '–' : `−${leader - s.points}`}</td>
                  <td className="num font-semibold">{s.points}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </Card>
  );
}

type View = 'chart' | 'table';

export function ConstructorsCard({ year, standings, loading, error }: StandingsProps<TeamStanding>) {
  const [view, setView] = useState<View>('chart');

  return (
    <Card>
      <CardHeader
        title="Constructors"
        sub={`${year} · championship points`}
        action={<SegToggle<View> value={view} onChange={setView} options={[{ value: 'chart', label: 'Chart' }, { value: 'table', label: 'Table' }]} />}
      />
      {loading ? (
        <LoadingState label="Loading standings…" />
      ) : error || standings.length === 0 ? (
        <EmptyState>No standings available for {year}</EmptyState>
      ) : view === 'chart' ? (
        <BarChart
          ariaLabel="Constructors' championship points"
          valueTitle="Points"
          items={standings.map(s => ({ key: s.team_name, label: s.team_name, value: s.points }))}
        />
      ) : (
        <div className="overflow-x-auto">
          <table className="data-table">
            <thead>
              <tr>
                <th className="pos">#</th>
                <th>Team</th>
                <th className="num">Pts</th>
              </tr>
            </thead>
            <tbody>
              {standings.map((s, i) => (
                <tr key={s.team_name}>
                  <td className="pos">{i + 1}</td>
                  <td>
                    <span className="team-bar" style={{ backgroundColor: `#${s.team_colour || '555555'}` }} />
                    <span className="font-medium">{s.team_name}</span>
                  </td>
                  <td className="num font-semibold">{s.points}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </Card>
  );
}

const SERIES_COLORS = ['var(--series-1)', 'var(--series-2)', 'var(--series-3)', 'var(--series-4)'];

// "Abu Dhabi Grand Prix" -> "ABU", "São Paulo Grand Prix" -> "SAO"
const shortMeetingName = (name: string) =>
  name.normalize('NFD').replace(/\p{Diacritic}/gu, '').replace(/[^A-Za-z]/g, '').slice(0, 3).toUpperCase();

const lastName = (name: string | null, num: number) => (name ? name.split(' ').slice(-1)[0] : `#${num}`);

export function TitleFightCard({ year, rounds, loading, error }: { year: number; rounds: DriverProgressionRound[]; loading: boolean; error: boolean }) {
  // Top 4 by points after the latest round
  const latest = rounds[rounds.length - 1];
  const top4 = latest ? [...latest.standings].sort((a, b) => b.points - a.points).slice(0, 4) : [];

  const series: LineSeries[] = top4.map((d, i) => ({
    key: String(d.driver_number),
    name: lastName(d.full_name, d.driver_number),
    color: SERIES_COLORS[i],
    values: rounds.map(r => r.standings.find(s => s.driver_number === d.driver_number)?.points ?? null),
  }));

  return (
    <Card>
      <CardHeader title="Title fight" sub={`${year} · cumulative points, top 4 drivers`} />
      {loading ? (
        <LoadingState label="Loading points progression…" />
      ) : error || rounds.length === 0 || series.length === 0 ? (
        <EmptyState>Points progression isn't available for {year} yet</EmptyState>
      ) : (
        <LineChart
          ariaLabel="Cumulative championship points by round, top 4 drivers"
          xLabels={rounds.map(r => r.country_code || shortMeetingName(r.meeting_name))}
          xTitles={rounds.map(r => `R${r.round} · ${r.meeting_name}`)}
          series={series}
          yMin={0}
          formatTip={v => `${v} pts`}
        />
      )}
    </Card>
  );
}
