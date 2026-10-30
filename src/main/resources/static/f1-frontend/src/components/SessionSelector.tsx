import { useState, useEffect } from 'react';
import { ChevronRight } from 'lucide-react';
import { getMeetings, getSessions } from '../services/api';
import type { Meeting, Session } from '../types';
import { Spinner } from './ui';

interface Props {
  year: number;
  onSessionSelect: (sessionKey: string, sessionType: string, meetingName: string, sessionName: string) => void;
}

export default function SessionSelector({ year, onSessionSelect }: Props) {
  // --- State ---
  const [meetings, setMeetings] = useState<Meeting[]>([]);
  const [selectedMeetingKey, setSelectedMeetingKey] = useState<string>('');

  const [sessions, setSessions] = useState<Session[]>([]);
  const [selectedSessionKey, setSelectedSessionKey] = useState<string>('');

  const [loading, setLoading] = useState(false);

  const selectedMeeting = meetings.find(m => m.meeting_key.toString() === selectedMeetingKey);
  const selectedSession = sessions.find(s => s.session_key.toString() === selectedSessionKey);

  // --- 1. Fetch Meetings when Year changes ---
  useEffect(() => {
    const fetchMeetings = async () => {
      setLoading(true);
      try {
        const res = await getMeetings(year);
        setMeetings(res);
      } catch (err) {
        console.error("Failed to fetch meetings", err);
        setMeetings([]);
      } finally {
        setSelectedMeetingKey('');
        setSessions([]);
        setSelectedSessionKey('');
        setLoading(false);
      }
    };
    fetchMeetings();
  }, [year]);

  // --- 2. Fetch Sessions when Meeting changes ---
  useEffect(() => {
    if (!selectedMeetingKey) return;

    const fetchSessions = async () => {
      setLoading(true);
      try {
        const res = await getSessions(parseInt(selectedMeetingKey));
        setSessions(res);
        setSelectedSessionKey('');
      } catch (err) {
        console.error("Failed to fetch sessions", err);
      } finally {
        setLoading(false);
      }
    };
    fetchSessions();
  }, [selectedMeetingKey]);

  // --- Handle Form Submission ---
  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (selectedSessionKey && selectedMeeting && selectedSession) {
      onSessionSelect(selectedSessionKey, selectedSession.session_type, selectedMeeting.meeting_name, selectedSession.session_name);
    }
  };

  return (
    <form onSubmit={handleSubmit} className="grid grid-cols-1 sm:grid-cols-[minmax(0,1fr)_minmax(0,1fr)_auto] gap-3 items-end">
      <div className="min-w-0">
        <label className="field-label" htmlFor="meeting">Grand Prix</label>
        <select
          id="meeting"
          value={selectedMeetingKey}
          onChange={(e) => setSelectedMeetingKey(e.target.value)}
          disabled={meetings.length === 0 || loading}
          className="select w-full"
        >
          <option value="" disabled>Select Grand Prix…</option>
          {meetings.map((m) => (
            <option key={m.meeting_key} value={m.meeting_key}>
              {m.meeting_name} · {m.location}
            </option>
          ))}
        </select>
      </div>

      <div className="min-w-0">
        <label className="field-label" htmlFor="session">Session</label>
        <select
          id="session"
          value={selectedSessionKey}
          onChange={(e) => setSelectedSessionKey(e.target.value)}
          disabled={!selectedMeetingKey || sessions.length === 0 || loading}
          className="select w-full"
        >
          <option value="" disabled>Select session…</option>
          {sessions.map((s) => (
            <option key={s.session_key} value={s.session_key}>
              {s.session_name}
            </option>
          ))}
        </select>
      </div>

      <button type="submit" disabled={!selectedSessionKey || loading} className="btn btn-primary h-[34px]">
        {loading ? <Spinner /> : <>View results <ChevronRight className="w-4 h-4" /></>}
      </button>
    </form>
  );
}
