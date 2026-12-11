import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';

/** The privacy text (L01–L03), used on the Privacy page and before connecting WebUntis. */
@Component({
  selector: 'app-privacy-info',
  imports: [RouterLink],
  templateUrl: './privacy-info.html',
  styles: `
    /* Set in columns on wide screens; every section starts with a rule, like a timetable notice. */
    :host {
      display: block;
      columns: 2 24rem;
      column-gap: var(--space-7);
    }
    h2 {
      font-size: var(--step-2);
      margin: var(--space-6) 0 var(--space-2);
      padding-top: var(--space-3);
      border-top: var(--rule-w) solid var(--rule);
      break-after: avoid;
    }
    h2:first-child {
      margin-top: 0;
      border-top: 0;
      padding-top: 0;
    }
    p,
    li {
      margin: var(--space-2) 0;
      break-inside: avoid;
      max-width: 62ch;
    }
    ul {
      padding-left: 1.2rem;
      margin: 0;
    }
    li::marker {
      color: var(--muted);
    }
  `,
})
export class PrivacyInfo {}
