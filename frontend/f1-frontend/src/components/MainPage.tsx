import SessionSelector from './SessionSelector';
import { DriverStandingsCard, ConstructorsCard, TitleFightCard } from './StandingsPanel';
import { useDriverProgression } from '../hooks/useDriverProgression';
import { Card, CardHeader, PageHeader, Tile } from './ui';
import { useStandings } from '../hooks/useStandings';

interface Props {
  year: number;
  onSessionSelect: (sessionKey: string, sessionType: string, meetingName: string, sessionName: string) => void;
}

const surname = (name: string | null) => (name ? name.split(' ').slice(-1)[0] : '');

export default function MainPage({ year, onSessionSelect }: Props) {
  const standings = useStandings(year);
  const progression = useDriverProgression(year);
  const [d1, d2] = standings.drivers;
  const [t1, t2] = standings.teams;
  const pending = standings.loading ? '…' : '–';

  return (
    <div className="max-w-[1280px] mx-auto px-4 pb-10">
      <PageHeader title={`${year} season`} sub="Championship standings and session results" />

      <div className="grid grid-cols-2 lg:grid-cols-4 gap-4 mb-4">
        <Tile
          label="Drivers' leader"
          value={d1 ? `${d1.points} pts` : pending}
          meta={d1 ? `${d1.full_name ?? `#${d1.driver_number}`}${d2 ? ` · +${d1.points - d2.points} over ${surname(d2.full_name) || `#${d2.driver_number}`}` : ''}` : 'No data yet'}
        />
        <Tile
          label="Constructors' leader"
          value={t1 ? `${t1.points} pts` : pending}
          meta={t1 ? `${t1.team_name}${t2 ? ` · +${t1.points - t2.points} over ${t2.team_name}` : ''}` : 'No data yet'}
        />
        <Card className="col-span-2">
          <CardHeader title="Session analysis" sub="Pick a Grand Prix and session to see results and telemetry" />
          <SessionSelector year={year} onSessionSelect={onSessionSelect} />
        </Card>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-[minmax(0,3fr)_minmax(0,2fr)] gap-4 items-start">
        <div className="flex flex-col gap-4 min-w-0">
          <TitleFightCard year={year} rounds={progression.rounds} loading={progression.loading} error={progression.error} />
          <DriverStandingsCard year={year} standings={standings.drivers} loading={standings.loading} error={standings.error} />
        </div>
        <ConstructorsCard year={year} standings={standings.teams} loading={standings.loading} error={standings.error} />
      </div>

      <p className="text-ink-3 text-xs mt-6">Data powered by OpenF1 API</p>
    </div>
  );
}
