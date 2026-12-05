import { useEffect, useState, useCallback } from 'react';
import ComparisonPanel from './ComparisonPanel';
import type { ComparisonEntry } from './ComparisonPanel';
import { Spinner } from './ui';

/**
 * Standalone page for the Comparison Panel.
 * Receives data from the parent page via BroadcastChannel.
 */
export default function ComparisonPage() {
    const [entries, setEntries] = useState<ComparisonEntry[]>([]);
    const [sessionKey, setSessionKey] = useState<string>('');
    const [ready, setReady] = useState(false);

    useEffect(() => {
        const channel = new BroadcastChannel('f1-comparison');

        channel.onmessage = (event) => {
            const { type, payload } = event.data;
            if (type === 'update') {
                setSessionKey(payload.sessionKey);
                setEntries(payload.entries);
                setReady(true);
            } else if (type === 'clear') {
                setEntries([]);
            }
        };

        // Request initial data from parent
        channel.postMessage({ type: 'request-data' });

        return () => channel.close();
    }, []);

    const handleRemoveEntry = useCallback((selectionId: string, lapNumber: number) => {
        const channel = new BroadcastChannel('f1-comparison');
        channel.postMessage({ type: 'remove-entry', payload: { selectionId, lapNumber } });
        channel.close();
    }, []);

    const handleClearAll = useCallback(() => {
        const channel = new BroadcastChannel('f1-comparison');
        channel.postMessage({ type: 'clear-all' });
        channel.close();
    }, []);

    const handleColorChange = useCallback((selectionId: string, newColor: string) => {
        const channel = new BroadcastChannel('f1-comparison');
        channel.postMessage({ type: 'color-change', payload: { selectionId, newColor } });
        channel.close();
    }, []);

    if (!ready || !sessionKey) {
        return (
            <div className="min-h-screen bg-page text-ink flex flex-col items-center justify-center gap-2 px-4 text-center">
                <div className="flex items-center gap-2 text-ink-2"><Spinner /> Waiting for comparison data…</div>
                <span className="text-ink-3 text-xs">Select laps on the telemetry page in the other tab</span>
            </div>
        );
    }

    return (
        <div className="min-h-screen bg-page text-ink">
            <header className="bg-surface border-b border-line">
                <div className="max-w-[1600px] mx-auto px-4 h-14 flex items-center gap-2 font-bold tracking-tight">
                    <span className="w-2.5 h-2.5 rounded-[2px] bg-accent" />
                    F1 Data
                    <span className="font-normal text-ink-3 ml-2">Lap comparison</span>
                </div>
            </header>
            <div className="p-4 md:p-6 max-w-[1600px] mx-auto">
                {entries.length > 0 ? (
                    <ComparisonPanel
                        sessionKey={sessionKey}
                        entries={entries}
                        onRemoveEntry={handleRemoveEntry}
                        onClearAll={handleClearAll}
                        onColorChange={handleColorChange}
                    />
                ) : (
                    <div className="flex flex-col items-center justify-center min-h-[60vh] gap-1 text-center">
                        <span className="text-ink-2">No laps selected</span>
                        <span className="text-ink-3 text-xs">Click laps on the telemetry page to compare them here</span>
                    </div>
                )}
            </div>
        </div>
    );
}
