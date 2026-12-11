import { DepartureBoard } from '../shared/departure-board';
import { GuestPanel } from '../shared/guest-panel';
import { Component, inject } from '@angular/core';
import { ActivatedRoute } from '@angular/router';

/** Stand-in for screens later sprints build. The title comes from the route. */
@Component({
  selector: 'app-placeholder-page',
  imports: [DepartureBoard, GuestPanel],
  template: `
    <app-guest-panel
      id="placeholder"
      kicker="Coming later"
      [title]="title"
      lead="This screen is not built yet."
      [points]="[
        'Planned for a later sprint',
        'Until then, Home shows your leave-by time and the live departures',
      ]"
      action="Back to Home"
      link="/"
      exampleLabel="Meanwhile: live at the school stops"
    >
      <app-departure-board [compact]="true" [perStop]="3" title="Live departures" />
    </app-guest-panel>
  `,
})
export class PlaceholderPage {
  protected readonly title = inject(ActivatedRoute).snapshot.title ?? '';
}
