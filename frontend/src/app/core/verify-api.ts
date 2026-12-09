import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { ApiClient } from './api-client';

/** How often the departure was late before the lateness day, as the student drafted it. */
export interface VerifiedHistory {
  from: string;
  to: string;
  measuredRuns: number;
  lateRuns: number;
  latePercent: number;
  /** A run counts as late above this delay. */
  lateAfterMinutes: number;
}

export type AppealBasis = 'DELAY' | 'CANCELLED' | 'TRACK_RECORD';

/** The record behind an appeal (#136), as the form teacher sees it. Times are Vienna time with their offset. */
export interface VerifiedDelay {
  /** What the appeal rests on: the delay, a cancellation or the departure's track record (#10). */
  basis: AppealBasis;
  line: string;
  stopId: string;
  stopName: string;
  /** Arrival at the school stop; false: departure from the home stop. */
  atSchool: boolean;
  plannedAt: string;
  /** null if cancelled or without real-time data. */
  actualAt: string | null;
  /** null without real-time data. */
  delayMinutes: number | null;
  cancelled: boolean;
  feed: string;
  source: 'TIMETABLE' | 'PREDICTION';
  recordedAt: string;
  /** Only for TRACK_RECORD. */
  history: VerifiedHistory | null;
}

/** `GET /api/appeals/verify/{token}` (#136): public, 404 for unknown, changed, expired or revoked links. */
@Injectable({ providedIn: 'root' })
export class VerifyApi {
  private readonly api = inject(ApiClient);

  verify(token: string): Observable<VerifiedDelay> {
    return this.api.get<VerifiedDelay>(`/api/appeals/verify/${encodeURIComponent(token)}`);
  }
}
