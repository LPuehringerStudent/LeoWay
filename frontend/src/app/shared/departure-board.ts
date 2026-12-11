import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  inject,
  input,
  OnInit,
  signal,
} from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { Departure, DepartureBoard as Board, DeparturesApi } from '../core/departures-api';
import { DotMatrix } from './dot-matrix';

export const BOARD_REFRESH_MS = 30_000;

type State = { kind: 'loading' } | { kind: 'error' } | { kind: 'ready'; board: Board };

/**
 * The live Linz AG departures at Limesstraße and Meixnerkreuzung, as a station board with amber LED times. Public
 * data, refreshed every 30 seconds (the feed's own interval) and paused while the tab is hidden. Loading and error
 * keep the board's size, so nothing below moves.
 */
@Component({
  selector: 'app-departure-board',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DotMatrix],
  template: `
    <section
      class="board departures"
      [class.departures--compact]="compact()"
      [attr.aria-labelledby]="headingId"
    >
      <header class="departures__head">
        <h2 [id]="headingId" class="departures__title">{{ title() }}</h2>
        <p class="departures__status" [class.departures__status--off]="!isLive()">
          <span class="departures__lamp" aria-hidden="true"></span>
          {{ statusText() }}
        </p>
      </header>
      <div class="departures__stops">
        @for (stop of stops(); track stop.name) {
          <section class="departures__stop" [attr.aria-label]="'Departures at ' + stop.name">
            <h3 class="departures__stop-name">{{ stop.name }}</h3>
            <ol class="departures__rows">
              @for (d of stop.rows; track $index) {
                <li
                  class="departures__row"
                  [class.departures__row--ghost]="!d"
                  [class.departures__row--cancelled]="d?.cancelled"
                >
                  @if (d) {
                    <span class="line-badge" aria-hidden="true">{{ d.line }}</span>
                    <span class="visually-hidden">Line {{ d.line }},</span>
                    <time class="departures__time digits" [attr.datetime]="d.expected">
                      @if (compact()) {
                        {{ clock(d.expected) }}
                      } @else {
                        <app-dot-matrix [text]="clock(d.expected)" />
                      }
                    </time>
                    <span class="departures__delay">
                      @if (d.cancelled) {
                        <span class="delay delay--cancelled">Cancelled</span>
                      } @else if (d.delayMinutes === null) {
                        <span class="delay delay--timetable">timetable</span>
                      } @else if (d.delayMinutes >= 5) {
                        <span class="delay delay--very-late"
                          >+{{ d.delayMinutes }}<span class="visually-hidden"> min late</span></span
                        >
                      } @else if (d.delayMinutes > 0) {
                        <span class="delay delay--late"
                          >+{{ d.delayMinutes }}<span class="visually-hidden"> min late</span></span
                        >
                      } @else {
                        <span class="delay delay--ok">on time</span>
                      }
                    </span>
                    <span class="departures__in">{{ until(d) }}</span>
                  } @else {
                    <span class="line-badge" aria-hidden="true">&nbsp;</span>
                    <span class="departures__time digits" aria-hidden="true">
                      @if (compact()) {
                        --:--
                      } @else {
                        <app-dot-matrix text="--:--" />
                      }
                    </span>
                  }
                </li>
              }
            </ol>
          </section>
        }
      </div>
      @if (!compact()) {
        <p class="departures__foot">
          Linz AG live data, checked every 30 seconds. Amber: a few minutes late. Red: 5 minutes or
          more, or cancelled.
        </p>
      }
    </section>
  `,
  styles: `
    :host {
      display: block;
    }
    .departures {
      display: grid;
      gap: var(--space-5);
      padding: var(--space-5);
    }
    .departures__head {
      display: flex;
      flex-wrap: wrap;
      justify-content: space-between;
      align-items: baseline;
      gap: var(--space-2) var(--space-4);
    }
    .departures__title {
      font-size: var(--step-2);
      color: var(--on-night);
    }
    .departures__status {
      display: flex;
      align-items: center;
      gap: var(--space-2);
      color: var(--on-night-muted);
      font-size: var(--step--1);
      font-variant-numeric: tabular-nums;
    }
    .departures__lamp {
      width: 0.6rem;
      height: 0.6rem;
      background: var(--ok-on-night);
    }
    .departures__status--off .departures__lamp {
      background: var(--late-on-night);
    }
    .departures__stops {
      display: grid;
      gap: var(--space-5) var(--space-6);
    }
    @media (min-width: 720px) {
      .departures__stops {
        grid-template-columns: repeat(2, minmax(0, 1fr));
      }
    }
    .departures__stop-name {
      font-size: var(--step-1);
      color: var(--on-night);
      padding-bottom: var(--space-2);
      border-bottom: 2px solid var(--amber);
      margin-bottom: var(--space-1);
    }
    .departures__rows {
      list-style: none;
      margin: 0;
      padding: 0;
    }
    .departures__row {
      display: grid;
      grid-template-columns: 2.6rem auto 1fr auto;
      align-items: center;
      gap: var(--space-3);
      min-height: 3.5rem;
      padding: var(--space-2) 0;
      border-bottom: 1px solid var(--night-line);
    }
    .departures__row .line-badge {
      font-size: 1.05rem;
    }
    .departures__time {
      font-size: 1.9rem;
    }
    .departures__delay {
      justify-self: start;
    }
    .departures__in {
      color: var(--on-night-muted);
      font-size: var(--step--1);
      font-variant-numeric: tabular-nums;
      text-align: right;
    }
    .departures__row--ghost .line-badge {
      background: var(--led-off);
    }
    .departures__row--cancelled .departures__time {
      opacity: 0.55;
      text-decoration: line-through;
    }
    .departures__foot {
      color: var(--on-night-muted);
      font-size: var(--step--1);
    }
    .departures--compact {
      padding: var(--space-4);
      gap: var(--space-4);
    }
    .departures--compact .departures__stops {
      grid-template-columns: 1fr;
    }
    .departures--compact .departures__row {
      min-height: 2.75rem;
    }
    .departures--compact .departures__time {
      font-size: 1.5rem;
    }
  `,
})
export class DepartureBoard implements OnInit {
  readonly title = input('Live departures');
  readonly perStop = input(5);
  readonly compact = input(false);

