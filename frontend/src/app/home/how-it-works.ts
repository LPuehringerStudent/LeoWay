import { ChangeDetectionStrategy, Component } from '@angular/core';
import { DotMatrix } from '../shared/dot-matrix';

/** The five steps from WebUntis to the alert, each with the piece of UI it produces (guest Home, section 02). */
@Component({
  selector: 'app-how-it-works',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DotMatrix],
  templateUrl: './how-it-works.html',
  styleUrl: './how-it-works.css',
})
export class HowItWorks {}
