import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { ApiClient } from './api-client';

export type WayHomeStatus =
  | 'OK'
  | 'NO_CONNECTION'
  | 'TOO_EARLY'
  | 'OVER'
  | 'NO_LESSONS'
  | 'NO_ROUTE'
  | 'NOT_CONNECTED'
  | 'NEEDS_RECONNECT';

/** One connection from the school stop home. Times are Vienna time with their offset. */
export interface WayHomeConnection {
  /** Every line of the trip, "19 > 3" with a change. */
  line: string;
  /** Departure minus the walk from school to the stop. */
  leaveSchoolAt: string;
  plannedDeparture: string;
  departure: string;
  plannedArrival: string;
  arrival: string;
  source: 'TIMETABLE' | 'PREDICTION';
}

/**
 * `GET /api/me/way-home` (#119, F05): the next connections home after today's last lesson. Connections are only
 * filled in from an hour before the last lesson ends until two hours after it.
 */
export interface WayHomeResult {
  status: WayHomeStatus;
  routeId: number | null;
  date: string | null;
  lastLessonEnd: string | null;
  /** End of the last lesson in the timetable, cancelled ones included. */
  plannedEnd: string | null;
  /** Lessons end earlier than the timetable said. */
  endsEarly: boolean;
  connections: WayHomeConnection[];
}

@Injectable({ providedIn: 'root' })
export class WayHomeApi {
  private readonly api = inject(ApiClient);

  get(): Observable<WayHomeResult> {
    return this.api.get<WayHomeResult>('/api/me/way-home');
  }
}
