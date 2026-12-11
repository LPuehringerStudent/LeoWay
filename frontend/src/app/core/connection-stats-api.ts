import { inject, Injectable } from '@angular/core';
import { ApiClient } from './api-client';

export interface DelaySummary {
  recordedRuns: number;
  measuredRuns: number;
  lateRuns: number;
  latePercent: number | null;
  averageDelay: number | null;
  p90Delay: number | null;
  typicalLateDelay: number | null;
}

export interface ConnectionStats {
  line: string;
  stopId: string;
  plannedTime: string;
  summary: DelaySummary;
  weekdays: { day: number; summary: DelaySummary }[];
}

export interface StatsQuery {
  from?: string;
  to?: string;
  stop: string | null;
  line: string | null;
  sort?: string;
}

export interface StatsReport extends StatsQuery {
  from: string;
  to: string;
  lateAfterMinutes: number;
  stops: { id: string; name: string }[];
  lines: string[];
  connections: ConnectionStats[];
}

@Injectable({ providedIn: 'root' })
export class ConnectionStatsApi {
  private readonly api = inject(ApiClient);

  list(filter?: StatsQuery) {
    return this.api.get<StatsReport>(`/api/stats/connections${this.query(filter)}`);
  }

  csvUrl(filter: StatsQuery) {
    return this.api.url(`/api/stats/connections/csv${this.query(filter)}`);
  }

  private query(filter?: StatsQuery) {
    if (!filter) {
      return '';
    }
    const params = new URLSearchParams();
    if (filter.from) {
      params.set('from', filter.from);
    }
    if (filter.to) {
      params.set('to', filter.to);
    }
    if (filter.stop) {
      params.set('stop', filter.stop);
    }
    if (filter.line) {
      params.set('line', filter.line);
    }
    if (filter.sort) {
      params.set('sort', filter.sort);
    }
    return params.size ? `?${params}` : '';
  }
}
