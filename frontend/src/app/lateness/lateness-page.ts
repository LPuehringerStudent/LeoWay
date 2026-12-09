import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { clock } from '../core/leave-by-api';
import { LatenessApi, LatenessConnection, LatenessList } from '../core/lateness-api';
import { AppealDraftComponent } from './appeal-draft';
import { TimeSourceLabel } from '../shared/time-source';

type State =
  | { kind: 'loading' }
  | { kind: 'ready'; list: LatenessList }
  | { kind: 'login' }
  | { kind: 'error' };

/** My lateness (#121): each WebUntis lateness entry with the connection that morning and its recorded delay. */
@Component({
  selector: 'app-lateness-page',
  imports: [RouterLink, TimeSourceLabel, AppealDraftComponent],
  templateUrl: './lateness-page.html',
  styleUrl: './lateness-page.css',
})
export class LatenessPage implements OnInit {
  private readonly api = inject(LatenessApi);
  protected readonly state = signal<State>({ kind: 'loading' });
  protected readonly clock = clock;
  protected readonly list = computed(() => {
    const s = this.state();
    return s.kind === 'ready' ? s.list : null;
  });

  async ngOnInit() {
    try {
      this.state.set({ kind: 'ready', list: await firstValueFrom(this.api.list()) });
    } catch (e) {
      const status = e instanceof HttpErrorResponse ? e.status : 0;
      this.state.set({ kind: status === 401 || status === 403 ? 'login' : 'error' });
    }
  }

  /** An appeal changed an entry: reload quietly, keeping the open preview. */
  protected async reload() {
    try {
      this.state.set({ kind: 'ready', list: await firstValueFrom(this.api.list()) });
    } catch {
      // keep what is shown
    }
  }

  /** "Wednesday 2 December" from 2026-12-02. */
  protected day(date: string): string {
    return new Date(`${date}T12:00`).toLocaleDateString('en-GB', {
      weekday: 'long',
      day: 'numeric',
      month: 'long',
    });
  }

  protected delayText(c: LatenessConnection): string {
    if (c.cancelled) return 'reported cancelled';
    if (c.delayMinutes === null) return 'no live data recorded';
    if (c.delayMinutes <= 0) return c.delayMinutes < 0 ? `${-c.delayMinutes} min early` : 'on time';
    return `${c.delayMinutes} min late`;
  }
}
