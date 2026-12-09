import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap } from '@angular/router';
import { Observable, of, throwError } from 'rxjs';
import { VerifiedDelay, VerifyApi } from '../core/verify-api';
import { VerifyPage } from './verify-page';

describe('VerifyPage (#136)', () => {
  const verify = vi.fn();

  async function render(result: Observable<VerifiedDelay>) {
    verify.mockReturnValue(result);
    TestBed.configureTestingModule({
      providers: [
        { provide: VerifyApi, useValue: { verify } },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap({ token: 'tok' }) } } },
      ],
    });
    const fixture = TestBed.createComponent(VerifyPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    return (fixture.nativeElement as HTMLElement).textContent?.replace(/\s+/g, ' ') ?? '';
  }

  afterEach(() => TestBed.resetTestingModule());

  it('shows only the recorded delay', async () => {
    const text = await render(
      of({
        line: '19',
        stopId: '60500120',
        stopName: 'Meixnerkreuzung',
        atSchool: true,
        plannedAt: '2026-12-02T07:52:00+01:00',
        actualAt: '2026-12-02T08:03:00+01:00',
        delayMinutes: 11,
        feed: 'linz-ag',
        source: 'PREDICTION',
        recordedAt: '2026-12-02T07:58:00+01:00',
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
});
