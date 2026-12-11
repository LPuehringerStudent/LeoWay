import { GuestPanel } from '../shared/guest-panel';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { clock } from '../core/leave-by-api';
import { VerifiedDelay, VerifyApi } from '../core/verify-api';

type State =
  | { kind: 'loading' }
  | { kind: 'ready'; delay: VerifiedDelay }
  | { kind: 'invalid' }
  | { kind: 'error' };

/**
 * The form teacher's page behind an appeal's verification link (#136, F07). Works without login and shows only the
 * recorded delay: no student name or other data.
 */
@Component({
  selector: 'app-verify-page',
  templateUrl: './verify-page.html',
  styleUrl: './verify-page.css',
  imports: [GuestPanel],
})
export class VerifyPage implements OnInit {
  private readonly api = inject(VerifyApi);
  private readonly route = inject(ActivatedRoute);
  protected readonly state = signal<State>({ kind: 'loading' });
  protected readonly clock = clock;
  protected readonly heading = computed(() => {
    const s = this.state();
    if (s.kind !== 'ready') {
      return 'Recorded delay';
    }
    return s.delay.basis === 'CANCELLED'
      ? 'Recorded cancellation'
      : s.delay.basis === 'TRACK_RECORD'
        ? 'Departure that is often late'
        : 'Recorded delay';
  });

  async ngOnInit() {
    try {
      this.state.set({
        kind: 'ready',
        delay: await firstValueFrom(
          this.api.verify(this.route.snapshot.paramMap.get('token') ?? ''),
        ),
      });
    } catch (e) {
      const status = (e as { status?: number }).status;
      this.state.set({ kind: status === 404 ? 'invalid' : 'error' });
    }
  }

  /** "Wednesday 2 December 2026" in Vienna time. */
  protected day(t: string): string {
    return new Date(t).toLocaleDateString('en-GB', {
      weekday: 'long',
      day: 'numeric',
      month: 'long',
      year: 'numeric',
      timeZone: 'Europe/Vienna',
    });
  }

  /** "9 October 2026" from 2026-10-09. */
  protected date(d: string): string {
    return new Date(`${d}T12:00`).toLocaleDateString('en-GB', {
      day: 'numeric',
      month: 'long',
      year: 'numeric',
    });
  }

  /** A printout counts as proof for form teachers (#10). */
  protected print() {
    window.print();
  }

  protected feedName(feed: string): string {
    return feed === 'linz-ag' ? 'Linz AG real-time data' : feed;
  }
}
