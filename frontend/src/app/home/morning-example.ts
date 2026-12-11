import { ChangeDetectionStrategy, Component } from '@angular/core';
import { DotMatrix } from '../shared/dot-matrix';

/** One school morning on the timeline, labelled as an example (guest Home, section 01). */
@Component({
  selector: 'app-morning-example',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DotMatrix],
  templateUrl: './morning-example.html',
  styleUrl: './morning-example.css',
})
export class MorningExample {
  /**
   * The worked example on Home for guests: a real MOTIS trip (recorded 2026-12-04, arrive by 07:55), with example
   * walks and buffer. Positions are minutes after 07:21 over the 34 minutes to the lesson.
   */
  protected readonly exampleMorning = [
    {
      time: '7:21',
      what: 'Leave home',
      where: '10 min walk to Linz/Donau Hauptbahnhof',
      at: 0,
      line: '',
      key: true,
    },
    {
      time: '7:31',
      what: 'Tram',
      where: 'from Linz/Donau Hauptbahnhof',
      at: (10 / 34) * 100,
      line: '4',
      key: false,
    },
    {
      time: '7:40',
      what: 'Meixnerkreuzung',
      where: 'get off, walk 6 min',
      at: (19 / 34) * 100,
      line: '',
      key: false,
    },
    {
      time: '7:46',
      what: 'Limesstraße',
      where: '3 min to the door',
      at: (25 / 34) * 100,
      line: '',
      key: false,
    },
    {
      time: '7:49',
      what: 'At HTL Leonding',
      where: '6 min to spare',
      at: (28 / 34) * 100,
      line: '',
      key: false,
    },
    { time: '7:55', what: 'First lesson', where: 'Mathematics', at: 100, line: '', key: true },
  ];
}
