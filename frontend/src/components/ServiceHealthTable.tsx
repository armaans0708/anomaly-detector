import { useState } from 'react';
import { useDashboardStats } from '../hooks/useApi';
import { type ServiceStat } from '../types';
import clsx from 'clsx';
import { ArrowUpDown, ChevronUp, ChevronDown, Activity } from 'lucide-react';

type SortKey = 'service' | 'anomalyCount' | 'avgScore';
type SortDir = 'asc' | 'desc';

interface ServiceHealthTableProps {
  onServiceSelect?: (service: string | undefined) => void;
  selectedService?: string;
}

export function ServiceHealthTable({ onServiceSelect, selectedService }: ServiceHealthTableProps) {
  const { data: stats, isLoading } = useDashboardStats();
  const [sortKey, setSortKey]     = useState<SortKey>('anomalyCount');
  const [sortDir, setSortDir]     = useState<SortDir>('desc');

  const services: ServiceStat[] = stats?.topAffectedServices ?? [];

  const sorted = [...services].sort((a, b) => {
    const mult = sortDir === 'asc' ? 1 : -1;
    if (sortKey === 'service') return a.service.localeCompare(b.service) * mult;
    return (a[sortKey] - b[sortKey]) * mult;
  });

  function handleSort(key: SortKey) {
    if (sortKey === key) {
      setSortDir(d => d === 'asc' ? 'desc' : 'asc');
    } else {
      setSortKey(key);
      setSortDir('desc');
    }
  }

  function getHealthStatus(avgScore: number): 'healthy' | 'degraded' | 'critical' {
    if (avgScore >= 0.85) return 'critical';
    if (avgScore >= 0.65) return 'degraded';
    return 'healthy';
  }

  const statusDot = {
    healthy:  'bg-green-500',
    degraded: 'bg-yellow-500',
    critical: 'bg-red-500 animate-pulse',
  };

  const statusLabel = {
    healthy:  'text-green-400',
    degraded: 'text-yellow-400',
    critical: 'text-red-400',
  };

  if (isLoading) {
    return <div className="text-slate-500 text-sm animate-pulse p-4">Loading service data…</div>;
  }

  if (services.length === 0) {
    return (
      <div className="flex items-center justify-center h-32 text-slate-600 text-sm">
        <Activity size={16} className="mr-2" />
        No service data yet
      </div>
    );
  }

  return (
    <div className="overflow-x-auto">
      <table className="w-full text-sm">
        <thead>
          <tr className="border-b border-slate-700">
            {(['service', 'anomalyCount', 'avgScore'] as SortKey[]).map(key => (
              <th
                key={key}
                className="text-left py-2 px-3 text-xs uppercase tracking-wider text-slate-500 cursor-pointer select-none hover:text-slate-300 transition-colors"
                onClick={() => handleSort(key)}
              >
                <div className="flex items-center gap-1">
                  {key === 'service'      ? 'Service'        :
                   key === 'anomalyCount' ? 'Anomalies'      :
                                           'Avg Score'}
                  {sortKey === key ? (
                    sortDir === 'desc' ? <ChevronDown size={12} /> : <ChevronUp size={12} />
                  ) : (
                    <ArrowUpDown size={12} className="opacity-30" />
                  )}
                </div>
              </th>
            ))}
            <th className="text-left py-2 px-3 text-xs uppercase tracking-wider text-slate-500">
              Status
            </th>
          </tr>
        </thead>
        <tbody>
          {sorted.map(svc => {
            const health   = getHealthStatus(svc.avgScore);
            const isActive = selectedService === svc.service;

            return (
              <tr
                key={svc.service}
                onClick={() => onServiceSelect?.(isActive ? undefined : svc.service)}
                className={clsx(
                  'border-b border-slate-800 cursor-pointer transition-colors',
                  isActive ? 'bg-blue-500/10' : 'hover:bg-slate-800/50'
                )}
              >
                <td className="py-2.5 px-3">
                  <span className="font-mono text-xs text-slate-200">{svc.service}</span>
                </td>
                <td className="py-2.5 px-3">
                  <span className="font-mono text-xs text-slate-300">{svc.anomalyCount}</span>
                </td>
                <td className="py-2.5 px-3">
                  <span className="font-mono text-xs text-slate-300">
                    {(svc.avgScore * 100).toFixed(1)}%
                  </span>
                </td>
                <td className="py-2.5 px-3">
                  <div className="flex items-center gap-1.5">
                    <div className={clsx('w-2 h-2 rounded-full', statusDot[health])} />
                    <span className={clsx('text-xs capitalize', statusLabel[health])}>
                      {health}
                    </span>
                  </div>
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
    </div>
  );
}
