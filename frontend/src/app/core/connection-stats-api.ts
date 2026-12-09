import { inject, Injectable } from '@angular/core';
import { ApiClient } from './api-client';

export interface DelaySummary {
  recordedRuns: number;
  measuredRuns: number;
  lateRuns: number;
  latePercent: number | null;
  averageDelay: number | null;
  p90Delay: number | null;
}

export interface ConnectionStats {
  line: string;
  stopId: string;
  plannedTime: string;
  summary: DelaySummary;
  weekdays: { day: number; summary: DelaySummary }[];
}

export interface StatsFilter {
  from: string;
  to: string;
  stop: string | null;
  line: string | null;
}

export interface StatsReport extends StatsFilter {
  lateAfterMinutes: number;
  stops: { id: string; name: string }[];
  lines: string[];
  connections: ConnectionStats[];
}

@Injectable({ providedIn: 'root' })
export class ConnectionStatsApi {
  private readonly api = inject(ApiClient);

  list(filter?: StatsFilter) {
    return this.api.get<StatsReport>(`/api/stats/connections${this.query(filter)}`);
  }

  csvUrl(filter: StatsFilter) {
    return this.api.url(`/api/stats/connections/csv${this.query(filter)}`);
  }

  private query(filter?: StatsFilter) {
    if (!filter) return '';
    const params = new URLSearchParams({ from: filter.from, to: filter.to });
    if (filter.stop) params.set('stop', filter.stop);
    if (filter.line) params.set('line', filter.line);
    return `?${params}`;
  }
}
