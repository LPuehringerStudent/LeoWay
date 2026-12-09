import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { FeedHealth } from '../core/feed-health';
import { DepartureBoard } from '../shared/departure-board';
import { HowItWorks } from './how-it-works';
import { MorningExample } from './morning-example';
import { feedText } from './feed-text';

/**
 * Home for visitors who are not logged in: the live board, a worked example, how it works, what LeoWay reads and
 * never stores, and the open data behind it.
 */
@Component({
  selector: 'app-guest-home',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, DepartureBoard, MorningExample, HowItWorks],
  templateUrl: './guest-home.html',
  styleUrl: './guest-home.css',
})
export class GuestHome {
  protected readonly feed = toSignal(inject(FeedHealth).linzAg);
  protected readonly feedText = feedText;

}
