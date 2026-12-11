import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { LeaveByApi, LeaveByResult } from '../core/leave-by-api';
import { RiskApi, RiskResult } from '../core/risk-api';
import { RoutesApi, SavedRoute } from '../core/routes-api';
import { Session } from '../core/session';
import { WayHomeApi, WayHomeResult } from '../core/way-home-api';
import { WebUntisApi, WebUntisStatus } from '../core/webuntis-api';
import { HttpErrorResponse } from '@angular/common/http';

/** What Home shows, from real data only (#61). Missing parts are null, never made up. */
export type HomeData =
  | { kind: 'guest' }
  | {
      kind: 'student';
      username: string;
      /** null if the status could not be loaded. */
      webUntis: WebUntisStatus | null;
      /** null if the routes could not be loaded. */
      routes: SavedRoute[] | null;
      reconnectRequired?: boolean;
      /** null if the leave-by time could not be calculated right now (server or Linz AG unreachable). */
      leaveBy: LeaveByResult | null;
      /** When leaveBy was loaded, shown next to timetable-only or outdated times (F03). */
      loadedAt: Date;
      /** Connections home after the last lesson (F05); null if they could not be loaded. */
      wayHome?: WayHomeResult | null;
      /** Risk and buffer suggestion for the next connection (F11); null if it could not be loaded. */
      risk?: RiskResult | null;
      /** True if the refresh failed and leaveBy is the last good result (see keepLastLeaveBy). */
      outdated?: boolean;
    };

@Injectable({ providedIn: 'root' })
export class HomeDataService {
  private readonly session = inject(Session);
  private readonly webUntis = inject(WebUntisApi);
  private readonly routesApi = inject(RoutesApi);
  private readonly leaveByApi = inject(LeaveByApi);
  private readonly wayHomeApi = inject(WayHomeApi);
  private readonly riskApi = inject(RiskApi);

  async load(): Promise<HomeData> {
    const me = await this.session.refresh();
    if (!me) {
      return { kind: 'guest' };
    }
    let reconnectRequired = false;
    const unavailable = (error: unknown) => {
      if (error instanceof HttpErrorResponse && error.status === 403) {
        reconnectRequired = true;
      }
      return null;
    };
    const [webUntis, routes, leaveBy, wayHome, risk] = await Promise.all([
      firstValueFrom(this.webUntis.status()).catch(unavailable),
      firstValueFrom(this.routesApi.list()).catch(unavailable),
      firstValueFrom(this.leaveByApi.get()).catch(unavailable),
      firstValueFrom(this.wayHomeApi.get()).catch(unavailable),
      firstValueFrom(this.riskApi.get()).catch(unavailable),
    ]);
    return {
      kind: 'student',
      username: me.username,
      webUntis,
      routes,
      leaveBy,
      wayHome,
      risk,
      loadedAt: new Date(),
      ...(reconnectRequired ? { reconnectRequired: true } : {}),
    };
  }

  /** Uses the suggested buffer on the route (F11); Home reloads afterwards so the leave-by time moves. */
  async acceptBuffer(risk: RiskResult): Promise<void> {
    await firstValueFrom(this.riskApi.acceptBuffer(risk.routeId!, risk.date!));
  }
}

/** "Today", "Tomorrow" or the weekday, plus the date, for a lesson date like 2026-11-16. */
export function dayLabel(date: string, today: Date = new Date()): { day: string; date: string } {
  const d = new Date(`${date}T12:00`);
  const iso = (x: Date) =>
    `${x.getFullYear()}-${String(x.getMonth() + 1).padStart(2, '0')}-${String(x.getDate()).padStart(2, '0')}`;
  const tomorrow = new Date(today);
  tomorrow.setDate(today.getDate() + 1);
  const day =
    date === iso(today)
      ? 'Today'
      : date === iso(tomorrow)
        ? 'Tomorrow'
        : d.toLocaleDateString('en-GB', { weekday: 'long' });
  return {
    day,
    date: d.toLocaleDateString('en-GB', { weekday: 'short', day: 'numeric', month: 'short' }),
  };
}

/**
 * A failed refresh keeps the last good leave-by time while its lesson is still ahead, marked as outdated, instead
 * of replacing it with "could not be calculated" (#61). A new answer, even "no route", always wins.
 */
export function keepLastLeaveBy(
  prev: HomeData | null,
  next: HomeData,
  now: Date = new Date(),
): HomeData {
  if (next.kind !== 'student' || next.leaveBy !== null) {
    return next;
  }
  if (prev?.kind !== 'student' || !prev.leaveBy?.lessonStart) {
    return next;
  }
  if (Date.parse(prev.leaveBy.lessonStart) <= now.getTime()) {
    return next;
  }
  return { ...next, leaveBy: prev.leaveBy, loadedAt: prev.loadedAt, outdated: true };
}

/**
 * What the phone alarm (#64) should be after a Home load: a leave-by time to set or move it, null to cancel it,
 * or undefined to leave it alone. Errors are undefined, never null: a phone that is offline in the morning, or a
 * server or Linz AG outage, must not delete the student's alarm. Logging out cancels it (Session.logout).
 */
export function alarmTarget(data: HomeData): string | null | undefined {
  if (data.kind !== 'student' || data.leaveBy === null) {
    return undefined;
  }
  const l = data.leaveBy;
  if (l.leaveAt) {
    return l.leaveAt;
  }
  // Only answers that really mean "nothing to wake up for" cancel; a missing connection or a stale WebUntis key
  // keeps the last alarm.
  return l.status === 'NO_LESSON' || l.status === 'NO_ROUTE' || l.status === 'NOT_CONNECTED'
    ? null
    : undefined;
}
