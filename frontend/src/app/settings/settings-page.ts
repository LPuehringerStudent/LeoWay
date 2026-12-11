import { HttpErrorResponse } from '@angular/common/http';
import { Component, ElementRef, inject, OnInit, signal, viewChild } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { ApiClient } from '../core/api-client';
import { Session } from '../core/session';
import { WebUntisApi, WebUntisStatus } from '../core/webuntis-api';
import { AlertsCard } from './alerts-card';

const syncFormat = new Intl.DateTimeFormat('en-GB', {
  dateStyle: 'medium',
  timeStyle: 'short',
  timeZone: 'Europe/Vienna',
});

@Component({
  selector: 'app-settings-page',
  imports: [RouterLink, AlertsCard],
  templateUrl: './settings-page.html',
  styleUrl: './settings-page.css',
})
export class SettingsPage implements OnInit {
  protected readonly session = inject(Session);
  private readonly api = inject(ApiClient);
  private readonly webUntis = inject(WebUntisApi);
  private readonly router = inject(Router);
  private readonly confirmation = viewChild<ElementRef<HTMLDialogElement>>('confirmation');

  protected readonly loading = signal(true);
  protected readonly status = signal<WebUntisStatus | null>(null);
  protected readonly noStudentAccount = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly deleteError = signal('');

  async ngOnInit() {
    try {
      if (await this.session.refresh()) {
        this.status.set(await firstValueFrom(this.webUntis.status()));
      }
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status === 403) {
        this.noStudentAccount.set(true);
      } else {
        this.error.set('WebUntis status could not be loaded. Please try again later.');
      }
    } finally {
      this.loading.set(false);
    }
  }

  protected syncTime(instant: string): string {
    return syncFormat.format(new Date(instant));
  }

  protected async disconnect() {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set('');
    try {
      await firstValueFrom(this.webUntis.disconnect());
      this.status.set({
        connected: false,
        username: null,
        syncedAt: null,
        firstLesson: null,
        available: true,
        needsReconnect: false,
      });
    } catch {
      this.error.set('WebUntis could not be disconnected. Please try again.');
    } finally {
      this.busy.set(false);
    }
  }

  protected async logout() {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    await this.session.logout();
    await this.router.navigateByUrl('/connect', {
      replaceUrl: true,
      state: { returningUser: true },
    });
  }

  protected openConfirmation() {
    this.deleteError.set('');
    this.confirmation()?.nativeElement.showModal();
  }

  protected cancelConfirmation(event: Event) {
    if (this.busy()) {
      event.preventDefault();
    }
  }

  protected async deleteAccount() {
    if (this.busy() || !this.confirmation()?.nativeElement.open) {
      return;
    }
    this.busy.set(true);
    this.deleteError.set('');
    try {
      await firstValueFrom(this.api.delete('/api/me'));
    } catch {
      this.deleteError.set('Your account could not be deleted. Please try again.');
      this.busy.set(false);
      return;
    }
    this.confirmation()?.nativeElement.close();
    await this.session.logout();
    await this.router.navigateByUrl('/', { replaceUrl: true });
  }
}
