// ── Core domain types ─────────────────────────────────────────────────────────

export interface AnomalyEvent {
  eventId:        string;
  service:        string;
  level:          'INFO' | 'WARN' | 'ERROR' | 'FATAL';
  message:        string;
  statusCode:     number;
  responseTimeMs: number;
  timestamp:      number;
  host:           string;
  anomalyScore:   number;
  isCritical:     boolean;
  severity:       'NORMAL' | 'WARNING' | 'CRITICAL';
}

export interface DashboardStats {
  totalLogs:             number;
  anomalyCount:          number;
  criticalCount:         number;
  anomalyRate:           number;
  topAffectedServices:   ServiceStat[];
  recentCritical:        AnomalyEvent[];
  modelReady:            boolean;
  connectedClients:      number;
}

export interface ServiceStat {
  service:      string;
  anomalyCount: number;
  avgScore:     number;
}

export interface ServiceHealth {
  service:        string;
  logCount:       number;
  errorRate:      number;
  avgResponseMs:  number;
  anomalyCount:   number;
  healthStatus:   'healthy' | 'degraded' | 'critical';
}

export interface AnomalyListResponse {
  data:        AnomalyEvent[];
  total:       number;
  page:        number;
  size:        number;
  totalPages:  number;
}

export interface AlertConfig {
  slackEnabled:     boolean;
  emailEnabled:     boolean;
  warningThreshold: number;
  criticalThreshold: number;
  emailRecipients:  string[];
}

// ── UI helpers ────────────────────────────────────────────────────────────────

export type SystemStatus = 'healthy' | 'degraded' | 'critical';

export function getSystemStatus(anomalyRate: number): SystemStatus {
  if (anomalyRate > 10) return 'critical';
  if (anomalyRate > 3)  return 'degraded';
  return 'healthy';
}

export function getScoreColor(score: number): string {
  if (score >= 0.85) return 'text-red-400';
  if (score >= 0.75) return 'text-orange-400';
  if (score >= 0.65) return 'text-yellow-400';
  return 'text-green-400';
}

export function getScoreBg(score: number): string {
  if (score >= 0.85) return 'bg-red-500/20 border-red-500/40';
  if (score >= 0.75) return 'bg-orange-500/20 border-orange-500/40';
  if (score >= 0.65) return 'bg-yellow-500/20 border-yellow-500/40';
  return 'bg-green-500/10 border-green-500/20';
}

export function getLevelColor(level: string): string {
  switch (level?.toUpperCase()) {
    case 'FATAL': return 'bg-red-600 text-red-100';
    case 'ERROR': return 'bg-orange-600 text-orange-100';
    case 'WARN':  return 'bg-yellow-600 text-yellow-100';
    default:      return 'bg-slate-600 text-slate-100';
  }
}

export function formatTimestamp(ts: number): string {
  return new Date(ts).toLocaleTimeString('en-US', {
    hour:   '2-digit',
    minute: '2-digit',
    second: '2-digit',
    hour12: false,
  });
}

export function formatScore(score: number): string {
  return (score * 100).toFixed(1) + '%';
}
