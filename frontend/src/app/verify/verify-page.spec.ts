import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap } from '@angular/router';
import { Observable, of, throwError } from 'rxjs';
import { AppealVerifyApi, VerifiedDelay } from '../core/appeal-verify-api';
import { VerifyPage } from './verify-page';

describe('VerifyPage (#136)', () => {
  const verify = vi.fn();
  const delay: VerifiedDelay = {
    line: '19',
    stopId: '60500120',
    stopName: 'Meixnerkreuzung',
    plannedAt: '2026-12-02T07:45:00+01:00',
    actualAt: '2026-12-02T07:56:00+01:00',
    delayMinutes: 11,
    cancelled: false,
    source: 'PREDICTION',
    recordedAt: '2026-12-02T07:58:00+01:00',
    expiresAt: '2026-12-16T10:00:00+01:00',
  };

  async function render(result: Observable<VerifiedDelay>) {
    verify.mockReturnValue(result);
    TestBed.configureTestingModule({
      providers: [
        { provide: AppealVerifyApi, useValue: { verify } },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap({ token: 'a b/c' }) } } },
      ],
    });
    const fixture = TestBed.createComponent(VerifyPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    return { page, text: page.textContent?.replace(/\s+/g, ' ') ?? '' };
  }

  afterEach(() => TestBed.resetTestingModule());

  it('renders a valid record as a definition list under one h1', async () => {
    const { page, text } = await render(of(delay));
    expect(verify).toHaveBeenCalledWith('a b/c');
    expect(page.querySelectorAll('h1')).toHaveLength(1);
    expect(page.querySelector('h2')?.textContent).toBe('Recorded delay');
    const rows = [...page.querySelectorAll('dl > div')].map(
      (d) => `${d.querySelector('dt')?.textContent} ${d.querySelector('dd')?.textContent?.trim()}`,
    );
    expect(rows).toEqual([
      'Line 19',
      'Stop Meixnerkreuzung',
      'Planned 07:45',
      'Actual 07:56',
      'Delay 11 min',
      'Source Prediction (real-time feed)',
      'Recorded at 2 December 2026, 07:58',
    ]);
    expect(text).toContain('The record cannot be changed after collection.');
  });

  it('shows Cancelled instead of an actual time', async () => {
    const { text } = await render(of({ ...delay, cancelled: true, actualAt: null, delayMinutes: null }));
    expect(text).toContain('Actual Cancelled');
    expect(text).not.toContain('Delay ');
  });

  it('says "Link not valid" for a 404', async () => {
    const { page, text } = await render(throwError(() => new HttpErrorResponse({ status: 404 })));
    expect(page.querySelector('h1')?.textContent).toBe('Link not valid');
    expect(text).toContain('This link is unknown, expired or was revoked by the student.');
    expect(page.querySelector('dl')).toBeNull();
  });

  it('asks to try again later for a 500 or a network error', async () => {
    let r = await render(throwError(() => new HttpErrorResponse({ status: 500 })));
    expect(r.page.querySelector('[role="alert"]')?.textContent).toContain(
      'Could not check the link, please try again later.',
    );
    expect(r.text).not.toContain('Link not valid');
    TestBed.resetTestingModule();
    r = await render(throwError(() => new HttpErrorResponse({ status: 0 })));
    expect(r.text).toContain('Could not check the link');
  });

  it('shows no student data and no login prompt', async () => {
    const { text } = await render(of({ ...delay, studentName: 'Max Muster', email: 'max@schule.at' } as VerifiedDelay));
    expect(text).not.toContain('Max Muster');
    expect(text).not.toContain('max@schule.at');
    expect(text).not.toContain('Connect WebUntis');
    expect(text).not.toContain('Log in');
  });
});
