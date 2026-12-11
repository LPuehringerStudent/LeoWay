import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap } from '@angular/router';
import { Observable, of, throwError } from 'rxjs';
import { VerifiedDelay, VerifyApi } from '../core/verify-api';
import { VerifyPage } from './verify-page';

describe('VerifyPage (#136)', () => {
  const verify = vi.fn();
  let page: HTMLElement;
  const base: VerifiedDelay = {
    basis: 'DELAY',
    line: '19',
    stopId: '60500120',
    stopName: 'Meixnerkreuzung',
    atSchool: true,
    plannedAt: '2026-12-02T07:52:00+01:00',
    actualAt: null,
    delayMinutes: null,
    cancelled: false,
    feed: 'linz-ag',
    source: 'PREDICTION',
    recordedAt: '2026-12-02T07:50:00+01:00',
    history: null,
  };

  async function render(result: Observable<VerifiedDelay>) {
    verify.mockReturnValue(result);
    TestBed.configureTestingModule({
      providers: [
        { provide: VerifyApi, useValue: { verify } },
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { paramMap: convertToParamMap({ token: 'tok' }) } },
        },
      ],
    });
    const fixture = TestBed.createComponent(VerifyPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    page = fixture.nativeElement as HTMLElement;
    return page.textContent?.replace(/\s+/g, ' ') ?? '';
  }

  afterEach(() => TestBed.resetTestingModule());

  it('shows only the recorded delay', async () => {
    const text = await render(
      of({
        basis: 'DELAY',
        line: '19',
        stopId: '60500120',
        stopName: 'Meixnerkreuzung',
        atSchool: true,
        plannedAt: '2026-12-02T07:52:00+01:00',
        actualAt: '2026-12-02T08:03:00+01:00',
        delayMinutes: 11,
        cancelled: false,
        feed: 'linz-ag',
        source: 'PREDICTION',
        recordedAt: '2026-12-02T07:58:00+01:00',
        history: null,
      }),
    );
    expect(verify).toHaveBeenCalledWith('tok');
    expect(text).toContain('Wednesday, 2 December 2026');
    expect(text).toContain('Line19');
    expect(text).toContain('StopMeixnerkreuzung (arrival near the school)');
    expect(text).toContain('Planned07:52');
    expect(text).toContain('Expected with delay08:03');
    expect(text).toContain('Delay11 min');
    expect(text).toContain('Linz AG real-time data');
    expect(text).toContain('Recorded at07:58');
  });

  it('says "Link not valid" for unknown, expired or revoked links', async () => {
    const text = await render(throwError(() => new HttpErrorResponse({ status: 404 })));
    expect(text).toContain('Link not valid');
  });

  it('shows a cancellation', async () => {
    const text = await render(of({ ...base, basis: 'CANCELLED', cancelled: true }));
    expect(text).toContain('Recorded cancellation');
    expect(text).toContain('StatusCancelled');
    expect(text).not.toContain('Expected with delay');
  });

  it("shows a departure's track record", async () => {
    const text = await render(
      of({
        ...base,
        basis: 'TRACK_RECORD',
        delayMinutes: 2,
        actualAt: '2026-12-02T07:54:00+01:00',
        history: {
          from: '2026-10-09',
          to: '2026-12-07',
          measuredRuns: 14,
          lateRuns: 7,
          latePercent: 50,
          lateAfterMinutes: 3,
        },
      }),
    );
    expect(text).toContain('Departure that is often late');
    expect(text).toContain('Delay that morning');
    expect(text).toContain(
      'From 9 October 2026 to 7 December 2026 LeoWay recorded line 19 at 07:52 14 times. It was more than 3 min late 7 times (50 %).',
    );
  });

  it('says "no live data" for a delay without a reading', async () => {
    const text = await render(of({ ...base, basis: 'DELAY', delayMinutes: null, actualAt: null }));
    expect(text).toContain('Delay no live data');
    expect(text).not.toContain('Expected with delay');
  });

  it('prints the page', async () => {
    const print = vi.spyOn(window, 'print').mockImplementation(() => undefined);
    await render(of(base));
    const button = [...page.querySelectorAll('button')].find((b) =>
      b.textContent?.includes('Print'),
    );
    button!.click();
    expect(print).toHaveBeenCalled();
    expect(button!.closest('.no-print')).not.toBeNull();
  });
});
