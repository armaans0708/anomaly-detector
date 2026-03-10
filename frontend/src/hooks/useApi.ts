import { useQuery } from '@tanstack/react-query';
import type {
  DashboardStats,
  AnomalyListResponse,
  AnomalyEvent,
} from '../types';

const API_BASE = '/api';

// ── Fetch helpers ─────────────────────────────────────────────────────────────

async function fetchJson<T>(url: string): Promise<T> {
  const res = await fetch(url);
  if (!res.ok) throw new Error(`HTTP ${res.status}: ${res.statusText}`);
  return res.json();
}

// ── React Query hooks ─────────────────────────────────────────────────────────

/** Fetch dashboard statistics, auto-refreshes every 30 seconds */
export function useDashboardStats() {
  return useQuery<DashboardStats>({
    queryKey:    ['dashboard-stats'],
    queryFn:     () => fetchJson<DashboardStats>(`${API_BASE}/anomalies/stats`),
    refetchInterval: 30_000,
    staleTime:   10_000,
  });
}

/** Fetch paginated anomaly list with optional filters */
export function useAnomalies(params: {
  service?:  string;
  minScore?: number;
  page?:     number;
  size?:     number;
}) {
  const qs = new URLSearchParams();
  if (params.service)  qs.set('service',  params.service);
  if (params.minScore) qs.set('minScore', String(params.minScore));
  if (params.page)     qs.set('page',     String(params.page));
  if (params.size)     qs.set('size',     String(params.size ?? 20));

  return useQuery<AnomalyListResponse>({
    queryKey:    ['anomalies', params],
    queryFn:     () => fetchJson<AnomalyListResponse>(`${API_BASE}/anomalies?${qs}`),
    refetchInterval: 15_000,
    staleTime:   5_000,
  });
}

/** Fetch list of all known services */
export function useServices() {
  return useQuery<string[]>({
    queryKey:    ['services'],
    queryFn:     () => fetchJson<string[]>(`${API_BASE}/services`),
    refetchInterval: 60_000,
    staleTime:   30_000,
  });
}
