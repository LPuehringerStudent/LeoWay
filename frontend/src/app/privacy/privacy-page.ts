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
          <a href="https://www.openstreetmap.org/copyright">OpenStreetMap contributors</a> (map data)
        </li>
      </ul>
    </section>
    <app-privacy-info />
  `,
  styles: `
    h1 { font-size: 1.4rem; margin: 0.25rem 0 0.5rem; }
    .data-sources { margin-bottom: 1rem; }
    ul { margin: 0; padding-left: 1.2rem; }
    li + li { margin-top: 0.35rem; }
    a { overflow-wrap: anywhere; }
  `,
})
export class PrivacyPage {}
