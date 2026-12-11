import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';

/**
 * Logged-out (and other "not yet") state of a page: headline, one sentence, what the page will show, one amber
 * action, beside a labelled example of the real UI (projected content). Never a lone "please log in" box.
 */
@Component({
  selector: 'app-guest-panel',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink],
  template: `
    <section class="guest" [attr.aria-labelledby]="'guest-' + id()">
      <div>
        <p class="guest__kicker">{{ kicker() }}</p>
        <h1 [id]="'guest-' + id()">{{ title() }}</h1>
        <p class="lead">{{ lead() }}</p>
        @if (points().length) {
          <ul class="guest__points">
            @for (p of points(); track p) {
              <li>{{ p }}</li>
            }
          </ul>
        }
        @if (action()) {
          <a class="btn btn--amber" [routerLink]="link()">{{ action() }}</a>
        }
        <ng-content select="[guest-after]" />
      </div>
      <figure class="example guest__example">
        <figcaption class="example__tag">{{ exampleLabel() }}</figcaption>
        <ng-content />
      </figure>
    </section>
  `,
  styles: `
    :host {
      display: block;
    }
    .guest__kicker {
      font-family: var(--display);
      font-weight: 700;
      font-size: var(--step-1);
      color: var(--muted);
      margin-bottom: var(--space-2);
    }
    .guest__example {
      margin: 0;
      background: var(--surface);
      min-width: 0;
    }
  `,
})
export class GuestPanel {
  readonly id = input.required<string>();
  readonly kicker = input('');
  readonly title = input.required<string>();
  readonly lead = input.required<string>();
  readonly points = input<string[]>([]);
  readonly action = input('Connect WebUntis');
  readonly link = input('/connect');
  readonly exampleLabel = input('Example');
}