  private readonly api = inject(DeparturesApi);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly state = signal<State>({ kind: 'loading' });
  private readonly now = signal(Date.now());
  protected readonly headingId = `departures-${Math.random().toString(36).slice(2, 8)}`;

  protected readonly isLive = computed(() => {
    const s = this.state();
    return s.kind === 'ready' && s.board.live;
  });

  protected readonly statusText = computed(() => {
    const s = this.state();
    if (s.kind === 'loading') {
      return 'Loading departures…';
    }
    if (s.kind === 'error') {
      return "Departures can't be loaded right now";
    }
    const at = s.board.updatedAt.slice(11, 16);
    return s.board.live
      ? `Live · updated ${at}`
      : `Feed paused · last data ${at}, times may be old`;
  });

  /** Each stop with exactly perStop rows; missing ones are ghost rows, so the board keeps its height. */
  protected readonly stops = computed(() => {
    const s = this.state();
    const fill = (rows: Departure[]) =>
      Array.from({ length: this.perStop() }, (_, i) => rows[i] ?? null) as (Departure | null)[];
    if (s.kind !== 'ready' || s.board.stops.length === 0) {
      return ['Limesstraße', 'Meixnerkreuzung'].map((name) => ({ name, rows: fill([]) }));
    }
    return s.board.stops.map((stop) => ({ name: stop.name, rows: fill(stop.departures) }));
  });

  protected clock(time: string): string {
    return time.slice(11, 16);
  }

  protected until(d: Departure): string {
    if (d.cancelled) {
      return '';
    }
    const minutes = Math.round((Date.parse(d.expected) - this.now()) / 60_000);
    return minutes <= 0 ? 'now' : `in ${minutes} min`;
  }

  ngOnInit() {
    void this.load();
    const timer = setInterval(() => {
      if (typeof document !== 'undefined' && document.hidden) {
        return;
      }
      void this.load();
    }, BOARD_REFRESH_MS);
    this.destroyRef.onDestroy(() => clearInterval(timer));
  }

  private async load() {
    try {
      const board = await firstValueFrom(this.api.board());
      this.now.set(Date.now());
      this.state.set({ kind: 'ready', board });
    } catch {
      // Keep showing the last board, marked as not live, instead of blanking it.
      const s = this.state();
      this.state.set(
        s.kind === 'ready'
          ? { kind: 'ready', board: { ...s.board, live: false } }
          : { kind: 'error' },
      );
    }
  }
}
