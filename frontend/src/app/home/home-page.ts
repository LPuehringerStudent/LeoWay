import { Component, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { FeedHealth } from '../core/feed-health';
import { feedText } from './feed-text';
import { clock, LeaveByResult } from '../core/leave-by-api';
import { RiskLevel, RiskResult } from '../core/risk-api';
import { DepartureBoard } from '../shared/departure-board';
import { GuestHome } from './guest-home';
import { DotMatrix } from '../shared/dot-matrix';
import { TimeSourceLabel } from '../shared/time-source';
import { alarmTarget, dayLabel, HomeData, HomeDataService, keepLastLeaveBy } from './home-data';
import { LeaveByAlarm } from '../core/leave-by-alarm';

/** How often Home reloads while it is open and visible (#61). */
export const REFRESH_MS = 60_000;

/**
 * Home works like a departure board (U01): the next first lesson and the leave-by time fit above the fold on a
 * 360 px screen. Everything shown is real data; missing parts say what is missing. Reloads every minute while open.
 */
@Component({
  selector: 'app-home-page',
  imports: [RouterLink, TimeSourceLabel, DotMatrix, GuestHome, DepartureBoard],
  templateUrl: './home-page.html',
  styleUrl: './home-page.css',
})
export class HomePage implements OnInit {
  private readonly data = inject(HomeDataService);
  protected readonly home = signal<HomeData | null>(null);
  protected readonly feed = toSignal(inject(FeedHealth).linzAg);
  protected readonly dayLabel = dayLabel;
  protected readonly clock = clock;
  private readonly leaveByAlarm = inject(LeaveByAlarm);

  /**
   * The morning as points on one line, from leaving home to the first lesson, placed by time. Null if a time is
   * missing or out of order. Decorative: the board says the same in text.
   */
  protected morning(l: LeaveByResult, date: string, start: string) {
    const at = (label: string, iso: string | null | undefined) => ({
      label,
      t: iso ? Date.parse(iso) : NaN,
      time: iso ? clock(iso) : '',
    });
    const points = [
      at('Leave home', l.leaveAt),
      at('Departure', l.connection?.departure),
      at('At school', l.atSchool),
      l.lessonStart
        ? at('Lesson', l.lessonStart)
        : { label: 'Lesson', t: Date.parse(`${date}T${start}`), time: start.slice(0, 5) },
    ];
    const lesson = points[3].t;
    const first = points[0].t;
    const span = lesson - first;
    if (points.some((p) => Number.isNaN(p.t)) || !(span > 0)) {
      return null;
    }
    return points.map((p) => ({
      label: p.label,
      time: p.time,
      at: Math.min(100, Math.max(0, ((p.t - first) / span) * 100)),
    }));
  }

  /** "3 > 11" → ["3", "11"], for the line badges. */
  protected lines(line: string): string[] {
    return line
      .split('>')
      .map((n) => n.trim())
      .filter(Boolean);
  }
  private readonly destroyRef = inject(DestroyRef);
  /** True while the suggested buffer is being saved (F11). */
  protected readonly accepting = signal(false);
  protected readonly acceptError = signal<string | null>(null);
  protected readonly alarmNotice = signal<string | null>(null);

  async ngOnInit() {
    const timer = setInterval(() => {
      if (!document.hidden) {
        void this.reload();
      }
    }, REFRESH_MS);
    this.destroyRef.onDestroy(() => clearInterval(timer));
    await this.reload();
  }

  private async reload() {
    const next = await this.data.load();
    const updated = keepLastLeaveBy(this.home(), next);

    this.home.set(updated);

    try {
      const leaveAt = alarmTarget(updated);
      if (leaveAt === undefined) {
        return;
      }

      const result = await this.leaveByAlarm.sync(leaveAt);
      this.alarmNotice.set(
        result === 'scheduledInexact'
          ? 'Exact alarm access is off. Android will use a high-priority notification near your leave time.'
          : result === 'notificationsDisabled'
            ? 'Leave-time notifications are disabled. The alarm is saved, but Android may not show or sound its alert.'
            : null,
      );
    } catch (error) {
      console.error('Could not synchronize leave-by alarm:', error);
    }
  }

  protected async enableAlarmNotifications() {
    await this.leaveByAlarm.requestNotifications();
    await this.reload();
  }

  protected async openAlarmSettings() {
    await this.leaveByAlarm.openExactAlarmSettings();
  }

  /** Short line under the leave-by time; null for a plain IN_TIME. */
  protected leaveNote(l: LeaveByResult): string | null {
    switch (l.status) {
      case 'NO_BUFFER':
        return 'No buffer left: this gets you there just in time';
      case 'LATE':
        return `No connection gets you there in time: ${l.minutesLate} min late`;
      default:
        return null;
    }
  }

  /** Why there is no leave-by time; null if there is one. */
  protected leaveMissing(l: LeaveByResult | null, hasRoutes: boolean | undefined): string | null {
    if (!l) {
      return 'Could not be calculated right now';
    }
    switch (l.status) {
      case 'IN_TIME':
      case 'NO_BUFFER':
      case 'LATE':
        return null;
      case 'NO_ROUTE':
        return hasRoutes === false ? 'Needs a saved route' : 'Could not be calculated right now';
      case 'NO_CONNECTION':
        return 'No connection found';
      default:
        return 'Not available';
    }
  }

  /** Stores the suggested buffer on the route, then reloads so the leave-by time moves earlier (F11). */
  protected async useBuffer(risk: RiskResult) {
    this.accepting.set(true);
    this.acceptError.set(null);
    try {
      await this.data.acceptBuffer(risk);
      await this.reload();
    } catch {
      this.acceptError.set('The buffer could not be saved. Try again in a moment.');
    } finally {
      this.accepting.set(false);
    }
  }

  protected riskLevel(level: RiskLevel | null): string {
    switch (level) {
      case 'HIGH':
        return 'High risk';
      case 'MEDIUM':
        return 'Medium risk';
      default:
        return 'Low risk';
    }
  }

  /** "Monday" for ISO weekday 1. */
  protected weekday(day: number | null): string {
    const names = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday'];
    return day ? names[day - 1] : '';
  }

  protected timeOfDay(d: Date): string {
    return d.toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' });
  }

  protected readonly feedText = feedText;
}
