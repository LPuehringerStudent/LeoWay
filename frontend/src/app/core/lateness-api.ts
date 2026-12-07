import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { ApiClient } from './api-client';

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

export interface LatenessEntry {
  id: number;
  date: string;
  lessonStart: string;
  arrivedAt: string;
  minutesLate: number;
  /** null: no recorded connection matches; nothing is guessed. */
  connection: LatenessConnection | null;
}

export interface LatenessList {
  days: number;
  hasRoute: boolean;
  entries: LatenessEntry[];
}

/** `GET /api/me/lateness` (#121): own lateness entries of the last 30 days, newest first. */
@Injectable({ providedIn: 'root' })
export class LatenessApi {
  private readonly api = inject(ApiClient);

  list(): Observable<LatenessList> {
    return this.api.get<LatenessList>('/api/me/lateness');
  }
}
