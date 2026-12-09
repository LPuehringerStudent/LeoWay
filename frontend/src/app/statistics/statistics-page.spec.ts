import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { StatsReport } from '../core/connection-stats-api';
import { StatisticsPage } from './statistics-page';

it('applies the selected line to the report and download, and lets the user clear it', async () => {
  TestBed.configureTestingModule({
    providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
  });
  const http = TestBed.inject(HttpTestingController);
  const fixture = TestBed.createComponent(StatisticsPage);
  const report: StatsReport = {
    from: '2026-11-10',
    to: '2026-12-07',
    stop: '60501780',
    line: null,
    lines: ['3', '19'],
    lateAfterMinutes: 3,
    stops: [{ id: '60501780', name: 'Limesstraße' }],
    connections: [],
  };
  fixture.detectChanges();
  http.expectOne('/api/stats/connections').flush(report);
  await fixture.whenStable();
  fixture.detectChanges();

  const page = fixture.nativeElement as HTMLElement;
  const line = page.querySelector<HTMLSelectElement>('#stats-line')!;
  const form = page.querySelector('form')!;
  const csv = page.querySelector<HTMLAnchorElement>('a[href*="/csv"]')!;
  const query = 'from=2026-11-10&to=2026-12-07&stop=60501780';

  expect([...line.options].map((option) => option.value)).toEqual(['', '3', '19']);
  line.value = '19';
  expect(csv.getAttribute('href')).toBe(`/api/stats/connections/csv?${query}`);
  form.dispatchEvent(new Event('submit', { cancelable: true }));
  http.expectOne(`/api/stats/connections?${query}&line=19`).flush({ ...report, line: '19' });
  await fixture.whenStable();
  fixture.detectChanges();

  expect(line.value).toBe('19');
  expect(csv.getAttribute('href')).toBe(`/api/stats/connections/csv?${query}&line=19`);
  expect(page.textContent).toContain('No recorded departures match these filters.');

  line.value = '';
  form.dispatchEvent(new Event('submit', { cancelable: true }));
  http.expectOne(`/api/stats/connections?${query}`).flush(report);
  await fixture.whenStable();
  fixture.detectChanges();
  expect(line.value).toBe('');
  expect(csv.getAttribute('href')).toBe(`/api/stats/connections/csv?${query}`);
  http.verify();
});
