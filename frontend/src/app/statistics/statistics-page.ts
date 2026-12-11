import { DecimalPipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, ParamMap, Router, RouterLink } from '@angular/router';
import {
  catchError,
  combineLatest,
  forkJoin,
  from,
  map,
  Observable,
  of,
  startWith,
  Subject,
  switchMap,
  tap,
} from 'rxjs';
import {
  ConnectionStats,
  ConnectionStatsApi,
  StatsQuery,
  StatsReport,
} from '../core/connection-stats-api';
import { RiskApi } from '../core/risk-api';
import { RoutesApi } from '../core/routes-api';
import { GuestPanel } from '../shared/guest-panel';

const MIN_RUNS = 5;
const COLUMNS = [
  { key: 'line', label: 'Line' },
  { key: 'stop', label: 'Stop' },
  { key: 'time', label: 'Planned' },
  { key: 'late', label: 'Late %' },
  { key: 'delay', label: 'Typical delay' },
] as const;
type Column = (typeof COLUMNS)[number]['key'];

@Component({
  selector: 'app-statistics-page',
  imports: [DecimalPipe, GuestPanel, RouterLink],
  templateUrl: './statistics-page.html',
  styleUrl: './statistics-page.css',
})
export class StatisticsPage implements OnInit {
  private readonly api = inject(ConnectionStatsApi);
  private readonly risk = inject(RiskApi);
  private readonly routes = inject(RoutesApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  private readonly reload = new Subject<void>();
  private preferredTime?: string;

  protected readonly report = signal<StatsReport | null>(null);
  private readonly params = toSignal(this.route.queryParamMap, {
    initialValue: this.route.snapshot.queryParamMap,
  });
  protected readonly filters = computed(() => {
    const report = this.report();
    const params = this.params();
    return {
      from: params.get('from') || report?.from || '',
      to: params.get('to') || report?.to || '',
      stop: params.get('stop') ?? report?.stop ?? '',
      line: params.get('line') ?? report?.line ?? '',
    };
  });
  protected readonly loading = signal(true);
  protected readonly needsLogin = signal(false);
  /** Public departure figures from the design preview (#153). */
  protected readonly exampleStats = [
    { line: '19', time: '07:21', stop: 'Limesstraße', runs: 7, late: 43, avg: 7.0 },
    { line: '19', time: '07:20', stop: 'Meixnerkreuzung', runs: 7, late: 43, avg: 6.4 },
    { line: '11', time: '07:36', stop: 'Limesstraße', runs: 7, late: 43, avg: 3.1 },
    { line: '191', time: '07:42', stop: 'Meixnerkreuzung', runs: 5, late: 40, avg: 3.2 },
  ];
  protected readonly error = signal('');
  protected readonly selected = signal<ConnectionStats | null>(null);
  protected readonly sort = signal('-late');
  protected readonly columns = COLUMNS;
  protected readonly csv = computed(() => {
    const report = this.report();
    return report ? this.api.csvUrl(report) : '';
  });
  protected readonly weekdays = computed(() =>
    ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'].map((day, index) => {
      const summary = this.selected()?.weekdays.find((item) => item.day === index + 1)?.summary;
      const measuredRuns = summary?.measuredRuns ?? 0;
      return {
        day,
        percent: measuredRuns >= MIN_RUNS ? (summary?.latePercent ?? null) : null,
        fewRuns: measuredRuns > 0 && measuredRuns < MIN_RUNS,
      };
    }),
  );

  ngOnInit() {
    combineLatest([this.route.queryParamMap, this.reload.pipe(startWith(undefined))])
      .pipe(
        tap(() => {
          this.loading.set(true);
          this.error.set('');
          this.needsLogin.set(false);
        }),
        switchMap(([params]) =>
          this.load(params).pipe(
            catchError((error: unknown) => {
              const status = error instanceof HttpErrorResponse ? error.status : 0;
              if (status === 401 || status === 403) {
                this.needsLogin.set(true);
              } else {
                this.error.set(
                  status === 400
                    ? 'Check the filter values and choose a period of 1 to 366 days.'
                    : 'Statistics could not be loaded. Please try again.',
                );
              }
              return of(null);
            }),
          ),
        ),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe((result) => {
        if (result) {
          const report = result;
          const current = this.selected();
          const selected =
            report.connections.find((row) => current && this.key(row) === this.key(current)) ??
            report.connections.find((row) => row.plannedTime === this.preferredTime) ??
            report.connections[0] ??
            null;
          this.report.set(report);
          this.selected.set(selected);
          this.preferredTime = undefined;
          this.sort.set(report.sort ?? '-late');
        } else if (this.needsLogin()) {
          this.report.set(null);
          this.selected.set(null);
        }
        this.loading.set(false);
      });
  }

  private load(params: ParamMap): Observable<StatsReport> {
    const query: StatsQuery = {
      from: params.get('from') || undefined,
      to: params.get('to') || undefined,
      stop: params.get('stop') || null,
      line: params.get('line') || null,
      sort: params.get('sort') || undefined,
    };
    if (params.keys.length) {
      return this.api.list(query).pipe(map((report) => ({ ...report, sort: query.sort })));
    }

    return this.api.list().pipe(
      switchMap((all) =>
        forkJoin({
          saved: this.routes.list().pipe(catchError(() => of([]))),
          history: this.risk.get().pipe(
            map((result) => result.history),
            catchError(() => of(null)),
          ),
        }).pipe(
          switchMap(({ saved, history }) => {
            const route = saved[0];
            if (!route && !history) {
              return of(all);
            }
            const stopId =
              history?.stopId ??
              [route.homeStopId, route.schoolStopId].find((id) =>
                all.connections.some((row) => row.stopId === id),
              ) ??
              route.schoolStopId;
            this.preferredTime = history?.plannedTime;
            // The URL contains the applied filters, even when they came from the saved route.
            // Navigation emits the next query and switchMap loads the filtered report.
            return from(
              this.router.navigate([], {
                relativeTo: this.route,
                queryParams: {
                  from: all.from,
                  to: all.to,
                  stop: stopId,
                  line: history?.line ?? '',
                },
                replaceUrl: true,
              }),
            ).pipe(map(() => all));
          }),
        ),
      ),
    );
  }

  protected retry() {
    this.reload.next();
  }

  protected change(filters: Partial<StatsQuery>) {
    const pending = this.route.snapshot.queryParams;
    const { from, to, stop, line, sort } = { ...this.report(), ...pending, ...filters };
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { from, to, stop: stop ?? '', line: line ?? '', sort },
    });
  }

  protected sortBy(column: Column) {
    const sort = this.sort();
    this.change({
      sort:
        sort === column || (sort.replace('-', '') !== column && ['late', 'delay'].includes(column))
          ? '-' + column
          : column,
    });
  }

  protected sortDirection(column: Column) {
    if (this.sort() === column) {
      return 'ascending';
    }
    if (this.sort() === '-' + column) {
      return 'descending';
    }
    return null;
  }

  protected key(connection: ConnectionStats) {
    return JSON.stringify([connection.stopId, connection.line, connection.plannedTime]);
  }

  protected stopName(report: StatsReport, id: string) {
    return report.stops.find((stop) => stop.id === id)?.name ?? id;
  }

  protected headline(connection: ConnectionStats) {
    const { measuredRuns, recordedRuns, lateRuns, typicalLateDelay } = connection.summary;
    if (measuredRuns < MIN_RUNS) {
      return recordedRuns === measuredRuns
        ? `Only ${recordedRuns} recorded runs, too few to tell.`
        : `Only ${measuredRuns} of ${recordedRuns} recorded runs have usable delays, too few to tell.`;
    }
    if (!lateRuns) {
      return 'None of the measured runs were late.';
    }
    const ratio = measuredRuns / lateRuns;
    const frequency =
      lateRuns === measuredRuns
        ? 'every measured run'
        : ratio >= 2
          ? `about 1 in ${Math.round(ratio)} runs`
          : `${lateRuns} of ${measuredRuns} measured runs`;
    const delay =
      typicalLateDelay === null ? '' : `, usually by ${Number(typicalLateDelay.toFixed(1))} min`;
    return `Late on ${frequency}${delay}.`;
  }
}
