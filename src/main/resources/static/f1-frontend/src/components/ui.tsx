import type { ReactNode } from 'react';
import { ArrowLeft } from 'lucide-react';

// Small shared building blocks for the Clean Dark style.

export function Card({ children, className = '' }: { children: ReactNode; className?: string }) {
    return <section className={`card ${className}`}>{children}</section>;
}

export function CardHeader({ title, sub, action }: { title: ReactNode; sub?: ReactNode; action?: ReactNode }) {
    return (
        <div className="flex items-start justify-between gap-3 mb-3">
            <div className="min-w-0">
                <div className="card-title">{title}</div>
                {sub && <div className="card-sub">{sub}</div>}
            </div>
            {action}
        </div>
    );
}

export function Tile({ label, value, meta }: { label: ReactNode; value: ReactNode; meta?: ReactNode }) {
    return (
        <div className="card">
            <div className="tile-label">{label}</div>
            <div className="tile-value truncate">{value}</div>
            {meta && <div className="tile-meta">{meta}</div>}
        </div>
    );
}

export function PageHeader({ title, sub, back, actions }: {
    title: ReactNode;
    sub?: ReactNode;
    back?: { label: string; onClick: () => void };
    actions?: ReactNode;
}) {
    return (
        <div className="pt-6 pb-4">
            {back && (
                <button onClick={back.onClick} className="mb-3 inline-flex items-center gap-1.5 text-[13px] text-ink-3 hover:text-ink cursor-pointer">
                    <ArrowLeft className="w-3.5 h-3.5" />
                    {back.label}
                </button>
            )}
            <div className="flex flex-wrap items-end justify-between gap-4">
                <div className="min-w-0">
                    <h1 className="text-[22px] font-semibold tracking-tight">{title}</h1>
                    {sub && <p className="text-ink-2 mt-0.5">{sub}</p>}
                </div>
                {actions && <div className="flex items-center gap-2">{actions}</div>}
            </div>
        </div>
    );
}

export function SegToggle<T extends string>({ options, value, onChange }: {
    options: { value: T; label: string }[];
    value: T;
    onChange: (v: T) => void;
}) {
    return (
        <div className="seg">
            {options.map(o => (
                <button key={o.value} type="button" className={o.value === value ? 'on' : ''} onClick={() => onChange(o.value)}>
                    {o.label}
                </button>
            ))}
        </div>
    );
}

/** Color dot that opens the native color picker when clicked. */
export function ColorSwatch({ color, onChange }: { color: string; onChange?: (color: string) => void }) {
    if (!onChange) {
        return <span className="w-2.5 h-2.5 rounded-full shrink-0" style={{ backgroundColor: color }} />;
    }
    return (
        <label className="cursor-pointer relative w-2.5 h-2.5 shrink-0 rounded-full ring-1 ring-line-strong hover:ring-ink-3" title="Change color">
            <span className="block w-full h-full rounded-full" style={{ backgroundColor: color }} />
            <input
                type="color"
                value={color}
                onChange={e => onChange(e.target.value)}
                className="absolute inset-0 opacity-0 w-full h-full cursor-pointer"
            />
        </label>
    );
}

export function Spinner({ className = '' }: { className?: string }) {
    return <span className={`spinner ${className}`} aria-hidden="true" />;
}

export function LoadingState({ label, className = 'py-12' }: { label: string; className?: string }) {
    return (
        <div className={`flex items-center justify-center gap-2 text-sm text-ink-3 ${className}`}>
            <Spinner />
            {label}
        </div>
    );
}

export function EmptyState({ children, className = 'py-12' }: { children: ReactNode; className?: string }) {
    return <div className={`flex items-center justify-center text-center text-sm text-ink-3 ${className}`}>{children}</div>;
}
