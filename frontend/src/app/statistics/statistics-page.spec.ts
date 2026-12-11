import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { ConnectionStats, StatsReport } from '../core/connection-stats-api';
import { StatisticsPage } from './statistics-page';

const API = '/api/stats/connections';
const STOP = '60501780';
const dates = 'from=2026-11-10&to=2026-12-07';
const row: ConnectionStats = {
  line: '41',
  stopId: STOP,
  plannedTime: '07:12',
  summary: {
    recordedRuns: 20,
    measuredRuns: 20,
    lateRuns: 5,
    latePercent: 25,
    averageDelay: 2,
    p90Delay: 5,
    typicalLateDelay: 5,
  },
  weekdays: [],
};
const other = { ...row, line: '19', plannedTime: '07:31' };
const report: StatsReport = {
  from: '2026-11-10',
  to: '2026-12-07',
  stop: null,
  line: null,
  lines: ['19', '41'],
  lateAfterMinutes: 3,
  stops: [{ id: STOP, name: 'Limesstraße' }],
  connections: [row, other],
};

async function open(url: string) {
  TestBed.configureTestingModule({
    providers: [
      provideRouter([{ path: 'statistics', component: StatisticsPage }]),
      provideHttpClient(),
      provideHttpClientTesting(),
    ],
  });
  const harness = await RouterTestingHarness.create(url);
  return {
    harness,
    http: TestBed.inject(HttpTestingController),
    page: harness.routeNativeElement!,
  };
}

it('preselects the stop, line and planned time of the student’s saved connection', async () => {
  const { http, harness, page } = await open('/statistics');
  http.expectOne(API).flush(report);
  http.expectOne('/api/me/routes').flush([{ homeStopId: STOP, schoolStopId: '60500120' }]);
  http
    .expectOne('/api/me/risk')
    .flush({ history: { line: '41', stopId: STOP, plannedTime: '07:12' } });
  await vi.waitFor(() => {
    http.expectOne(`${API}?${dates}&stop=${STOP}&line=41`).flush({
      ...report,
      stop: STOP,
      line: '41',
      connections: [{ ...row, plannedTime: '07:07' }, row],
    });
  });
  harness.detectChanges();
  expect(page.querySelector<HTMLSelectElement>('#stats-stop')?.value).toBe(STOP);
  expect(page.querySelector<HTMLSelectElement>('#stats-line')?.value).toBe('41');
  expect(page.textContent).toContain('Line 41 at 07:12');
  expect(page.textContent).toContain('about 1 in 4 runs, usually by 5 min');
  expect(TestBed.inject(Router).url).toContain(`stop=${STOP}&line=41`);
  http.verify();
});

it('keeps sorting and filters in the URL and sends the same values to CSV', async () => {
  const { http, harness, page } = await open(`/statistics?${dates}&stop=&line=`);
  http.expectOne(`${API}?${dates}`).flush(report);
  harness.detectChanges();
  page.querySelector<HTMLButtonElement>('th button')!.click();
  await vi.waitFor(() => {
    http.expectOne(`${API}?${dates}&sort=line`).flush({ ...report, connections: [other, row] });
  });
  harness.detectChanges();
  expect(page.querySelector('th')?.getAttribute('aria-sort')).toBe('ascending');
  expect(page.querySelector('tbody tr button')?.textContent?.trim()).toBe('19');
  expect(TestBed.inject(Router).url).toContain('sort=line');
  expect(page.querySelector('a[href*="/csv"]')?.getAttribute('href')).toBe(
    `${API}/csv?${dates}&sort=line`,
  );
  const line = page.querySelector<HTMLSelectElement>('#stats-line')!;
  line.value = '41';
  line.dispatchEvent(new Event('change'));
  await vi.waitFor(() => {
    http
      .expectOne(`${API}?${dates}&line=41&sort=line`)
      .flush({ ...report, line: '41', connections: [row] });
  });
  expect(TestBed.inject(Router).url).toContain('line=41');
  http.expectNone('/api/me/risk');
  http.verify();
});

it('explains empty and low-run statistics', async () => {
  const { http, harness, page } = await open('/statistics?line=41');
  const sparse = { ...row.summary, recordedRuns: 3, measuredRuns: 3 };
  http.expectOne(`${API}?line=41`).flush({
    ...report,
    line: '41',
    connections: [
      {
        ...row,
        summary: sparse,
        weekdays: [
          { day: 1, summary: sparse },
          { day: 2, summary: row.summary },
        ],
      },
    ],
  });
  harness.detectChanges();
  expect(page.textContent).toContain('Only 3 recorded runs, too few to tell.');
  expect(
    [...page.querySelectorAll('.weekdays li')]
      .slice(0, 3)
      .map((item) => item.lastElementChild?.textContent?.trim()),
  ).toEqual(['Few runs', '25%', 'No data']);
  await harness.navigateByUrl('/statistics?line=19');
  http.expectOne(`${API}?line=19`).flush({ ...report, line: '19', connections: [] });
  harness.detectChanges();
  expect(page.textContent).toContain('No recorded departures match these filters.');
  http.verify();
});

it.each([400, 503])('keeps filters and the last results editable after HTTP %s', async (status) => {
  const { http, harness, page } = await open(`/statistics?${dates}`);
  http.expectOne(`${API}?${dates}`).flush(report);
  harness.detectChanges();

  const from = page.querySelector<HTMLInputElement>('input[type="date"]')!;
  from.value = '2026-12-09';
  from.dispatchEvent(new Event('change'));
  await vi.waitFor(() => {
    http
      .expectOne(`${API}?from=2026-12-09&to=2026-12-07`)
      .flush(null, { status, statusText: 'Request failed' });
  });
  harness.detectChanges();
  expect(page.querySelector('[role="alert"]')).not.toBeNull();
  expect(page.querySelector('input[type="date"]')).toBe(from);
  expect(page.querySelector('tbody')?.textContent).toContain('41');
  expect(from.value).toBe('2026-12-09');

  from.value = '2026-12-01';
  from.dispatchEvent(new Event('change'));
  await vi.waitFor(() => {
    http.expectOne(`${API}?from=2026-12-01&to=2026-12-07`).flush({ ...report, from: '2026-12-01' });
  });
  harness.detectChanges();
  expect(page.querySelector('[role="alert"]')).toBeNull();
  http.verify();
});

it('shows the 400 message above the earlier rows and selected filters, not the login prompt', async () => {
  const { http, harness, page } = await open(`/statistics?${dates}&line=41`);
  http.expectOne(`${API}?${dates}&line=41`).flush({ ...report, line: '41', connections: [row] });
  harness.detectChanges();
  const line = page.querySelector<HTMLSelectElement>('#stats-line')!;
  expect(line.value).toBe('41');

  const from = page.querySelector<HTMLInputElement>('input[type="date"]')!;
  from.value = '2026-12-09';
  from.dispatchEvent(new Event('change'));
  await vi.waitFor(() => {
    http
      .expectOne(`${API}?from=2026-12-09&to=2026-12-07&line=41`)
      .flush(null, { status: 400, statusText: 'Bad Request' });
  });
  harness.detectChanges();
  expect(page.querySelector('[role="alert"]')?.textContent).toContain(
    'Check the filter values and choose a period of 1 to 366 days.',
  );
  expect(page.querySelector('tbody')?.textContent).toContain('41');
  expect(page.querySelector<HTMLSelectElement>('#stats-line')?.value).toBe('41');
  expect(page.querySelector('input[type="date"]')).toBe(from);
  expect(from.value).toBe('2026-12-09');
  expect(page.textContent).not.toMatch(/log in|sign in/i);
  http.verify();
});
