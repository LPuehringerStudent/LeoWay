import { GuestPanel } from '../shared/guest-panel';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { clock } from '../core/leave-by-api';
import {
  AppealDraft,
  LatenessApi,
  LatenessConnection,
  LatenessEntry,
  LatenessList,
} from '../core/lateness-api';
import { AppealBasis } from '../core/verify-api';
import { TimeSourceLabel } from '../shared/time-source';

type State =
  | { kind: 'loading' }
  | { kind: 'ready'; list: LatenessList }
  | { kind: 'login' }
  | { kind: 'error' };

/** The email being edited for one entry (#136). The recipient stays in the browser; LeoWay never stores it. */
interface Editor {
  entryId: number;
  draft: AppealDraft;
  to: string;
  subject: string;
  body: string;
}

/** `mailto:` link that opens the draft in the student's own mail app. Line breaks as CRLF (RFC 6068). */
export function mailto(to: string, subject: string, body: string): string {
  const q = (v: string) => encodeURIComponent(v.replace(/\r?\n/g, '\r\n'));
  return `mailto:${encodeURIComponent(to.trim()).replace(/%40/g, '@')}?subject=${q(subject)}&body=${q(body)}`;
}

/**
 * My lateness (#121): each WebUntis lateness entry with the connection that morning and its recorded delay. Entries
 * whose delay explains the lateness get "Draft appeal" (#136, F07): an editable email that opens in the mail app.
 */
@Component({
  selector: 'app-lateness-page',
  imports: [GuestPanel, FormsModule, RouterLink, TimeSourceLabel],
  templateUrl: './lateness-page.html',
  styleUrl: './lateness-page.css',
})
export class LatenessPage implements OnInit {
  private readonly api = inject(LatenessApi);
  protected readonly state = signal<State>({ kind: 'loading' });
  protected readonly clock = clock;
  protected readonly editor = signal<Editor | null>(null);
  /** Entry id with a request running. */
  protected readonly busy = signal<number | null>(null);
  protected readonly appealError = signal<{ entryId: number; text: string } | null>(null);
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

  protected async draftAppeal(e: LatenessEntry) {
    this.busy.set(e.id);
    this.appealError.set(null);
    try {
      const draft = await firstValueFrom(this.api.draftAppeal(e.id));
      this.editor.set({ entryId: e.id, draft, to: '', subject: draft.subject, body: draft.body });
      this.updateEntry(e.id, {
        appeal: { id: draft.id, createdAt: new Date().toISOString(), expiresAt: draft.expiresAt },
      });
    } catch (err) {
      const status = err instanceof HttpErrorResponse ? err.status : 0;
      this.appealError.set({
        entryId: e.id,
        text:
          status === 409
            ? 'No recorded delay explains this lateness entry any more.'
            : 'The appeal could not be drafted. Please try again later.',
      });
    } finally {
      this.busy.set(null);
    }
  }

  protected async revoke(e: LatenessEntry) {
    if (!e.appeal) {
      return;
    }
    this.busy.set(e.id);
    this.appealError.set(null);
    try {
      await firstValueFrom(this.api.revokeAppeal(e.appeal.id));
      this.updateEntry(e.id, { appeal: null });
      if (this.editor()?.entryId === e.id) {
        this.editor.set(null);
      }
    } catch {
      this.appealError.set({
        entryId: e.id,
        text: 'The link could not be withdrawn. Please try again later.',
      });
    } finally {
      this.busy.set(null);
    }
  }

  protected closeEditor() {
    this.editor.set(null);
  }

  protected mailtoLink(ed: Editor): string {
    return mailto(ed.to, ed.subject, ed.body);
  }

  private updateEntry(id: number, change: Partial<LatenessEntry>) {
    const s = this.state();
    if (s.kind !== 'ready') {
      return;
    }
    const entries = s.list.entries.map((x) => (x.id === id ? { ...x, ...change } : x));
    this.state.set({ kind: 'ready', list: { ...s.list, entries } });
  }

  /** "Wednesday 2 December" from 2026-12-02. */
  protected day(date: string): string {
    return new Date(`${date}T12:00`).toLocaleDateString('en-GB', {
      weekday: 'long',
      day: 'numeric',
      month: 'long',
    });
  }

  /** "6 January" from an ISO time. */
  protected date(t: string): string {
    return new Date(t).toLocaleDateString('en-GB', {
      day: 'numeric',
      month: 'long',
      timeZone: 'Europe/Vienna',
    });
  }

  protected basisText(basis: AppealBasis): string {
    switch (basis) {
      case 'CANCELLED':
        return 'Your connection was reported cancelled.';
      case 'TRACK_RECORD':
        return 'Your connection is late so often that its record can back your appeal.';
      default:
        return 'The recorded delay explains your lateness.';
    }
  }

  protected delayText(c: LatenessConnection): string {
    if (c.cancelled) {
      return 'reported cancelled';
    }
    if (c.delayMinutes === null) {
      return 'no live data recorded';
    }
    if (c.delayMinutes <= 0) {
      return c.delayMinutes < 0 ? `${-c.delayMinutes} min early` : 'on time';
    }
    return `${c.delayMinutes} min late`;
  }
}
