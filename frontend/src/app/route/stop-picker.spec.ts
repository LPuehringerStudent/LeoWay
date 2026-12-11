import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { of, Subject, throwError } from 'rxjs';
import { NearbyStop, Place, Stop, StopsApi } from '../core/stops-api';
import { StopPicker } from './stop-picker';

describe('StopPicker', () => {
  const search = vi.fn();
  const searchPlaces = vi.fn();
  const nearbyStops = vi.fn();
  beforeEach(() => {
    searchPlaces.mockReset();
    nearbyStops.mockReset();
    vi.useFakeTimers();
    search.mockReset().mockReturnValue(of([{ id: '1', name: 'Auwiesen' }]));
    TestBed.configureTestingModule({
      providers: [{ provide: StopsApi, useValue: { search, searchPlaces, nearbyStops } }],
    });
  });
  afterEach(() => {
    TestBed.resetTestingModule();
    vi.useRealTimers();
  });

  function render(addresses = false) {
    const fixture = TestBed.createComponent(StopPicker);
    fixture.componentRef.setInput('fieldId', 'home');
    fixture.componentRef.setInput('label', 'Home stop');
    fixture.componentRef.setInput('addresses', addresses);
    const selected = vi.fn();
    const walk = vi.fn();
    fixture.componentInstance.selectedChange.subscribe(selected);
    fixture.componentInstance.walkSuggested.subscribe(walk);
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    const input = page.querySelector('input')!;
    const type = (value: string) => {
      input.value = value;
      input.dispatchEvent(new Event('input'));
      fixture.detectChanges();
    };
    return { fixture, page, input, type, selected, walk };
  }

  it('debounces stop search and supports selection entirely by keyboard', async () => {
    const { fixture, input, type, selected } = render();
    type('Au');
    await vi.advanceTimersByTimeAsync(200);
    type('Auw');
    await vi.advanceTimersByTimeAsync(349);
    expect(search).not.toHaveBeenCalled();
    await vi.advanceTimersByTimeAsync(1);
    fixture.detectChanges();
    expect(search).toHaveBeenCalledExactlyOnceWith('Auw');
    input.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowDown' }));
    input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', cancelable: true }));
    fixture.detectChanges();
    expect(selected).toHaveBeenLastCalledWith({ id: '1', name: 'Auwiesen' });
    expect(input.value).toBe('Auwiesen');
    expect(input.getAttribute('aria-expanded')).toBe('false');
  });

  it('ignores a late result for an older query', async () => {
    const old = new Subject<Stop[]>();
    search.mockReturnValueOnce(old);
    const { fixture, page, type } = render();
    type('Old');
    await vi.advanceTimersByTimeAsync(350);
    type('New');
    old.next([{ id: 'old', name: 'Old result' }]);
    await vi.advanceTimersByTimeAsync(350);
    fixture.detectChanges();
    expect(page.textContent).not.toContain('Old result');
  });

  it('explains unavailable search and no results', async () => {
    search
      .mockReturnValueOnce(throwError(() => new HttpErrorResponse({ status: 503 })))
      .mockReturnValueOnce(of([]));
    const { fixture, page, type } = render();
    type('Stop');
    await vi.advanceTimersByTimeAsync(350);
    fixture.detectChanges();
    expect(page.textContent).toContain('Stop search unavailable');
    type('Unknown');
    await vi.advanceTimersByTimeAsync(350);
    fixture.detectChanges();
    expect(page.textContent).toContain('No stops found');
  });

  it('lists stops before addresses and leads from an address to the stops near it (#126, #127)', async () => {
    const places: Place[] = [
      {
        kind: 'STOP',
        id: 'at:44:41084:0:0',
        name: 'Leonding Limesstraße',
        latitude: 48.27,
        longitude: 14.26,
      },
      {
        kind: 'ADDRESS',
        id: null,
        name: 'Limesstraße 12-14, Leonding',
        latitude: 48.2687,
        longitude: 14.2511,
      },
    ];
    const near: NearbyStop[] = [
      {
        id: 'at:44:40239:0:1',
        name: 'Leonding Reith',
        latitude: 48.266,
        longitude: 14.2457,
        walkMinutes: 10,
      },
      {
        id: 'at:44:41084:0:0',
        name: 'Leonding Limesstraße',
        latitude: 48.2657,
        longitude: 14.2573,
        walkMinutes: 13,
      },
    ];
    searchPlaces.mockReturnValue(of(places));
    nearbyStops.mockReturnValue(of(near));
    const { fixture, page, input, type, selected, walk } = render(true);
    expect(input.placeholder).toContain('street');
    type('Limesstraße 12');
    await vi.advanceTimersByTimeAsync(350);
    fixture.detectChanges();
    expect(search).not.toHaveBeenCalled();
    const rows = [...page.querySelectorAll('li')].map((li) =>
      li.textContent?.replace(/\s+/g, ' ').trim(),
    );
    expect(rows[0]).toContain('Leonding Limesstraße');
    expect(rows[0]).toContain('Stop');
    expect(rows[1]).toContain('Limesstraße 12-14, Leonding');
    expect(rows[1]).toContain('Address');
    input.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowDown' }));
    input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', cancelable: true }));
    fixture.detectChanges();
    expect(nearbyStops).toHaveBeenCalledExactlyOnceWith(48.2687, 14.2511);
    expect(selected).not.toHaveBeenCalledWith(
      expect.objectContaining({ name: 'Limesstraße 12-14, Leonding' }),
    );
    expect(page.querySelector('ul')?.getAttribute('aria-label')).toBe(
      'Stops near Limesstraße 12-14, Leonding',
    );
    expect(page.textContent).toContain('10 min walk');
    expect(page.textContent).toContain('The address is not saved');
    input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', cancelable: true }));
    fixture.detectChanges();
    expect(selected).toHaveBeenLastCalledWith({
      id: 'at:44:40239:0:1',
      name: 'Leonding Reith',
      latitude: 48.266,
      longitude: 14.2457,
    });
    expect(walk).toHaveBeenCalledExactlyOnceWith(10);
    expect(input.value).toBe('Leonding Reith');
    expect(page.textContent).not.toContain('Limesstraße 12-14');
  });

  it('explains when no stop is near the address', async () => {
    searchPlaces.mockReturnValue(
      of([{ kind: 'ADDRESS', id: null, name: 'Far away 1', latitude: 48, longitude: 14 }]),
    );
    nearbyStops.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 503 })));
    const { fixture, page, input, type } = render(true);
    type('Far away');
    await vi.advanceTimersByTimeAsync(350);
    fixture.detectChanges();
    input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', cancelable: true }));
    fixture.detectChanges();
    expect(page.textContent).toContain('Stops near this address are unavailable');
  });
});
