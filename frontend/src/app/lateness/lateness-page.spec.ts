import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Observable, of, throwError } from 'rxjs';
import { LatenessApi, LatenessList } from '../core/lateness-api';
import { LatenessPage, mailto } from './lateness-page';

describe('LatenessPage (#121)', () => {
  const list = vi.fn();
  const draftAppeal = vi.fn();
  const revokeAppeal = vi.fn();

  async function render(result: Observable<LatenessList>) {
    list.mockReturnValue(result);
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: LatenessApi, useValue: { list, draftAppeal, revokeAppeal } },
      ],
    });
    const fixture = TestBed.createComponent(LatenessPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    return { fixture, page, text: page.textContent?.replace(/\s+/g, ' ') ?? '' };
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
            appealable: false,
            appealBasis: null,
            appeal: null,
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
            appealable: false,
            appealBasis: null,
            appeal: null,
          },
        ],
      }),
    );
    const items = [...page.querySelectorAll('li')].map(
      (li) => li.textContent?.replace(/\s+/g, ' ') ?? '',
    );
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
            appealable: false,
            appealBasis: null,
            appeal: null,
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

  describe('delay appeal (#136)', () => {
    const matched: LatenessList = {
      days: 30,
      hasRoute: true,
      entries: [
        {
          id: 1,
          date: '2026-12-02',
          lessonStart: '2026-12-02T08:00:00+01:00',
          arrivedAt: '2026-12-02T08:13:00+01:00',
          minutesLate: 13,
          connection: {
            line: '19',
            stopId: '60500120',
            atSchool: true,
            plannedAt: '2026-12-02T07:52:00+01:00',
            delayMinutes: 11,
            source: 'PREDICTION',
            cancelled: false,
          },
          appealable: true,
          appealBasis: 'DELAY',
          appeal: null,
        },
        {
          id: 2,
          date: '2026-12-03',
          lessonStart: '2026-12-03T08:00:00+01:00',
          arrivedAt: '2026-12-03T08:30:00+01:00',
          minutesLate: 30,
          connection: null,
          appealable: false,
          appealBasis: null,
          appeal: null,
        },
      ],
    };
    const url = 'https://leoway.test/verify/abc';

    it('offers an appeal only on entries the delay explains, then shows an editable email', async () => {
      draftAppeal.mockReturnValue(
        of({
          id: 7,
          verifyUrl: url,
          expiresAt: '2027-01-06T11:00:00+01:00',
          subject: 'Delay appeal',
          body: `Link: ${url}`,
        }),
      );
      const { fixture, page } = await render(of(structuredClone(matched)));
      const items = page.querySelectorAll('li');
      expect(items[1].querySelector('button')).toBeNull();
      const draft = items[0].querySelector('button') as HTMLButtonElement;
      expect(draft.textContent).toContain('Draft appeal');
      expect(items[0].textContent).toContain('The recorded delay explains your lateness.');
      draft.click();
      await fixture.whenStable();
      fixture.detectChanges();
      await fixture.whenStable();

      expect(draftAppeal).toHaveBeenCalledWith(1);
      const body = page.querySelector('textarea') as HTMLTextAreaElement;
      expect(body.value).toContain(url);
      const link = page.querySelector('a.btn') as HTMLAnchorElement;
      expect(link.getAttribute('href')).toContain('mailto:?subject=Delay%20appeal');
      expect(page.textContent).toContain('Verification link active until 6 January');
    });

    it('withdraws the link', async () => {
      revokeAppeal.mockReturnValue(of(undefined));
      const list = structuredClone(matched);
      list.entries[0].appeal = {
        id: 7,
        createdAt: '2026-12-07T11:00:00+01:00',
        expiresAt: '2027-01-06T11:00:00+01:00',
      };
      const { fixture, page } = await render(of(list));
      const withdraw = [...page.querySelectorAll('button')].find((b) =>
        b.textContent?.includes('Withdraw link'),
      );
      withdraw!.click();
      await fixture.whenStable();
      fixture.detectChanges();
      expect(revokeAppeal).toHaveBeenCalledWith(7);
      expect(page.textContent).not.toContain('Verification link active');
      expect(page.textContent).toContain('Draft appeal');
    });

    it('builds a mailto link with the recipient, subject and CRLF line breaks', () => {
      expect(mailto(' teacher@school.at ', 'Late & sorry', 'a\nb')).toBe(
        'mailto:teacher@school.at?subject=Late%20%26%20sorry&body=a%0D%0Ab',
      );
    });
  });
});
