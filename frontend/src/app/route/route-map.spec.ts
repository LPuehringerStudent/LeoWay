import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { RouteMap } from './route-map';

const home = { id: 'hbf', name: 'Hauptbahnhof', latitude: 48.29, longitude: 14.29 };
const change = { name: 'Meixnerkreuzung', latitude: 48.26, longitude: 14.25 };
const school = { id: 'school', name: 'Limesstraße', latitude: 48.27, longitude: 14.26 };

describe('RouteMap', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
  });

  afterEach(() => TestBed.inject(HttpTestingController).verify());

  function setup() {
    const fixture = TestBed.createComponent(RouteMap);
    fixture.componentRef.setInput('home', home);
    fixture.componentRef.setInput('school', school);
    fixture.componentRef.setInput('route', { id: 8, homeStopId: home.id, schoolStopId: school.id });
    fixture.detectChanges();
    return {
      fixture,
      request: TestBed.inject(HttpTestingController).expectOne('/api/me/routes/8/trip-shape'),
    };
  }

  it('lists the rides, walk and transfer stop for a saved route', () => {
    const { fixture, request } = setup();
    request.flush({
      legs: [
        {
          mode: 'TRAM',
          line: '3',
          from: home,
          to: change,
          points: [
            [48.29, 14.29],
            [48.26, 14.25],
          ],
        },
        {
          mode: 'WALK',
          line: '',
          from: change,
          to: change,
          points: [
            [48.26, 14.25],
            [48.261, 14.251],
          ],
        },
        {
          mode: 'BUS',
          line: '19',
          from: change,
          to: school,
          points: [
            [48.261, 14.251],
            [48.27, 14.26],
          ],
        },
      ],
    });
    fixture.detectChanges();
    const text = fixture.nativeElement.querySelector('.trip-legend').textContent;
    expect(fixture.nativeElement.querySelector('.map-mode').textContent).toContain('Trip path');
    expect(text).toContain('Tram 3');
    expect(text).toContain('Walk');
    expect(text).toContain('Bus 19');
    expect(text).toContain('Meixnerkreuzung');
    expect(fixture.nativeElement.querySelector('.map-caption')).toBeNull();
  });

  it.each([200, 503])(
    'shows the dashed overview note when the path is unavailable (%s)',
    (status) => {
      const { fixture, request } = setup();
      request.flush({ legs: [] }, { status, statusText: status === 200 ? 'OK' : 'Unavailable' });
      fixture.detectChanges();
      expect(fixture.nativeElement.textContent).toContain('The dashed line connects your stops');
      expect(fixture.nativeElement.querySelector('.map-caption dl').textContent).toContain(
        home.name,
      );
      expect(fixture.nativeElement.querySelector('.map-caption dl').textContent).toContain(
        school.name,
      );
      expect(fixture.nativeElement.querySelector('.trip-legend')).toBeNull();
    },
  );

  it('clears the old request when editing the selected route', () => {
    const { fixture, request } = setup();
    fixture.componentRef.setInput('route', null);
    fixture.detectChanges();
    expect(request.cancelled).toBe(true);
    expect(fixture.nativeElement.textContent).toContain('Stop overview');
  });

  it('shows which stop still needs to be selected', () => {
    const fixture = TestBed.createComponent(RouteMap);
    fixture.componentRef.setInput('home', home);
    fixture.detectChanges();
    const stops = fixture.nativeElement.querySelector('.map-caption dl');
    expect(stops.textContent).toContain(home.name);
    expect(stops.textContent).toContain('School stop');
    expect(stops.textContent).toContain('Choose a stop');
  });
});
