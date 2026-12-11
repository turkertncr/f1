// Backend Response DTOs
export interface Meeting {
  meeting_key: number;
  meeting_name: string;
  country_name: string;
  location: string;
}

export interface Session {
  session_key: number;
  session_name: string;
  session_type: string;
}

export interface Driver {
  driver_number: number;
  broadcast_name: string;
  full_name: string;
  name_acronym: string;
  team_name: string;
  team_colour: string;
  headshot_url: string;
  country_code: string;
}

export interface Corner {
  number: number;
  angle: number;
  length: number;
  trackPosition: { x: number; y: number }
}

export interface Circuit {
  circuit_key: number;
  year: number;
  rotation: number;
  x: number[];
  y: number[];
  corners: Corner[]
}

export interface Result {
  dnf: boolean;
  dns: boolean;
  dsq: boolean;
  driver_number: number;
  driver: Driver;
  duration: number[] | null;
  gap_to_leader: string[] | null;
  laps: number | null;
  position: number;
}

export interface Stint {
  stint_number: number;
  lap_start: number;
  lap_end: number;
  compound: 'SOFT' | 'MEDIUM' | 'HARD' | 'INTERMEDIATE' | 'WET' | 'TEST_UNKNOWN' | 'UNKNOWN';
  tyre_age: number;
  driver_number: number;
}

export interface Lap {
  id: number;
  session_id: number;
  driver_number: number;
  // OpenF1 omits date_start / lap_duration on some laps (out laps, deleted laps, red flags)
  lap_start: string | null;
  lap_number: number;
  duration: number | null;
  is_pit_lap: boolean;
  outlier: boolean;
  sectors: number[];
  avg_speed: number;
  top_speed: number;
}

// A lap the backend gave a usable lap time for — the only kind that can be plotted or compared.
// Filter with hasLapTime() at the fetch boundary so downstream code never re-checks.
export type TimedLap = Lap & { duration: number };

export const hasLapTime = (lap: Lap): lap is TimedLap => lap.duration != null && lap.duration > 0;

export interface CarData {
  id: number;
  session_id: number;
  driver_number: number;
  date: string;
  brake: boolean;
  speed: number;
  gear: number;
  throttle: number;
  drs: number;
}

export interface Location {
  driver_number: number;
  date: string;
  x: number;
  y: number;
}

export interface Pace {
  driver: Driver;
  pace: number;
}

export interface DriverStanding {
  full_name: string | null;
  driver_number: number;
  points: number;
  team_color: string
}

export interface TeamStanding {
  team_name: string;
  points: number;
  team_colour: string | null;
}

// One entry per Grand Prix: cumulative driver points after that weekend's race.
export interface DriverProgressionPoint {
  driver_number: number;
  full_name: string | null;
  points: number;
}

export interface DriverProgressionRound {
  round: number;
  meeting_name: string;
  /** Optional 3-letter code for the axis label (OpenF1 meeting country_code, e.g. "AUT"). */
  country_code?: string | null;
  session_key: number;
  standings: DriverProgressionPoint[];
}

export interface DriverLap {
  driver_number : number;
  lap_number : number;
}

export interface Comparison {
  driver_number : number;
  lap_number : number;
  deltas: number[];
}

export interface Delta {
  session_key: number;
  reference: DriverLap;
  step_meters: number;
  comparisons: Comparison[];
}