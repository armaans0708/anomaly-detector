import { useAnomalyStream } from '../hooks/useAnomalyStream';
import {
  getScoreBg, getScoreColor, getLevelColor,
  formatTimestamp, formatScore,
  type AnomalyEvent
} from '../types';
import clsx from 'clsx';
import { Wifi, WifiOff, Trash2, AlertTriangle } from 'lucide-react';

interface AnomalyFeedProps {
  serviceFilter?: string;
}

export function AnomalyFeed({ serviceFilter }: AnomalyFeedProps) {
  const { events, connected, error, clearFeed } = useAnomalyStream(serviceFilter);

  return (
    <div className="flex flex-col h-full">
      {/* Header */}
      <div className="flex items-center justify-between mb-4">
        <div className="flex items-center gap-2">
          <h2 className="text-lg font-semibold text-slate-100">Live Anomaly Feed</h2>
          <ConnectionBadge connected={connected} error={error} />
        </div>
        <div className="flex items-center gap-2">
          <span className="text-xs text-slate-500 font-mono">
            {events.length} events
          </span>
          <button
            onClick={clearFeed}
            className="p-1.5 rounded text-slate-500 hover:text-slate-300 hover:bg-slate-700 transition-colors"
            title="Clear feed"
          >
            <Trash2 size={14} />
          </button>
        </div>
      </div>

      {/* Feed */}
      <div className="flex-1 overflow-y-auto space-y-2 pr-1 scrollbar-thin">
        {events.length === 0 ? (
          <EmptyState connected={connected} />
        ) : (
          events.map(event => (
            <AnomalyCard key={event.eventId} event={event} />
          ))
        )}
      </div>
    </div>
  );
}

function ConnectionBadge({ connected, error }: { connected: boolean; error: string | null }) {
  if (connected) {
    return (
      <span className="flex items-center gap-1 text-xs text-green-400 bg-green-500/10 px-2 py-0.5 rounded-full">
        <Wifi size={10} />
        LIVE
      </span>
    );
  }
  return (
    <span className="flex items-center gap-1 text-xs text-red-400 bg-red-500/10 px-2 py-0.5 rounded-full">
      <WifiOff size={10} />
      {error ?? 'DISCONNECTED'}
    </span>
  );
}

function AnomalyCard({ event }: { event: AnomalyEvent }) {
  const isCritical = event.isCritical;

  return (
    <div className={clsx(
      'rounded-lg border p-3 animate-slide-in-top transition-all',
      getScoreBg(event.anomalyScore),
      isCritical && 'ring-1 ring-red-500/30'
    )}>
      {/* Top row */}
      <div className="flex items-center justify-between mb-1.5">
        <div className="flex items-center gap-2 flex-wrap">
          <span className="font-mono text-sm font-semibold text-slate-200">
            {event.service}
          </span>
          <span className={clsx(
            'text-[10px] font-bold px-1.5 py-0.5 rounded uppercase',
            getLevelColor(event.level)
          )}>
            {event.level}
          </span>
          {isCritical && (
            <span className="flex items-center gap-0.5 text-[10px] font-bold px-1.5 py-0.5 rounded uppercase bg-red-500/30 text-red-300 animate-pulse">
              <AlertTriangle size={9} />
              CRITICAL
            </span>
          )}
        </div>
        <div className="flex items-center gap-2 flex-shrink-0">
          <ScoreBadge score={event.anomalyScore} />
          <span className="text-xs text-slate-500 font-mono">
            {formatTimestamp(event.timestamp)}
          </span>
        </div>
      </div>

      {/* Message */}
      <p className="text-xs font-mono text-slate-400 truncate mb-1.5">
        {event.message}
      </p>

      {/* Bottom row: metadata */}
      <div className="flex items-center gap-3 text-[10px] text-slate-600 font-mono">
        <span>HTTP {event.statusCode}</span>
        <span>{event.responseTimeMs.toFixed(0)}ms</span>
        <span>{event.host}</span>
      </div>
    </div>
  );
}

function ScoreBadge({ score }: { score: number }) {
  return (
    <span className={clsx(
      'text-xs font-bold font-mono px-1.5 py-0.5 rounded',
      getScoreColor(score),
      score >= 0.85 ? 'bg-red-500/20'    :
      score >= 0.75 ? 'bg-orange-500/20' :
                      'bg-yellow-500/20'
    )}>
      {formatScore(score)}
    </span>
  );
}

function EmptyState({ connected }: { connected: boolean }) {
  return (
    <div className="flex flex-col items-center justify-center h-48 text-slate-600">
      {connected ? (
        <>
          <div className="w-2 h-2 rounded-full bg-green-500 animate-pulse mb-3" />
          <p className="text-sm">Monitoring for anomalies…</p>
          <p className="text-xs mt-1">Events will appear here in real-time</p>
        </>
      ) : (
        <>
          <WifiOff size={24} className="mb-3" />
          <p className="text-sm">Connecting to stream…</p>
        </>
      )}
    </div>
  );
}
