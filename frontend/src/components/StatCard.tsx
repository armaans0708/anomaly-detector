import { type ReactNode } from 'react';
import clsx from 'clsx';

interface StatCardProps {
  label:     string;
  value:     string | number;
  icon:      ReactNode;
  trend?:    'up' | 'down' | 'neutral';
  highlight?: 'green' | 'yellow' | 'red' | 'blue';
  sublabel?: string;
}

const highlightStyles = {
  green:  'border-green-500/30 bg-green-500/5',
  yellow: 'border-yellow-500/30 bg-yellow-500/5',
  red:    'border-red-500/30 bg-red-500/5',
  blue:   'border-blue-500/30 bg-blue-500/5',
};

const iconStyles = {
  green:  'text-green-400',
  yellow: 'text-yellow-400',
  red:    'text-red-400',
  blue:   'text-blue-400',
};

export function StatCard({ label, value, icon, highlight = 'blue', sublabel }: StatCardProps) {
  return (
    <div className={clsx(
      'rounded-xl border p-5 transition-all duration-200 hover:scale-[1.02]',
      'bg-slate-800/60 backdrop-blur-sm',
      highlightStyles[highlight]
    )}>
      <div className="flex items-start justify-between">
        <div>
          <p className="text-xs font-medium uppercase tracking-widest text-slate-400 mb-1">
            {label}
          </p>
          <p className="text-3xl font-bold text-slate-100 font-mono">
            {value}
          </p>
          {sublabel && (
            <p className="text-xs text-slate-500 mt-1">{sublabel}</p>
          )}
        </div>
        <div className={clsx('p-2 rounded-lg bg-slate-700/50', iconStyles[highlight])}>
          {icon}
        </div>
      </div>
    </div>
  );
}
