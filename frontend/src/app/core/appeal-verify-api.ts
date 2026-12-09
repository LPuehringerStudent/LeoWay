import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { ApiClient } from './api-client';

/** The recorded delay behind an appeal link (#136). Deliberately carries no student data. Times are Vienna time. */
export interface VerifiedDelay {
  line: string;
  stopId: string;
  stopName: string;
  plannedAt: string;
  actualAt: string | null;
  delayMinutes: number | null;
  cancelled: boolean;
  source: string;
  recordedAt: string;
  expiresAt: string;
}

/** `GET /api/appeals/verify/{token}` (#136): public, no session. 404: unknown, expired, revoked or changed link. */
@Injectable({ providedIn: 'root' })
export class AppealVerifyApi {
  private readonly api = inject(ApiClient);

  verify(token: string): Observable<VerifiedDelay> {
    return this.api.get<VerifiedDelay>(`/api/appeals/verify/${encodeURIComponent(token)}`);
  }
}
