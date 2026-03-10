import { useMemo } from 'react';
import {
  LineChart, Line, XAxis, YAxis, CartesianGrid, Tooltip,
  ReferenceLine, ResponsiveContainer, Brush, Legend,
} from 'recharts';
import { type AnomalyEvent, formatTimestamp } from '../types';

interface AnomalyChartProps {
  events: AnomalyEvent[];
}

interface ChartDataPoint {
  time:        number;
  timeLabel:   string;
  score:       number;
  avgScore:    number;
  eventCount:  number;
}

/**
 * Aggregates raw events into 1-minute buckets for charting.
 * Shows individual scores AND a rolling average line.
 */
function buildChartData(events: AnomalyEvent[]): ChartDataPoint[] {
  if (events.length === 0) return [];

  // Group events into 1-minute buckets
  const buckets = new Map<number, { scores: number[]; count: number }>();
  const BUCKET_MS = 60_000;

  events.forEach(e => {
    const bucket = Math.floor(e.timestamp / BUCKET_MS) * BUCKET_MS;
    if (!buckets.has(bucket)) buckets.set(bucket, { scores: [], count: 0 });
    const b = buckets.get(bucket)!;
    b.scores.push(e.anomalyScore);
    b.count++;
  });

  const sorted = Array.from(buckets.entries())
    .sort(([a], [b]) => a - b)
    .slice(-60);  // Last 60 minutes

  return sorted.map(([time, data]) => ({
    time,
    timeLabel:  formatTimestamp(time),
    score:      Math.max(...data.scores),
    avgScore:   data.scores.reduce((s, v) => s + v, 0) / data.scores.length,
    eventCount: data.count,
  }));
}

const CustomTooltip = ({ active, payload, label }: any) => {
  if (!active || !payload?.length) return null;

  const data = payload[0]?.payload as ChartDataPoint;

  return (
    <div className="bg-slate-800 border border-slate-600 rounded-lg p-3 shadow-xl text-xs font-mono">
      <p className="text-slate-400 mb-2">{data.timeLabel}</p>
      {payload.map((p: any) => (
        <p key={p.dataKey} style={{ color: p.color }}>
          {p.name}: {(p.value * 100).toFixed(1)}%
        </p>
      ))}
      <p className="text-slate-500 mt-1">{data.eventCount} anomalies</p>
    </div>
  );
};

export function AnomalyChart({ events }: AnomalyChartProps) {
  const data = useMemo(() => buildChartData(events), [events]);

  if (data.length === 0) {
    return (
      <div className="flex items-center justify-center h-48 text-slate-600 text-sm">
        No data yet — anomalies will appear here
      </div>
    );
  }

  return (
    <div className="w-full h-64">
      <ResponsiveContainer width="100%" height="100%">
        <LineChart data={data} margin={{ top: 5, right: 20, left: 0, bottom: 5 }}>
          <CartesianGrid strokeDasharray="3 3" stroke="#1e293b" />
          <XAxis
            dataKey="timeLabel"
            tick={{ fill: '#475569', fontSize: 10, fontFamily: 'monospace' }}
            tickLine={false}
            axisLine={{ stroke: '#1e293b' }}
            interval="preserveStartEnd"
          />
          <YAxis
            domain={[0, 1]}
            tickFormatter={v => `${(v * 100).toFixed(0)}%`}
            tick={{ fill: '#475569', fontSize: 10, fontFamily: 'monospace' }}
            tickLine={false}
            axisLine={false}
            width={42}
          />
          <Tooltip content={<CustomTooltip />} />
          <Legend
            formatter={(value) => (
              <span className="text-xs text-slate-400 font-mono">{value}</span>
            )}
          />

          {/* Threshold reference lines */}
          <ReferenceLine
            y={0.65}
            stroke="#eab308"
            strokeDasharray="4 4"
            strokeWidth={1}
            label={{ value: 'Warning', fill: '#eab308', fontSize: 9, position: 'right' }}
          />
          <ReferenceLine
            y={0.85}
            stroke="#ef4444"
            strokeDasharray="4 4"
            strokeWidth={1}
            label={{ value: 'Critical', fill: '#ef4444', fontSize: 9, position: 'right' }}
          />

          <Line
            type="monotone"
            dataKey="score"
            name="Peak Score"
            stroke="#f97316"
            strokeWidth={1.5}
            dot={false}
            activeDot={{ r: 4, fill: '#f97316' }}
          />
          <Line
            type="monotone"
            dataKey="avgScore"
            name="Avg Score"
            stroke="#3b82f6"
            strokeWidth={1.5}
            dot={false}
            strokeDasharray="3 3"
            activeDot={{ r: 4, fill: '#3b82f6' }}
          />

          <Brush
            dataKey="timeLabel"
            height={20}
            stroke="#334155"
            fill="#0f172a"
            travellerWidth={6}
          />
        </LineChart>
      </ResponsiveContainer>
    </div>
  );
}
