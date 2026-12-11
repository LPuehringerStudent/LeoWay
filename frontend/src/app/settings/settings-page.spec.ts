import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { Session } from '../core/session';
import { SettingsPage } from './settings-page';

describe('SettingsPage', () => {
  it('only deletes after confirmation and returns to Home signed out', async () => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    const fixture = TestBed.createComponent(SettingsPage);
    fixture.detectChanges();
    http.expectOne('/api/session').flush({ username: 'student', admin: false });
    await vi.waitFor(() => {
      http.expectOne('/api/me/webuntis').flush({
        connected: false,
        syncedAt: '2026-12-09T05:30:00Z',
      });
    });
    await vi.waitFor(() => {
      fixture.detectChanges();
      http.expectOne('/api/me/alerts').flush([]);
    });
    fixture.detectChanges();

    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelector('#webhook')).not.toBeNull();
    expect(page.querySelector('#email')).not.toBeNull();
    expect(page.textContent).toContain('Last timetable sync');
    const dialog = page.querySelector('dialog')!;
    const description = page.querySelector('#' + dialog.getAttribute('aria-describedby'))!;
    expect(description.textContent).toContain('lateness entries, appeals and warnings');
    expect(description.textContent).toContain('Recorded public transport delays stay.');
    // The test DOM does not implement native modal behavior.
    dialog.showModal = () => {
      dialog.open = true;
    };
    dialog.close = () => {
      dialog.open = false;
    };
    page.querySelector<HTMLButtonElement>('.delete-card button')!.click();
    expect(dialog.open).toBe(true);
    http.expectNone('/api/me');
    expect(dialog.dispatchEvent(new Event('cancel', { cancelable: true }))).toBe(true);
    dialog.querySelector<HTMLButtonElement>('button[type="button"]')!.click();
    const deletion = http.expectOne({ method: 'DELETE', url: '/api/me' });
    expect(dialog.dispatchEvent(new Event('cancel', { cancelable: true }))).toBe(false);
    deletion.flush(null, { status: 204, statusText: 'No Content' });
    await vi.waitFor(() => http.expectOne('/api/session/logout').flush(null));
    await vi.waitFor(() => expect(navigate).toHaveBeenCalledWith('/', { replaceUrl: true }));
    expect(TestBed.inject(Session).me()).toBeNull();
    http.verify();
  });
});
