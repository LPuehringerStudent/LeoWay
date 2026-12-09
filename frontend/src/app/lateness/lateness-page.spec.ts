import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Observable, of, throwError } from 'rxjs';
import { LatenessApi, LatenessEntry, LatenessList } from '../core/lateness-api';
import { mailer } from './appeal-draft';
import { LatenessPage } from './lateness-page';

describe('LatenessPage (#121)', () => {
  const list = vi.fn();
  const createAppeal = vi.fn();
  const revokeAppeal = vi.fn();

  async function render(result: Observable<LatenessList>) {
    list.mockReturnValue(result);
    TestBed.configureTestingModule({
      providers: [provideRouter([]), { provide: LatenessApi, useValue: { list, createAppeal, revokeAppeal } }],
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
            appealable: false,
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
            appeal: null,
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
            appealable: false,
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
    const entry = (over: Partial<LatenessEntry> = {}): LatenessEntry => ({
      id: 5,
      date: '2026-12-02',
      lessonStart: '2026-12-02T08:00:00+01:00',
      arrivedAt: '2026-12-02T08:13:00+01:00',
      minutesLate: 13,
      connection: {
        line: '19',
        stopId: '60500120',
        atSchool: true,
        plannedAt: '2026-12-02T07:45:00+01:00',
        delayMinutes: 11,
        source: 'PREDICTION',
        cancelled: false,
      },
      appealable: true,
      appeal: null,
      ...over,
    });
    const listOf = (...entries: LatenessEntry[]) => of({ days: 30, hasRoute: true, entries });
    const draft = {
      id: 9,
      expiresAt: '2026-12-16T10:00:00+01:00',
      verifyUrl: 'https://leoway.example/verify/abc',
      subject: 'Verspätung Müller am 02.12.',
      body: 'Sehr geehrte Frau Prof. Öhler,\nder Bus 19 hatte 11 Minuten Verspätung.\nGrüße',
    };
    const button = (page: HTMLElement, label: string) =>
      [...page.querySelectorAll('button')].find((b) => b.textContent?.includes(label));
    const type = (el: HTMLInputElement | HTMLTextAreaElement, value: string) => {
      el.value = value;
      el.dispatchEvent(new Event('input'));
    };
    async function settle(fixture: { detectChanges(): void; whenStable(): Promise<unknown> }) {
      await fixture.whenStable();
      fixture.detectChanges();
    }
    async function renderFixture(result: Observable<LatenessList>) {
      list.mockReturnValue(result);
      TestBed.configureTestingModule({
        providers: [provideRouter([]), { provide: LatenessApi, useValue: { list, createAppeal, revokeAppeal } }],
      });
      const fixture = TestBed.createComponent(LatenessPage);
      fixture.detectChanges();
      await settle(fixture);
      return { fixture, page: fixture.nativeElement as HTMLElement };
    }
    async function click(fixture: Parameters<typeof settle>[0], b: HTMLElement | undefined) {
      b?.click();
      fixture.detectChanges();
      await settle(fixture);
      await new Promise((r) => setTimeout(r));
      fixture.detectChanges();
    }

    beforeEach(() => {
      createAppeal.mockReset();
      revokeAppeal.mockReset();
    });

    it('shows the button only for appealable entries', async () => {
      const { page } = await renderFixture(
        listOf(
          entry({ id: 1 }),
          entry({ id: 2, appealable: false }),
          entry({ id: 3, appealable: false, connection: null }),
        ),
      );
      const items = [...page.querySelectorAll('li')];
      expect(items[0].textContent).toContain('Confirm and draft email');
      expect(items[1].textContent).not.toContain('Confirm and draft email');
      expect(items[1].textContent).toContain("The recorded delay doesn't explain this lateness.");
      expect(items[2].textContent).not.toContain('Confirm and draft email');
      expect(items[2].textContent).toContain('No recorded connection found');
      expect(items[2].textContent).not.toContain("doesn't explain");
    });

    it('fills the preview from the POST response and focuses it', async () => {
      createAppeal.mockReturnValue(of(draft));
      const { fixture, page } = await renderFixture(listOf(entry()));
      await click(fixture, button(page, 'Confirm and draft email'));
      expect(createAppeal).toHaveBeenCalledWith(5);
      expect((page.querySelector('input[type="text"]') as HTMLInputElement).value).toBe(draft.subject);
      expect((page.querySelector('textarea') as HTMLTextAreaElement).value).toBe(draft.body);
      expect((page.querySelector('input[type="email"]') as HTMLInputElement).value).toBe('');
      expect(page.textContent).toContain(draft.verifyUrl);
      expect(page.textContent).toContain('Valid until');
      expect(page.querySelectorAll('label')).toHaveLength(3);
      expect(document.activeElement).toBe(page.querySelector('section'));
    });

    it('builds the mailto URL with encoded umlauts and line breaks, and only for a plausible address', async () => {
      createAppeal.mockReturnValue(of(draft));
      const open = vi.spyOn(mailer, 'open').mockImplementation(() => undefined);
      const { fixture, page } = await renderFixture(listOf(entry()));
      await click(fixture, button(page, 'Confirm and draft email'));
      const send = button(page, 'Open in mail app') as HTMLButtonElement;
      expect(send.disabled).toBe(true);
      type(page.querySelector('input[type="email"]') as HTMLInputElement, 'not an address');
      fixture.detectChanges();
      expect(send.disabled).toBe(true);
      type(page.querySelector('input[type="email"]') as HTMLInputElement, 'klassenvorstand@schule.at');
      fixture.detectChanges();
      expect(send.disabled).toBe(false);
      send.click();
      expect(open).toHaveBeenCalledTimes(1);
      const url = open.mock.calls[0][0];
      expect(url.startsWith('mailto:klassenvorstand%40schule.at?subject=')).toBe(true);
      expect(url).toContain('subject=Versp%C3%A4tung%20M%C3%BCller%20am%2002.12.');
      expect(url).toContain('Sehr%20geehrte%20Frau%20Prof.%20%C3%96hler%2C%0D%0Ader%20Bus%2019');
      expect(url).toContain('Minuten%20Versp%C3%A4tung.%0D%0AGr%C3%BC%C3%9Fe');
      expect(url).not.toContain('\n');
      open.mockRestore();
    });

    it('closes with Escape or Cancel and returns focus to the button', async () => {
      createAppeal.mockReturnValue(of(draft));
      const { fixture, page } = await renderFixture(listOf(entry()));
      const draftButton = button(page, 'Confirm and draft email');
      await click(fixture, draftButton);
      page.querySelector('section')?.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
      fixture.detectChanges();
      await new Promise((r) => setTimeout(r));
      expect(page.querySelector('section')).toBeNull();
      expect(document.activeElement).toBe(draftButton);
      await click(fixture, draftButton);
      await click(fixture, button(page, 'Cancel'));
      expect(page.querySelector('section')).toBeNull();
    });

    it('shows an active appeal and revokes it with DELETE, then reloads', async () => {
      revokeAppeal.mockReturnValue(of(undefined));
      const { fixture, page } = await renderFixture(
        listOf(entry({ appeal: { id: 9, createdAt: '2026-12-02T09:00:00+01:00', expiresAt: '2026-12-16T10:00:00+01:00' } })),
      );
      expect(page.textContent).toContain('Link sent, valid until');
      list.mockClear();
      await click(fixture, button(page, 'Revoke link'));
      expect(revokeAppeal).toHaveBeenCalledWith(9);
      expect(list).toHaveBeenCalledTimes(1);
    });

    it('notes that the previous link stops working when drafting again', async () => {
      createAppeal.mockReturnValue(of(draft));
      const { fixture, page } = await renderFixture(
        listOf(entry({ appeal: { id: 8, createdAt: '2026-12-02T09:00:00+01:00', expiresAt: '2026-12-16T10:00:00+01:00' } })),
      );
      await click(fixture, button(page, 'Draft again'));
      expect(page.textContent).toContain('previous link stops working');
    });

    it('shows a 409 and other errors inline', async () => {
      createAppeal.mockReturnValue(
        throwError(() => new HttpErrorResponse({ status: 409, error: { message: 'Not appealable.' } })),
      );
      const { fixture, page } = await renderFixture(listOf(entry()));
      await click(fixture, button(page, 'Confirm and draft email'));
      expect(page.querySelector('[role="alert"]')?.textContent).toContain('Not appealable.');
      expect(page.querySelector('section')).toBeNull();
      createAppeal.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 500 })));
      await click(fixture, button(page, 'Confirm and draft email'));
      expect(page.querySelector('[role="alert"]')?.textContent).toContain('could not be drafted');
    });
  });
});
