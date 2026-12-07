import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Observable, of, throwError } from 'rxjs';
import { LatenessApi, LatenessList } from '../core/lateness-api';
import { LatenessPage } from './lateness-page';

describe('LatenessPage (#121)', () => {
  const list = vi.fn();

  async function render(result: Observable<LatenessList>) {
    list.mockReturnValue(result);
    TestBed.configureTestingModule({
      providers: [provideRouter([]), { provide: LatenessApi, useValue: { list } }],
    });
    const fixture = TestBed.createComponent(LatenessPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    return { page, text: page.textContent?.replace(/\s+/g, ' ') ?? '' };
  }

  afterEach(() => TestBed.resetTestingModule());

  it('shows each entry with the matched delay or says there is no match', async () => {
    const { page, text } = await render(
      of({
        days: 30,
        hasRoute: true,
        entries: [
          {
            id: 2,
            date: '2026-12-04',
            lessonStart: '2026-12-04T08:00:00+01:00',
            arrivedAt: '2026-12-04T08:03:00+01:00',
            minutesLate: 3,
            connection: null,
          },
          {
            id: 1,
            date: '2026-12-02',
            lessonStart: '2026-12-02T08:00:00+01:00',
            arrivedAt: '2026-12-02T08:07:00+01:00',
            minutesLate: 7,
            connection: {
              line: '19',
              stopId: '60500120',
              atSchool: true,
              plannedAt: '2026-12-02T07:52:00+01:00',
              delayMinutes: 7,
              source: 'PREDICTION',
              cancelled: false,
            },
          },
        ],
      }),
    );
    const items = [...page.querySelectorAll('li')].map((li) => li.textContent?.replace(/\s+/g, ' ') ?? '');
    expect(items).toHaveLength(2);
    expect(items[0]).toContain('Friday 4 December');
    expect(items[0]).toContain('3 min late');
    expect(items[0]).toContain('No recorded connection found');
    expect(items[1]).toContain('lesson at 08:00, arrived 08:07');
    expect(items[1]).toContain('Line 19, planned 07:52 at your school stop: 7 min late');
    expect(items[1]).toContain('Prediction');
    expect(text).not.toContain('Save a route');
  });

  it('labels a record without live data as timetable only', async () => {
    const { text } = await render(
      of({
        days: 30,
        hasRoute: true,
        entries: [
          {
            id: 1,
            date: '2026-12-02',
            lessonStart: '2026-12-02T08:00:00+01:00',
            arrivedAt: '2026-12-02T08:07:00+01:00',
            minutesLate: 7,
            connection: {
              line: '19',
              stopId: '60501720',
              atSchool: false,
              plannedAt: '2026-12-02T07:40:00+01:00',
              delayMinutes: null,
              source: 'TIMETABLE',
              cancelled: false,
            },
          },
        ],
      }),
    );
    expect(text).toContain('at your home stop: no live data recorded');
    expect(text).toContain('Timetable only');
  });

  it('handles no entries, no route, login and errors', async () => {
    let r = await render(of({ days: 30, hasRoute: false, entries: [] }));
    expect(r.text).toContain('No lateness entries in the last 30 days');
    expect(r.text).toContain('Save a route');
    TestBed.resetTestingModule();
    r = await render(throwError(() => new HttpErrorResponse({ status: 401 })));
    expect(r.text).toContain('Log in with WebUntis');
    TestBed.resetTestingModule();
    r = await render(throwError(() => new HttpErrorResponse({ status: 500 })));
    expect(r.page.querySelector('[role="alert"]')?.textContent).toContain('could not be loaded');
  });
});
