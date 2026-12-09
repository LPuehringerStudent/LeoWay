import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Session } from '../core/session';
import { HomeDataService } from './home-data';

describe('HomeDataService', () => {
  it('asks the user to reconnect when student endpoints return 403', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const result = TestBed.inject(HomeDataService).load();
    http.expectOne('/api/session').flush({ username: 'student', admin: false });
    await vi.waitFor(() => {
      http.expectOne('/api/me/webuntis').flush(null, { status: 403, statusText: 'Forbidden' });
      http.expectOne('/api/me/routes').flush(null, { status: 403, statusText: 'Forbidden' });
      http.expectOne('/api/me/leave-by').flush(null, { status: 403, statusText: 'Forbidden' });
      http.expectOne('/api/me/way-home').flush(null, { status: 403, statusText: 'Forbidden' });
      http.expectOne('/api/me/risk').flush(null, { status: 403, statusText: 'Forbidden' });
    });
    expect(await result).toEqual({
      kind: 'student',
      username: 'student',
      webUntis: null,
      routes: null,
      leaveBy: null,
      wayHome: null,
      risk: null,
      loadedAt: expect.any(Date),
      reconnectRequired: true,
    });
    http.verify();
  });

  it('loads own timetable, routes and leave-by time for an admin', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const result = TestBed.inject(HomeDataService).load();
    http.expectOne('/api/session').flush({ username: 'test.admin', admin: true });
    await vi.waitFor(() => {
      http.expectOne('/api/me/webuntis').flush({ connected: true });
      http.expectOne('/api/me/routes').flush([]);
      http.expectOne('/api/me/leave-by').flush(null, { status: 404, statusText: 'Not Found' });
      http.expectOne('/api/me/way-home').flush(null, { status: 404, statusText: 'Not Found' });
      http.expectOne('/api/me/risk').flush(null, { status: 404, statusText: 'Not Found' });
    });
    expect(await result).toEqual({
      kind: 'student',
      username: 'test.admin',
      webUntis: { connected: true },
      routes: [],
      leaveBy: null,
      wayHome: null,
      risk: null,
      loadedAt: expect.any(Date),
    });
    expect(TestBed.inject(Session).me()?.admin).toBe(true);
    http.verify();
  });

  it('loads the leave-by time and keeps the rest if it fails', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const result = TestBed.inject(HomeDataService).load();
    http.expectOne('/api/session').flush({ username: 'max.muster', admin: false });
    await new Promise((r) => setTimeout(r));
    http.expectOne('/api/me/webuntis').flush({ connected: false });
    http.expectOne('/api/me/routes').flush([]);
    http
      .expectOne('/api/me/leave-by')
      .flush(null, { status: 503, statusText: 'Service Unavailable' });
    http.expectOne('/api/me/way-home').flush({
      status: 'TOO_EARLY',
      routeId: 1,
      date: '2026-12-09',
      lastLessonEnd: '2026-12-09T15:25:00+01:00',
      plannedEnd: '2026-12-09T15:25:00+01:00',
      endsEarly: false,
      connections: [],
    });
    http.expectOne('/api/me/risk').flush({ status: 'NO_LESSON', routeId: 1 });

    const data = await result;
    expect(data.kind === 'student' && data.leaveBy).toBeNull();
    expect(data.kind === 'student' && data.routes).toEqual([]);
    expect(data.kind === 'student' && data.wayHome?.status).toBe('TOO_EARLY');
    expect(data.kind === 'student' && data.risk?.status).toBe('NO_LESSON');
    http.verify();
  });
});
