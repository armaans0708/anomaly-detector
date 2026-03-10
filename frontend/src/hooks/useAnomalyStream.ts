import { useEffect, useRef, useState } from 'react';
import type { AnomalyEvent } from '../types';

const MAX_FEED_SIZE = 50;  // Keep last 50 anomalies in the live feed

/**
 * Connects to the /api/anomalies/stream SSE endpoint and
 * maintains a live feed of recent anomaly events.
 *
 * Automatically reconnects on connection loss with exponential backoff.
 */
export function useAnomalyStream(serviceFilter?: string) {
  const [events, setEvents]         = useState<AnomalyEvent[]>([]);
  const [connected, setConnected]   = useState(false);
  const [error, setError]           = useState<string | null>(null);
  const esRef                       = useRef<EventSource | null>(null);
  const reconnectTimer              = useRef<ReturnType<typeof setTimeout>>();
  const reconnectDelay              = useRef(1000);

  useEffect(() => {
    function connect() {
      if (esRef.current) {
        esRef.current.close();
      }

      const url = `/api/anomalies/stream`;
      const es  = new EventSource(url);
      esRef.current = es;

      es.addEventListener('connected', () => {
        setConnected(true);
        setError(null);
        reconnectDelay.current = 1000;  // Reset backoff on successful connect
      });

      es.addEventListener('anomaly', (e: MessageEvent) => {
        try {
          const event: AnomalyEvent = JSON.parse(e.data);

          // Apply client-side service filter if set
          if (serviceFilter && event.service !== serviceFilter) return;

          setEvents(prev => {
            const updated = [event, ...prev];
            return updated.slice(0, MAX_FEED_SIZE);
          });
        } catch (err) {
          console.warn('Failed to parse SSE event:', e.data);
        }
      });

      es.onerror = () => {
        setConnected(false);
        es.close();
        esRef.current = null;

        // Exponential backoff: 1s, 2s, 4s, 8s, max 30s
        const delay = Math.min(reconnectDelay.current, 30_000);
        reconnectDelay.current = delay * 2;

        setError(`Reconnecting in ${delay / 1000}s…`);
        reconnectTimer.current = setTimeout(connect, delay);
      };
    }

    connect();

    return () => {
      esRef.current?.close();
      if (reconnectTimer.current) clearTimeout(reconnectTimer.current);
    };
  }, [serviceFilter]);

  const clearFeed = () => setEvents([]);

  return { events, connected, error, clearFeed };
}
