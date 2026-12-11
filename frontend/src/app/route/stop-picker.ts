import { HttpErrorResponse } from '@angular/common/http';
import {
  Component,
  DestroyRef,
  effect,
  inject,
  input,
  OnInit,
  output,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { catchError, map, of, Subject, switchMap, timer } from 'rxjs';
import { NearbyStop, Place, Stop, StopsApi } from '../core/stops-api';

/** One row in the list: a stop, an address (#126) or a stop near the picked address (#127). */
export interface Option {
  kind: 'STOP' | 'ADDRESS' | 'NEARBY';
  id: string;
  name: string;
  latitude?: number | null;
  longitude?: number | null;
  walkMinutes?: number;
}

@Component({
  selector: 'app-stop-picker',
  templateUrl: './stop-picker.html',
  styleUrl: './stop-picker.css',
})
export class StopPicker implements OnInit {
  readonly fieldId = input.required<string>();
  readonly label = input.required<string>();
  readonly selected = input<Stop | null>(null);
  readonly invalid = input(false);
  /** Also search addresses and offer the stops near one (#126); only the stop is kept. */
  readonly addresses = input(false);
  readonly selectedChange = output<Stop | null>();
  /** The walk from the picked address to the chosen stop, as a suggestion (#127). */
  readonly walkSuggested = output<number>();
  private readonly stops = inject(StopsApi);
  private readonly destroyRef = inject(DestroyRef);
  private readonly queries = new Subject<string>();
  protected readonly query = signal('');
  protected readonly results = signal<Option[]>([]);
  /** The address whose nearby stops are listed; only kept until a stop is chosen (L02). */
  protected readonly near = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly message = signal('');
  protected readonly open = signal(false);
  protected readonly active = signal(-1);

  constructor() {
    effect(() => {
      const stop = this.selected();
      if (stop) {
        this.query.set(stop.name);
      }
    });
  }

  ngOnInit() {
    this.queries
      .pipe(
        switchMap((query) =>
          query.trim().length < 2
            ? of(null)
            : timer(350).pipe(
                switchMap(() =>
                  this.addresses()
                    ? this.stops.searchPlaces(query).pipe(map((places) => places.map(fromPlace)))
                    : this.stops.search(query).pipe(map((stops) => stops.map(fromStop))),
                ),
                map((stops) => ({
                  stops,
                  message: stops.length
                    ? ''
                    : this.addresses()
                      ? 'No stops or addresses found. Try a different name.'
                      : 'No stops found. Try a different name.',
                })),
                catchError((e: unknown) =>
                  of({
                    stops: [],
                    message:
                      e instanceof HttpErrorResponse && e.status === 429
                        ? 'Search is busy. Please try again shortly.'
                        : 'Stop search unavailable. Please try again later.',
                  }),
                ),
              ),
        ),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe((result) => {
        this.busy.set(false);
        this.results.set(result?.stops ?? []);
        this.message.set(result?.message ?? '');
        this.active.set(result?.stops.length ? 0 : -1);
      });
  }

  protected search(value: string) {
    this.query.set(value);
    this.near.set(null);
    this.selectedChange.emit(null);
    this.open.set(true);
    this.busy.set(value.trim().length >= 2);
    this.message.set('');
    this.queries.next(value);
  }

  protected choose(option: Option) {
    if (option.kind === 'ADDRESS') {
      this.showNearby(option);
      return;
    }
    this.queries.next('');
    this.query.set(option.name);
    this.near.set(null);
    this.open.set(false);
    this.results.set([]);
    const stop: Stop = {
      id: option.id,
      name: option.name,
      latitude: option.latitude,
      longitude: option.longitude,
    };
    this.selectedChange.emit(stop);
    if (option.kind === 'NEARBY' && option.walkMinutes !== undefined) {
      this.walkSuggested.emit(option.walkMinutes);
    }
  }

  /** Lists the stops near a picked address. The address stays in this component only, never saved (L02). */
  private showNearby(address: Option) {
    this.queries.next('');
    this.query.set(address.name);
    this.near.set(address.name);
    this.results.set([]);
    this.active.set(-1);
    this.busy.set(true);
    this.message.set('');
    this.stops
      .nearbyStops(address.latitude!, address.longitude!)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (stops) => {
          if (this.near() !== address.name) {
            return;
          }
          this.busy.set(false);
          this.results.set(stops.map(fromNearby));
          this.active.set(stops.length ? 0 : -1);
          this.open.set(true);
          this.message.set(
            stops.length ? '' : 'No stop within 20 minutes on foot. Search a stop by name.',
          );
        },
        error: () => {
          if (this.near() !== address.name) {
            return;
          }
          this.busy.set(false);
          this.message.set('Stops near this address are unavailable. Search a stop by name.');
        },
      });
  }

  protected key(event: KeyboardEvent) {
    if (event.key === 'Escape') {
      this.open.set(false);
      return;
    }
    const count = this.results().length;
    if ((event.key === 'ArrowDown' || event.key === 'ArrowUp') && count) {
      event.preventDefault();
      this.open.set(true);
      this.active.update((i) => (i + (event.key === 'ArrowDown' ? 1 : -1) + count) % count);
    } else if (event.key === 'Enter' && this.open() && this.active() >= 0 && count) {
      event.preventDefault();
      this.choose(this.results()[this.active()]);
    }
  }
}

function fromStop(stop: Stop): Option {
  return { kind: 'STOP', ...stop };
}

function fromPlace(place: Place): Option {
  // Addresses have no stop id; the row id only has to be unique in the list.
  return { ...place, kind: place.kind, id: place.id ?? `address:${place.name}` };
}

function fromNearby(stop: NearbyStop): Option {
  return { kind: 'NEARBY', ...stop };
}
