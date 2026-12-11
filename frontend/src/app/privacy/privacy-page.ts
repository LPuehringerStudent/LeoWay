import { Component } from '@angular/core';
import { PrivacyInfo } from './privacy-info';

@Component({
  selector: 'app-privacy-page',
  imports: [PrivacyInfo],
  template: `
    <h1>Privacy</h1>
    <section class="card data-sources" aria-labelledby="data-sources-heading">
      <h2 id="data-sources-heading">Data sources</h2>
      <ul>
        <li>
          Data source: Mobilitätsverbünde Österreich OG –
          <a href="https://data.mobilitaetsverbuende.at/">data.mobilitaetsverbuende.at</a>
        </li>
        <li><a href="https://www.linzag.at/">Linz AG</a> (live departures)</li>
        <li>
          <a href="https://www.openstreetmap.org/copyright">OpenStreetMap contributors</a> (map
          data)
        </li>
      </ul>
    </section>
    <app-privacy-info />
  `,
  styles: `
    :host {
      display: grid;
      gap: var(--space-7);
    }
    h1 {
      font-size: var(--step-5);
      max-width: 10ch;
      margin: 0;
    }
    .data-sources {
      padding: var(--space-5);
    }
    .data-sources ul {
      list-style: none;
      margin: var(--space-3) 0 0;
      padding: 0;
      display: grid;
      gap: var(--space-1) var(--space-6);
    }
    @media (min-width: 900px) {
      .data-sources ul {
        grid-template-columns: repeat(3, minmax(0, 1fr));
      }
    }
    .data-sources li {
      padding: var(--space-2) 0;
      border-bottom: 1px solid var(--line);
    }
    .data-sources a {
      display: inline-flex;
      align-items: center;
      min-height: 2.75rem;
      overflow-wrap: anywhere;
      font-weight: 600;
    }
  `,
})
export class PrivacyPage {}
