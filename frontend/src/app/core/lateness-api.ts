import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { ApiClient } from './api-client';
import { AppealBasis } from './verify-api';

/** The connection that morning with its last recorded delay (#121). Times are Vienna time with their offset. */
export interface LatenessConnection {
  line: string;
  stopId: string;
  /** Recorded at the school stop (arrival side); false: at the home stop. */
  atSchool: boolean;
  plannedAt: string;
  /** Last recorded delay in minutes; null without real-time data. */
  delayMinutes: number | null;
  source: 'TIMETABLE' | 'PREDICTION';
  cancelled: boolean;
}

/** The entry's live appeal (#136): drafted, not revoked, not expired. */
export interface LatenessAppeal {
  id: number;
  createdAt: string;
  expiresAt: string;
}

export interface LatenessEntry {
  id: number;
  date: string;
  lessonStart: string;
  arrivedAt: string;
  minutesLate: number;
  /** null: no recorded connection matches; nothing is guessed. */
  connection: LatenessConnection | null;
  /** A delay, a cancellation or the departure's track record explains this lateness (F07, #10). */
  appealable: boolean;
  /** What an appeal would rest on; null if not appealable. */
  appealBasis: AppealBasis | null;
  appeal: LatenessAppeal | null;
}

/** An appeal email draft (#136). The verification link is only shown now; LeoWay keeps a hash. */
export interface AppealDraft {
  id: number;
  verifyUrl: string;
  expiresAt: string;
  subject: string;
  body: string;
}

export interface LatenessList {
  days: number;
  hasRoute: boolean;
  entries: LatenessEntry[];
}

/** `GET /api/me/lateness` (#121): own lateness entries of the last 30 days, newest first; appeals (#136). */
@Injectable({ providedIn: 'root' })
export class LatenessApi {
  private readonly api = inject(ApiClient);

  list(): Observable<LatenessList> {
    return this.api.get<LatenessList>('/api/me/lateness');
  }

  /** New verification link and email draft; revokes the entry's previous link. */
  draftAppeal(entryId: number): Observable<AppealDraft> {
    return this.api.post<AppealDraft>(`/api/me/lateness/${entryId}/appeal`, null);
  }

  revokeAppeal(appealId: number): Observable<void> {
    return this.api.delete(`/api/me/appeals/${appealId}`);
  }
}
