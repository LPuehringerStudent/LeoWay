import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { firstValueFrom } from 'rxjs';
import { AlertChannel, AlertsApi } from '../core/alerts-api';

type Kind = 'discord' | 'email';

/** State of one channel, so that Discord and email never clear each other's status. */
class ChannelState {
  readonly channel = signal<AlertChannel | null>(null);
  readonly busy = signal(false);
  readonly editing = signal(false);
  readonly message = signal<string | null>(null);
  readonly error = signal<string | null>(null);
}

/**
 * Alert channels in Settings (#62, #120, F04). Discord: the student pastes a webhook URL from their own
 * channel. Email: they type an address. Both are secrets: they stay in the input until saved and are never shown
 * again. Each channel gets a test message when it is saved.
 */
@Component({
  selector: 'app-alerts-card',
  imports: [FormsModule],
  templateUrl: './alerts-card.html',
  styleUrl: '../connect/connect-page.css',
})
export class AlertsCard implements OnInit {
  private readonly api = inject(AlertsApi);

  protected readonly discord = new ChannelState();
  protected readonly email = new ChannelState();
  protected readonly loaded = signal(false);
  protected readonly loadError = signal<string | null>(null);
  protected webhookUrl = '';
  protected emailAddress = '';

  async ngOnInit() {
    try {
      this.apply(await firstValueFrom(this.api.list()));
    } catch {
      this.loadError.set('Your alert channels could not be loaded.');
    }
    this.loaded.set(true);
  }

  protected async saveDiscord() {
    if (!this.webhookUrl.trim()) {
      return;
    }
    await this.run('discord', async () => {
      this.discord.channel.set(await firstValueFrom(this.api.setDiscord(this.webhookUrl.trim())));
      this.webhookUrl = '';
      this.discord.editing.set(false);
      this.discord.message.set('Saved. A test message is on its way to your Discord channel.');
    });
  }

  protected async saveEmail() {
    if (!this.emailAddress.trim()) {
      return;
    }
    await this.run('email', async () => {
      this.email.channel.set(await firstValueFrom(this.api.setEmail(this.emailAddress.trim())));
      this.emailAddress = '';
      this.email.editing.set(false);
      this.email.message.set('Saved. A test email is on its way to your inbox.');
    });
  }

  protected async test(kind: Kind) {
    await this.run(
      kind,
      async () => {
        this.state(kind).channel.set(await firstValueFrom(this.api.test(kind)));
        this.state(kind).message.set(
          kind === 'discord' ? 'Test message sent to Discord.' : 'Test email sent.',
        );
      },
      true,
    );
  }

  protected async remove(kind: Kind) {
    await this.run(kind, async () => {
      await firstValueFrom(this.api.remove(kind));
      this.state(kind).channel.set(null);
      this.state(kind).message.set(
        kind === 'discord' ? 'Discord alerts removed.' : 'Email alerts removed.',
      );
    });
  }

  private state(kind: Kind) {
    return kind === 'discord' ? this.discord : this.email;
  }

  private apply(channels: AlertChannel[]) {
    this.discord.channel.set(channels.find((c) => c.kind === 'DISCORD') ?? null);
    this.email.channel.set(channels.find((c) => c.kind === 'EMAIL') ?? null);
  }

  private async run(kind: Kind, work: () => Promise<void>, reloadOnConflict = false) {
    const s = this.state(kind);
    if (s.busy()) {
      return;
    }
    s.busy.set(true);
    s.message.set(null);
    s.error.set(null);
    try {
      await work();
    } catch (e) {
      s.error.set(errorText(e, kind));
      if (reloadOnConflict && e instanceof HttpErrorResponse && e.status === 409) {
        const channels = await firstValueFrom(this.api.list()).catch(() => null);
        if (channels) {
          s.channel.set(channels.find((c) => c.kind === kind.toUpperCase()) ?? null);
        }
      }
    } finally {
      s.busy.set(false);
    }
  }
}

/** What went wrong, in words; the server's own message for 400 and 409. */
export function errorText(e: unknown, channel: Kind): string {
  if (!(e instanceof HttpErrorResponse)) {
    return 'Something went wrong. Try again.';
  }
  const fromServer = e.error?.errors?.[0];
  const discord = channel === 'discord';
  switch (e.status) {
    case 400:
    case 409:
      return (
        fromServer ??
        (discord
          ? 'Discord did not accept this webhook URL.'
          : 'The mail server did not accept this address.')
      );
    case 429:
      return `Wait ${e.headers.get('Retry-After') ?? 'a few'} seconds before sending another test ${discord ? 'message' : 'email'}.`;
    case 503:
      return discord
        ? "Discord can't be reached right now. Nothing was changed; try again in a moment."
        : "The mail server can't be reached right now. Nothing was changed; try again in a moment.";
    default:
      return 'Something went wrong. Try again.';
  }
}
