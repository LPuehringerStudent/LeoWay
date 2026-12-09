import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { ApiClient } from './api-client';

/** One departure on the public board (`GET /api/departures`). Times are Vienna time with their offset. */
export interface Departure {
  line: string;
  bay: string | null;
  planned: string;
  /** Planned plus the reported delay; equal to planned without real-time data. */
  expected: string;
  /** Null: no real-time data, timetable only (U03). */
  delayMinutes: number | null;
  cancelled: boolean;
}

export interface DepartureStop {
  id: string;
  name: string;
  departures: Departure[];
}

export interface DepartureBoard {
  updatedAt: string;
  /** False when the Linz AG feed is not working right now; times may be old. */
  live: boolean;
  stops: DepartureStop[];
}

@Injectable({ providedIn: 'root' })
export class DeparturesApi {
  private readonly api = inject(ApiClient);

  board(): Observable<DepartureBoard> {
    return this.api.get<DepartureBoard>('/api/departures', { timeout: 8000 });
  }
}
