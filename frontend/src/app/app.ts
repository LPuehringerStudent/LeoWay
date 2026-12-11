import { Component, inject, OnInit, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { ApiHealth } from './core/api-health';
import { Session } from './core/session';

@Component({
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  selector: 'app-root',
  template: `
    <a class="skip" href="#main">Skip to content</a>
    <header class="bar">
      <a class="brand" routerLink="/">
        <span class="brand__mark" aria-hidden="true">L</span>LeoWay
      </a>
      <nav aria-label="Main">
        <a
          routerLink="/"
          routerLinkActive="active"
          [routerLinkActiveOptions]="{ exact: true }"
          ariaCurrentWhenActive="page"
          >Home</a
        >
        @if (session.me()?.admin) {
          <a routerLink="/admin/feeds" routerLinkActive="active" ariaCurrentWhenActive="page"
            >Admin</a
          >
        }
        <a routerLink="/route" routerLinkActive="active" ariaCurrentWhenActive="page">Route</a>
        <a routerLink="/statistics" routerLinkActive="active" ariaCurrentWhenActive="page"
          >Statistics</a
        >
        @if (session.me()) {
          <a routerLink="/settings" routerLinkActive="active" ariaCurrentWhenActive="page"
            >Settings</a
          >
        }
        <a routerLink="/privacy" routerLinkActive="active" ariaCurrentWhenActive="page">Privacy</a>
      </nav>
      @if (session.me()) {
        <button type="button" class="logout" (click)="logout()" [disabled]="signingOut()">
          {{ signingOut() ? 'Logging out…' : 'Log out' }}
        </button>
      }
    </header>
    <main id="main" tabindex="-1"><router-outlet /></main>
    <footer class="foot">
      <p role="status">
        @switch (api()) {
          @case ('Ready') {
            LeoWay server is running
          }
          @case ('Unavailable') {
            <strong>LeoWay server not reachable.</strong> Data may be out of date.
          }
          @default {
            Checking the LeoWay server…
          }
        }
      </p>
      <p>A school project at HTL Leonding</p>
    </footer>
  `,
  styles: `
    :host {
      display: flex;
      flex-direction: column;
      min-height: 100dvh;
    }
    .bar {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: var(--space-2) var(--space-4);
      padding: var(--space-3) var(--space-5);
      background: var(--surface);
      border-bottom: var(--rule-w) solid var(--rule);
      /* Signal stripe: amber under the black rule, like the band on Linz AG stop signs. */
      box-shadow: 0 6px 0 var(--amber);
      margin-bottom: 6px;
    }
    .brand {
      display: flex;
      align-items: center;
      gap: var(--space-2);
      color: var(--text);
      font-family: var(--display);
      font-weight: 700;
      font-size: 1.35rem;
      letter-spacing: -0.01em;
      text-decoration: none;
      min-height: 2.75rem;
    }
    .brand__mark {
      display: grid;
      place-items: center;
      width: 2.25rem;
      height: 2.25rem;
      background: var(--night);
      color: var(--amber);
      font-size: 1.15rem;
    }
    nav {
      display: flex;
      flex-wrap: wrap;
      gap: var(--space-1);
      margin-left: auto;
    }
    nav a,
    .logout {
      display: inline-flex;
      align-items: center;
      min-height: 2.75rem;
      padding: 0 var(--space-3);
      color: var(--text);
      text-decoration: none;
      border-bottom: var(--rule-w) solid transparent;
      margin-bottom: calc(-1 * var(--space-3) - var(--rule-w));
      padding-bottom: var(--space-3);
      padding-top: var(--space-3);
    }
    nav a:hover {
      border-bottom-color: var(--line);
    }
    nav a.active {
      border-bottom-color: var(--rule);
      font-weight: 650;
    }
    .logout {
      font: inherit;
      background: transparent;
      border: 0;
      color: var(--muted);
      cursor: pointer;
      margin-bottom: 0;
      padding: 0 var(--space-3);
    }
    .logout:hover {
      color: var(--text);
      text-decoration: underline;
    }
    .logout:disabled {
      cursor: progress;
    }
    main {
      width: 100%;
      max-width: 78rem;
      margin: 0 auto;
      padding: var(--space-6) var(--space-5) var(--space-8);
      flex: 1;
    }
    main:focus {
      outline: none;
    }
    .foot {
      width: 100%;
      max-width: 78rem;
      margin: 0 auto;
      padding: var(--space-4) var(--space-5) var(--space-5);
      /* The rule stays inside the content edges, like the cards above it. */
      background: linear-gradient(var(--line), var(--line)) top center /
        calc(100% - 2 * var(--space-5)) 1px no-repeat;
      color: var(--muted);
      font-size: var(--step--1);
      display: flex;
      flex-wrap: wrap;
      justify-content: space-between;
      gap: var(--space-1) var(--space-4);
    }
    .foot p {
      margin: 0;
    }
    .skip {
      position: absolute;
      left: -999px;
      display: inline-flex;
      align-items: center;
      min-height: 2.75rem;
    }
    .skip:focus {
      left: var(--space-2);
      top: var(--space-2);
      z-index: 1;
      background: var(--surface);
      color: var(--text);
      padding: var(--space-2);
    }
    @media (max-width: 560px) {
      .bar {
        padding: var(--space-3) var(--space-4) 0;
        display: grid;
        grid-template-columns: 1fr auto;
      }
      .logout {
        grid-column: 2;
        grid-row: 1;
        min-height: 2.75rem;
      }
      nav {
        grid-column: 1 / -1;
        grid-row: 2;
        margin-left: calc(-1 * var(--space-3));
        gap: 0;
      }
      nav a {
        margin-bottom: calc(-1 * var(--rule-w));
        padding-top: var(--space-2);
        padding-bottom: var(--space-2);
      }
      main {
        padding: var(--space-5) var(--space-4) var(--space-6);
      }
      .foot {
        padding: var(--space-4);
        background-size: calc(100% - 2 * var(--space-4)) 1px;
      }
    }
  `,
})
export class App implements OnInit {
  protected readonly session = inject(Session);
  protected readonly api = toSignal(inject(ApiHealth).status);
  protected readonly signingOut = signal(false);
  private readonly router = inject(Router);

  ngOnInit() {
    void this.session.refresh();
  }

  protected async logout() {
    if (this.signingOut()) {
      return;
    }
    this.signingOut.set(true);
    try {
      await this.session.logout();
      await this.router.navigateByUrl('/connect', {
        replaceUrl: true,
        state: { returningUser: true },
      });
    } finally {
      this.signingOut.set(false);
    }
  }
}
