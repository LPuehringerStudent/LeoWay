import { HttpErrorResponse } from '@angular/common/http';
import { effect, inject, Injectable, signal } from '@angular/core';
import {
  catchError,
  defer,
  finalize,
  firstValueFrom,
  from,
  map,
  Observable,
  of,
  retry,
  shareReplay,
  tap,
  throwError,
  timer,
} from 'rxjs';
import { ApiClient } from './api-client';
import { Session } from './session';

export interface Stop {
  id: string;
  name: string;
  latitude?: number | null;
  longitude?: number | null;
}

/** A search result (#126): a stop, or an address that only leads to the stops near it. */
export interface Place {
  kind: 'STOP' | 'ADDRESS';
  /** The stop id; null for an address. */
  id: string | null;
  name: string;
  latitude?: number | null;
  longitude?: number | null;
}

/** A stop near an address with the walk to it (#127). */
export interface NearbyStop extends Stop {
  walkMinutes: number;
}

@Injectable({ providedIn: 'root' })
export class StopsApi {
  private readonly api = inject(ApiClient);
  private readonly session = inject(Session);
  private readonly catalog = signal<Record<string, Stop>>({});
  private readonly queries = new Map<string, Stop[]>();
  private readonly resolving = new Map<string, Observable<Stop | null>>();
  private resolutionTail = Promise.resolve();
  private revision = 0;

  constructor() {
    effect(() => {
      if (this.session.me() === null) {
        this.revision++;
        this.catalog.set({});
        this.queries.clear();
      }
    });
  }

  get(id: string): Stop | undefined {
    return this.catalog()[id];
  }

  search(query: string): Observable<Stop[]> {
    const key = query.trim().toLowerCase();
    const cached = this.queries.get(key);
    if (cached) {
      return of(cached);
    }
    return this.api
      .get<Stop[]>(`/api/stops?q=${encodeURIComponent(query.trim())}`, { timeout: 12_000 })
      .pipe(
        retry({
          count: 2,
          delay: (error: unknown) => {
            if (!(error instanceof HttpErrorResponse) || error.status !== 429) {
              return throwError(() => error);
            }
            const seconds = Number(error.headers.get('Retry-After'));
            return timer(Number.isFinite(seconds) && seconds > 0 ? seconds * 1000 : 2000);
          },
        }),
        tap((stops) => {
          if (this.session.me() === null) {
            return;
          }
          this.queries.set(key, stops);
          this.catalog.update((catalog) => ({
            ...catalog,
            ...Object.fromEntries(stops.map((stop) => [stop.id, stop])),
          }));
        }),
      );
  }

  /**
   * Stops and addresses, stops first (#126). POST so an address never ends up in a URL or an access log (L02);
   * addresses are not cached here either. Stops found are remembered like in {@link search}.
   */
  searchPlaces(query: string): Observable<Place[]> {
    return this.api.post<Place[]>('/api/places/search', { q: query.trim() }).pipe(
      retry({
        count: 2,
        delay: (error: unknown) => {
          if (!(error instanceof HttpErrorResponse) || error.status !== 429) {
            return throwError(() => error);
          }
          const seconds = Number(error.headers.get('Retry-After'));
          return timer(Number.isFinite(seconds) && seconds > 0 ? seconds * 1000 : 2000);
        },
      }),
      tap((places) => {
        if (this.session.me() === null) {
          return;
        }
        const stops = places
          .filter((p) => p.kind === 'STOP' && p.id)
          .map((p) => ({
            id: p.id!,
            name: p.name,
            latitude: p.latitude,
            longitude: p.longitude,
          }));
        this.catalog.update((catalog) => ({
          ...catalog,
          ...Object.fromEntries(stops.map((stop) => [stop.id, stop])),
        }));
      }),
    );
  }

  /** Stops within 20 minutes on foot of a picked address, nearest first (#127). The point is not stored. */
  nearbyStops(latitude: number, longitude: number): Observable<NearbyStop[]> {
    return this.api.post<NearbyStop[]>('/api/places/nearby-stops', { latitude, longitude }).pipe(
      tap((stops) => {
        if (this.session.me() === null) {
          return;
        }
        this.catalog.update((catalog) => ({
          ...catalog,
          ...Object.fromEntries(stops.map(({ walkMinutes: _, ...stop }) => [stop.id, stop])),
        }));
      }),
    );
  }

  /** Estimated walk from a stop to school in minutes (#127); null if none was found. */
  walkToSchool(stopId: string): Observable<number | null> {
    return this.api
      .get<{ minutes: number | null }>(
        `/api/stops/walk-to-school?stopId=${encodeURIComponent(stopId)}`,
      )
      .pipe(map((walk) => walk.minutes));
  }

  resolve(id: string): Observable<Stop | null> {
    const cached = this.get(id);
    if (cached) {
      return of(cached);
    }
    const pending = this.resolving.get(id);
    if (pending) {
      return pending;
    }
    const revision = this.revision;
    // Share one queue across cards and the editor. A slow/retried lookup finishes before the next starts.
    const result = defer(() => {
      const task = this.resolutionTail.then(async () => {
        if (revision !== this.revision) {
          return null;
        }
        const known = this.get(id);
        if (known) {
          return known;
        }
        const stop = await firstValueFrom(
          this.search(id).pipe(
            map((stops) => stops.find((stop) => stop.id === id) ?? null),
            catchError(() => of(null)),
          ),
        );
        return revision === this.revision ? stop : null;
      });
      this.resolutionTail = task.then(
        () => undefined,
        () => undefined,
      );
      return from(task);
    }).pipe(
      finalize(() => this.resolving.delete(id)),
      shareReplay({ bufferSize: 1, refCount: false }),
    );
    this.resolving.set(id, result);
    return result;
  }
}
