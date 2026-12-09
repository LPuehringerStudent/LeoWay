import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, OnInit, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { AppealVerifyApi, VerifiedDelay } from '../core/appeal-verify-api';
import { clock } from '../core/leave-by-api';

type State =
  | { kind: 'loading' }
  | { kind: 'valid'; delay: VerifiedDelay }
  | { kind: 'invalid' }
  | { kind: 'error' };

/** Public page for the form teacher (#136): the recorded delay behind an appeal link. Needs no login. */
@Component({
  selector: 'app-verify-page',
  templateUrl: './verify-page.html',
  styleUrl: './verify-page.css',
})
export class VerifyPage implements OnInit {
  private readonly api = inject(AppealVerifyApi);
  private readonly route = inject(ActivatedRoute);
  protected readonly state = signal<State>({ kind: 'loading' });
  protected readonly clock = clock;

  async ngOnInit() {
    try {
      this.state.set({ kind: 'valid', delay: await firstValueFrom(this.api.verify(this.route.snapshot.paramMap.get('token') ?? '')) });
    } catch (e) {
      this.state.set({ kind: e instanceof HttpErrorResponse && e.status === 404 ? 'invalid' : 'error' });
    }
  }

  /** "2 December, 07:52" from 2026-12-02T07:52:00+01:00. */
  protected recorded(time: string): string {
    const date = new Date(`${time.slice(0, 10)}T12:00`).toLocaleDateString('en-GB', {
      day: 'numeric',
      month: 'long',
      year: 'numeric',
    });
    return `${date}, ${clock(time)}`;
  }

  protected sourceText(source: string): string {
    if (source === 'PREDICTION') return 'Prediction (real-time feed)';
    if (source === 'TIMETABLE') return 'Timetable only';
    return source;
  }
}
