import { useState } from 'react';
import { useDashboardStats } from '../hooks/useApi';
import { useAnomalyStream } from '../hooks/useAnomalyStream';
import { StatCard } from '../components/StatCard';
import { AnomalyFeed } from '../components/AnomalyFeed';
import { AnomalyChart } from '../components/AnomalyChart';
import { ServiceHealthTable } from '../components/ServiceHealthTable';
import { AlertConfigPanel } from '../components/AlertConfigPanel';
import { getSystemStatus } from '../types';
import clsx from 'clsx';
import {
  Activity, AlertTriangle, BarChart3, Server,
  Settings, RefreshCw, Terminal
} from 'lucide-react';

export function Dashboard() {
  const [selectedService, setSelectedService] = useState<string | undefined>();
  const [showConfig, setShowConfig]           = useState(false);

  const { data: stats, isLoading, refetch, isFetching } = useDashboardStats();
  const { events: liveEvents }                           = useAnomalyStream(selectedService);

  const status       = getSystemStatus(stats?.anomalyRate ?? 0);
  const anomalyRate  = stats?.anomalyRate ?? 0;

  const statusConfig = {
    healthy:  { label: 'All Systems Nominal', color: 'bg-green-500',  text: 'text-green-400' },
    degraded: { label: 'Anomalies Detected',  color: 'bg-yellow-500', text: 'text-yellow-400' },
    critical: { label: 'Critical Anomalies',  color: 'bg-red-500',    text: 'text-red-400' },
  };

  return (
    <div className="min-h-screen bg-slate-900 text-slate-100" style={{ fontFamily: 'Inter, system-ui, sans-serif' }}>

      {/* ── Header ──────────────────────────────────────────────────────── */}
      <header className="border-b border-slate-800 bg-slate-900/80 backdrop-blur-sm sticky top-0 z-20">
        <div className="max-w-screen-2xl mx-auto px-6 py-3 flex items-center justify-between">
          {/* Logo */}
          <div className="flex items-center gap-3">
            <div className="p-1.5 bg-blue-600 rounded-lg">
              <Terminal size={18} className="text-white" />
            </div>
            <div>
              <h1 className="text-base font-bold text-slate-100 leading-none">
                Anomaly Detector
              </h1>
              <p className="text-[10px] text-slate-500 leading-none mt-0.5">
                Real-time Log Intelligence
              </p>
            </div>
          </div>

          {/* System status */}
          <div className="flex items-center gap-2">
            <div className={clsx(
              'flex items-center gap-2 px-3 py-1.5 rounded-full border text-xs font-medium',
              status === 'healthy'  ? 'border-green-500/30 bg-green-500/10 text-green-400' :
              status === 'degraded' ? 'border-yellow-500/30 bg-yellow-500/10 text-yellow-400' :
                                     'border-red-500/30 bg-red-500/10 text-red-400'
            )}>
              <div className={clsx(
                'w-2 h-2 rounded-full',
                statusConfig[status].color,
                status !== 'healthy' && 'animate-pulse'
              )} />
              {statusConfig[status].label}
            </div>

            {selectedService && (
              <div className="flex items-center gap-1.5 px-2 py-1 bg-blue-500/10 border border-blue-500/30 rounded-full text-xs text-blue-400">
                <Server size={10} />
                {selectedService}
                <button onClick={() => setSelectedService(undefined)} className="hover:text-white">×</button>
              </div>
            )}
          </div>

          {/* Actions */}
          <div className="flex items-center gap-2">
            <button
              onClick={() => refetch()}
              className={clsx(
                'p-2 rounded-lg text-slate-400 hover:text-slate-200 hover:bg-slate-800 transition-colors',
                isFetching && 'animate-spin'
              )}
              title="Refresh"
            >
              <RefreshCw size={15} />
            </button>
            <button
              onClick={() => setShowConfig(c => !c)}
              className={clsx(
                'p-2 rounded-lg transition-colors',
                showConfig
                  ? 'text-blue-400 bg-blue-500/10'
                  : 'text-slate-400 hover:text-slate-200 hover:bg-slate-800'
              )}
              title="Alert configuration"
            >
              <Settings size={15} />
            </button>
          </div>
        </div>
      </header>

      {/* ── Main layout ──────────────────────────────────────────────────── */}
      <main className="max-w-screen-2xl mx-auto px-6 py-6 space-y-6">

        {/* Stat cards */}
        {isLoading ? (
          <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
            {[...Array(4)].map((_, i) => (
              <div key={i} className="h-28 rounded-xl bg-slate-800/40 animate-pulse" />
            ))}
          </div>
        ) : (
          <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
            <StatCard
              label="Total Logs (24h)"
              value={(stats?.totalLogs ?? 0).toLocaleString()}
              icon={<Activity size={20} />}
              highlight="blue"
              sublabel="All services"
            />
            <StatCard
              label="Anomalies Detected"
              value={(stats?.anomalyCount ?? 0).toLocaleString()}
              icon={<AlertTriangle size={20} />}
              highlight={stats?.anomalyCount ? 'yellow' : 'green'}
              sublabel="Score ≥ 65%"
            />
            <StatCard
              label="Anomaly Rate"
              value={`${anomalyRate.toFixed(1)}%`}
              icon={<BarChart3 size={20} />}
              highlight={anomalyRate > 10 ? 'red' : anomalyRate > 3 ? 'yellow' : 'green'}
              sublabel={anomalyRate > 10 ? '⚠ High' : anomalyRate > 3 ? '▲ Elevated' : '✓ Normal'}
            />
            <StatCard
              label="Services Monitored"
              value={stats?.topAffectedServices?.length ?? 0}
              icon={<Server size={20} />}
              highlight="blue"
              sublabel="With anomalies"
            />
          </div>
        )}

        {/* Main content grid */}
        <div className="grid grid-cols-1 xl:grid-cols-3 gap-6">

          {/* Left column: Chart + Service table */}
          <div className="xl:col-span-2 space-y-6">

            {/* Anomaly score chart */}
            <div className="bg-slate-800/40 rounded-xl border border-slate-700 p-5">
              <div className="flex items-center justify-between mb-4">
                <h2 className="text-sm font-semibold text-slate-200 flex items-center gap-2">
                  <BarChart3 size={15} className="text-blue-400" />
                  Anomaly Score — Last 60 Minutes
                </h2>
                <div className="flex items-center gap-4 text-[10px] text-slate-500">
                  <span className="flex items-center gap-1">
                    <span className="w-3 h-0.5 bg-yellow-400 inline-block" />
                    Warning 65%
                  </span>
                  <span className="flex items-center gap-1">
                    <span className="w-3 h-0.5 bg-red-400 inline-block" />
                    Critical 85%
                  </span>
                </div>
              </div>
              <AnomalyChart events={liveEvents} />
            </div>

            {/* Service health table */}
            <div className="bg-slate-800/40 rounded-xl border border-slate-700 p-5">
              <div className="flex items-center justify-between mb-4">
                <h2 className="text-sm font-semibold text-slate-200 flex items-center gap-2">
                  <Server size={15} className="text-blue-400" />
                  Service Health
                </h2>
                {selectedService && (
                  <span className="text-xs text-blue-400">
                    Filtering: {selectedService}
                  </span>
                )}
              </div>
              <ServiceHealthTable
                onServiceSelect={setSelectedService}
                selectedService={selectedService}
              />
            </div>
          </div>

          {/* Right column: Live feed + config */}
          <div className="space-y-6">
            {showConfig ? (
              <div className="bg-slate-800/40 rounded-xl border border-slate-700 p-5">
                <AlertConfigPanel />
              </div>
            ) : null}

            <div className="bg-slate-800/40 rounded-xl border border-slate-700 p-5 h-[600px] flex flex-col">
              <AnomalyFeed serviceFilter={selectedService} />
            </div>
          </div>
        </div>
      </main>

      {/* Footer */}
      <footer className="border-t border-slate-800 mt-12 py-4 px-6">
        <p className="text-xs text-slate-600 text-center font-mono">
          anomaly-detector v1.0.0 — Isolation Forest ML engine — Apache Kafka + Elasticsearch
        </p>
      </footer>
    </div>
  );
}
