import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { ApiClient } from './api-client';

/** The delay record behind an appeal (#136), as the form teacher sees it. Times are Vienna time with their offset. */
export interface VerifiedDelay {
  line: string;
  stopId: string;
  stopName: string;
  /** Arrival at the school stop; false: departure from the home stop. */
  atSchool: boolean;
  plannedAt: string;
  actualAt: string;
  delayMinutes: number;
  feed: string;
  source: 'TIMETABLE' | 'PREDICTION';
  recordedAt: string;
}

/** `GET /api/appeals/verify/{token}` (#136): public, 404 for unknown, changed, expired or revoked links. */
@Injectable({ providedIn: 'root' })
export class VerifyApi {
  private readonly api = inject(ApiClient);

  verify(token: string): Observable<VerifiedDelay> {
    return this.api.get<VerifiedDelay>(`/api/appeals/verify/${encodeURIComponent(token)}`);
  }
}
