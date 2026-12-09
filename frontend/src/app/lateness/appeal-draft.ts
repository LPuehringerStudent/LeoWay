import { HttpErrorResponse } from '@angular/common/http';
import { Component, ElementRef, inject, input, output, signal, viewChild } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { AppealDraft as Draft, LatenessApi, LatenessEntry } from '../core/lateness-api';

/** Opens the mail app. Kept in an object so specs can replace it. */
export const mailer = {
  open(url: string) {
    window.location.href = url;
  },
};

/** A plausible address: something@something.tld without spaces. The server never sees it. */
export function plausibleAddress(to: string): boolean {
  return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(to.trim());
}

/** `mailto:` URL with every part encoded and line breaks as CRLF. */
export function mailtoUrl(to: string, subject: string, body: string): string {
  const enc = (s: string) => encodeURIComponent(s.replace(/\r?\n/g, '\r\n'));
  return `mailto:${encodeURIComponent(to.trim())}?subject=${enc(subject)}&body=${enc(body)}`;
}

/** Delay appeal (#136): button, editable email preview and revoke for one lateness entry. */
@Component({
  selector: 'app-appeal-draft',
  templateUrl: './appeal-draft.html',
  styleUrl: './appeal-draft.css',
})
export class AppealDraftComponent {
  private readonly api = inject(LatenessApi);
  readonly entry = input.required<LatenessEntry>();
  /** The entry changed on the server; the page reloads the list. */
  readonly changed = output<void>();

  protected readonly draft = signal<Draft | null>(null);
  protected readonly replaced = signal(false);
  protected readonly to = signal('');
  protected readonly subject = signal('');
  protected readonly body = signal('');
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  private readonly button = viewChild<ElementRef<HTMLButtonElement>>('draftButton');
  private readonly preview = viewChild<ElementRef<HTMLElement>>('preview');

  protected readonly plausible = plausibleAddress;

  protected until(iso: string): string {
    return new Date(iso).toLocaleString('en-GB', {
      weekday: 'short',
      day: 'numeric',
      month: 'long',
      hour: '2-digit',
      minute: '2-digit',
      timeZone: 'Europe/Vienna',
    });
  }

  protected async create() {
    this.error.set(null);
    this.busy.set(true);
    const hadAppeal = this.entry().appeal !== null || this.draft() !== null;
    try {
      const d = await firstValueFrom(this.api.createAppeal(this.entry().id));
      this.draft.set(d);
      this.replaced.set(hadAppeal);
      this.subject.set(d.subject);
      this.body.set(d.body);
      this.changed.emit();
      setTimeout(() => this.preview()?.nativeElement.focus());
    } catch (e) {
      this.error.set(this.message(e, 'The email could not be drafted. Please try again later.'));
    } finally {
      this.busy.set(false);
    }
  }

  protected async revoke(id: number) {
    this.error.set(null);
    this.busy.set(true);
    try {
      await firstValueFrom(this.api.revokeAppeal(id));
      if (this.draft()?.id === id) this.draft.set(null);
      this.changed.emit();
    } catch (e) {
      this.error.set(this.message(e, 'The link could not be revoked. Please try again later.'));
    } finally {
      this.busy.set(false);
    }
  }

  protected cancel() {
    this.draft.set(null);
    this.error.set(null);
    setTimeout(() => this.button()?.nativeElement.focus());
  }

  protected openMail() {
    if (!plausibleAddress(this.to())) return;
    mailer.open(mailtoUrl(this.to(), this.subject(), this.body()));
  }

  private message(e: unknown, fallback: string): string {
    if (e instanceof HttpErrorResponse) {
      if (e.status === 409) return e.error?.message ?? "The recorded delay doesn't explain this lateness.";
      if (e.status === 404) return 'This lateness entry was not found.';
    }
    return fallback;
  }
}
