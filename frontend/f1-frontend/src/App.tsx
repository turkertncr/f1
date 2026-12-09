import { useState } from 'react';
import { AnimatePresence, motion } from 'framer-motion';
import MainPage from './components/MainPage';
import ResultDashboard from './components/ResultDashboard';
import CarDataDashboard from './components/CarDataDashboard';

interface SelectedSession {
  sessionKey: string;
  sessionType: string;
  meetingName: string;
  sessionName: string;
}

type View = 'selector' | 'results' | 'cardata';

const YEARS = ['2026', '2025', '2024', '2023'];

const NAV: { view: View; label: string }[] = [
  { view: 'selector', label: 'Overview' },
  { view: 'results', label: 'Results' },
  { view: 'cardata', label: 'Telemetry' },
];

export default function App() {
  const [selectedSession, setSelectedSession] = useState<SelectedSession | null>(null);
  const [view, setView] = useState<View>('selector');
  const [year, setYear] = useState<string>('2026');

  const handleSessionSelect = (key: string, type: string, meetingName: string, sessionName: string) => {
    setSelectedSession({ sessionKey: key, sessionType: type, meetingName, sessionName });
    setView('results');
  };

  // The last picked session stays available in the nav after going back.
  const handleBack = () => setView('selector');
  const handleOpenCarData = () => setView('cardata');
  const handleBackToResults = () => setView('results');

  return (
    <div className="min-h-screen bg-page text-ink">
      <header className="bg-surface border-b border-line">
        <div className="max-w-[1280px] mx-auto px-4 h-14 flex items-center gap-6">
          <button onClick={handleBack} className="flex items-center gap-2 font-bold tracking-tight cursor-pointer shrink-0">
            <span className="w-2.5 h-2.5 rounded-[2px] bg-accent" />
            {import.meta.env.VITE_APP_TITLE}
          </button>
          <nav className="flex gap-0.5 overflow-x-auto">
            {NAV.map(n => (
              <button
                key={n.view}
                onClick={() => setView(n.view)}
                disabled={n.view !== 'selector' && !selectedSession}
                className={`nav-link ${view === n.view ? 'active' : ''}`}
              >
                {n.label}
              </button>
            ))}
          </nav>
          <div className="flex-1" />
          {view === 'selector' && (
            <select className="select shrink-0" value={year} onChange={(e) => setYear(e.target.value)} aria-label="Season">
              {YEARS.map(y => <option key={y} value={y}>{y}</option>)}
            </select>
          )}
        </div>
      </header>

      <AnimatePresence mode="wait">
        <motion.main
          key={view}
          initial={{ opacity: 0 }}
          animate={{ opacity: 1 }}
          exit={{ opacity: 0 }}
          transition={{ duration: 0.15 }}
        >
          {view === 'selector' && (
            <MainPage year={parseInt(year)} onSessionSelect={handleSessionSelect} />
          )}

          {view === 'results' && selectedSession && (
            <ResultDashboard
              sessionKey={selectedSession.sessionKey}
              sessionType={selectedSession.sessionType}
              meetingName={selectedSession.meetingName}
              sessionName={selectedSession.sessionName}
              onBack={handleBack}
              onOpenCarData={handleOpenCarData}
            />
          )}

          {view === 'cardata' && selectedSession && (
            <CarDataDashboard
              sessionKey={selectedSession.sessionKey}
              sessionType={selectedSession.sessionType}
              meetingName={selectedSession.meetingName}
              sessionName={selectedSession.sessionName}
              onBack={handleBackToResults}
            />
          )}
        </motion.main>
      </AnimatePresence>
    </div>
  );
}
