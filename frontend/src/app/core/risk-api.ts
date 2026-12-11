import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { ApiClient } from './api-client';

export type RiskStatus = 'OK' | 'NOT_ENOUGH_HISTORY' | 'NO_ROUTE' | 'NO_LESSON' | 'NO_CONNECTION';
export type RiskLevel = 'LOW' | 'MEDIUM' | 'HIGH';

/**
 * `GET /api/me/risk` (F11, #138): how often the connection to the next first lesson was late on the same weekday,
 * from recorded delays. Baseline "based on averages"; fields are null when there is nothing to assess.
 */
export interface RiskResult {
  status: RiskStatus;
  routeId: number | null;
  /** Day of the lesson, e.g. 2026-11-19. */
  date: string | null;
  /** ISO weekday of `date`, 1 = Monday. */
  weekday: number | null;
  /** Every line of the trip, "3 > 19" with a change. */
  connection: string | null;
  plannedDeparture: string | null;
  level: RiskLevel | null;
  /** Minutes; 0 for low risk, null without enough history. */
  suggestedBuffer: number | null;
  currentBuffer: number | null;
  /** How much earlier the student leaves with the suggested buffer; 0 if the route's buffer covers it. */
  leaveEarlierMinutes: number | null;
  history: {
    line: string;
    stopId: string;
    plannedTime: string;
    from: string;
    to: string;
    /** Recorded runs with a known delay: "based on N recorded mornings". */
    runs: number;
    lateRuns: number;
    latePercent: number | null;
    lateAfterMinutes: number;
    p80Delay: number | null;
  } | null;
}

@Injectable({ providedIn: 'root' })
export class RiskApi {
  private readonly api = inject(ApiClient);

  get(): Observable<RiskResult> {
    return this.api.get<RiskResult>('/api/me/risk');
  }

  /** Stores the suggested buffer on the route, so the leave-by time moves earlier. */
  acceptBuffer(
    routeId: number,
    date: string,
  ): Observable<{ routeId: number; bufferMinutes: number }> {
    return this.api.post(`/api/me/risk/buffer?routeId=${routeId}&date=${date}`, null);
  }
}
