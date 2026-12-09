import {
  afterNextRender,
  Component,
  computed,
  DestroyRef,
  effect,
  ElementRef,
  inject,
  input,
  signal,
  viewChild,
} from '@angular/core';
import type * as Leaflet from 'leaflet';
import { RoutesApi, SavedRoute, TripLeg } from '../core/routes-api';
import { Stop } from '../core/stops-api';

let mapStyles: Promise<void> | undefined;
const rideColors = ['var(--amber)', 'var(--on-night)', 'var(--late-on-night)'];
const walkColor = 'var(--on-night-muted)';

function loadMapStyles(): Promise<void> {
  if (!mapStyles) {
    mapStyles = new Promise<void>((resolve, reject) => {
      const link = document.createElement('link');
      link.rel = 'stylesheet';
      link.href = new URL('assets/map.css', document.baseURI).href;
      link.dataset['leowayMap'] = 'true';
      link.onload = () => resolve();
      link.onerror = () => {
        link.remove();
        mapStyles = undefined;
        reject(new Error('Map stylesheet could not be loaded'));
      };
      document.head.append(link);
    });
  }
  return mapStyles;
}

@Component({
  selector: 'app-route-map',
  template: `
    <div class="map-shell">
      <div class="map-heading">
        <span class="map-mode">{{ trip().length ? 'Trip path' : 'Stop overview' }}</span>
      </div>
      <div
        class="map-canvas"
        #canvas
        role="region"
        aria-label="Interactive route map. Use arrow keys to pan, plus and minus to zoom."
      ></div>
      @if (!trip().length) {
        <div class="map-caption">
          <span class="caption-mark" aria-hidden="true">↗</span>
          <div>
            <strong>{{ home() && school() ? 'Selected stops' : 'Stop map' }}</strong>
            <p>
              {{
                home() && school()
                  ? mapped()
                    ? 'The dashed line connects your stops. It is not the bus route.'
                    : 'Stop positions are not available yet. You can still save this route.'
                  : 'Select your stops to see them on the map.'
              }}
            </p>
          </div>
        </div>
      }
    </div>
    @if (trip().length) {
      <section class="trip-legend" aria-label="Trip steps">
        <h3>Typical weekday trip</h3>
        <ol>
          @for (step of trip(); track $index) {
            <li>
              <span
                class="leg-swatch"
                [class.walk]="step.leg.mode === 'WALK'"
                [style.border-color]="step.color"
                aria-hidden="true"
              ></span>
              <div>
                <strong>{{ step.label }}</strong>
                <span>{{ step.leg.from.name }} → {{ step.leg.to.name }}</span>
              </div>
            </li>
          }
        </ol>
      </section>
    }
    @if (unavailable()) {
      <p class="map-notice" role="status">
        The map is unavailable right now. You can still choose stops and save your route.
      </p>
    }
    <p class="map-help">
      Map tiles from OpenStreetMap. Stop locations from the configured transport data source.
      OpenStreetMap receives your IP address and the requested map area.
    </p>
  `,
  styles: `
    :host {
      display: block;
      min-width: 0;
    }
    .map-shell {
      position: relative;
      overflow: hidden;
      border-radius: 1rem;
      border: 1px solid var(--line);
      background: #e7ede8;
    }
    .map-canvas {
      width: 100%;
      height: 31rem;
      z-index: 0;
    }
    .map-heading {
      position: absolute;
      z-index: 400;
      top: 1rem;
      left: 1rem;
      right: 1rem;
      display: flex;
      justify-content: flex-start;
      align-items: center;
      gap: 0.5rem;
      pointer-events: none;
    }
    .map-mode {
      background: #ffffffed;
      box-shadow: 0 2px 8px #102b4710;
      border: 1px solid #d3d9e1;
      border-radius: 0.4rem;
      padding: 0.45rem 0.65rem;
      color: var(--text);
    }
    .map-mode {
      font-size: 0.7rem;
    }
    .map-caption {
      display: flex;
      gap: 0.8rem;
      position: absolute;
      z-index: 400;
      left: 1rem;
      right: 1rem;
      bottom: 2rem;
      padding: 1rem;
      background: #0e2a47f5;
      color: var(--on-night);
      border-radius: 0.7rem;
      box-shadow: 0 4px 18px #102b4720;
      pointer-events: none;
    }
    .caption-mark {
      display: grid;
      place-items: center;
      width: 2rem;
      height: 2rem;
      flex: none;
      background: var(--amber);
      color: var(--night);
      border-radius: 0.45rem;
      font-size: 1.3rem;
    }
    .map-caption strong {
      font-family: var(--display);
      font-size: 1rem;
    }
    .map-caption p {
      font-size: 0.7rem;
      color: var(--on-night-muted);
      margin-top: 0.25rem;
    }
    .map-help {
      color: var(--muted);
      font-size: 0.65rem;
      padding: 0.6rem 0.2rem 0;
    }
    .map-notice {
      margin-top: 0.5rem;
      color: #704800;
      background: #fff1cf;
      padding: 0.7rem;
      border-radius: 0.4rem;
      font-size: 0.8rem;
    }
    .trip-legend {
      padding: 0.8rem 0.2rem 0;
    }
    .trip-legend h3 {
      margin: 0;
      font-size: 1rem;
    }
    .trip-legend ol {
      display: grid;
      gap: 0.45rem;
      margin: 0.5rem 0 0;
      padding: 0;
      list-style: none;
    }
    .trip-legend li {
      display: flex;
      align-items: flex-start;
      gap: 0.6rem;
    }
    .trip-legend li div {
      display: grid;
      overflow-wrap: anywhere;
    }
    .trip-legend li div span {
      color: var(--muted);
      font-size: 0.8rem;
    }
    .leg-swatch {
      flex: 0 0 1.5rem;
      border-top: 4px solid;
      margin-top: 0.55rem;
    }
    .leg-swatch.walk {
      border-top-style: dotted;
    }
    @media (max-width: 700px) {
      .map-canvas {
        height: 23rem;
      }
      .map-caption {
        padding: 0.8rem;
        left: 0.75rem;
        right: 0.75rem;
      }
      .map-caption strong {
        font-size: 0.9rem;
      }
    }
  `,
})
export class RouteMap {
  readonly home = input<Stop | null>(null);
  readonly school = input<Stop | null>(null);
  readonly route = input<SavedRoute | null>(null);
  private readonly routesApi = inject(RoutesApi);
  private readonly canvas = viewChild.required<ElementRef<HTMLElement>>('canvas');
  private readonly destroyRef = inject(DestroyRef);
  protected readonly unavailable = signal(false);
  private readonly ready = signal(false);
  private readonly legs = signal<TripLeg[]>([]);
  protected readonly trip = computed(() => {
    const colors = new Map<string, string>();
    return this.legs().map((leg) => {
      const walk = leg.mode === 'WALK';
      const mode = leg.mode.toLowerCase().replaceAll('_', ' ');
      const label = walk ? 'Walk' : `${mode[0].toUpperCase()}${mode.slice(1)} ${leg.line}`;
      if (!walk && !colors.has(label))
        colors.set(label, rideColors[colors.size % rideColors.length]);
      return { leg, label, color: walk ? walkColor : colors.get(label)! };
    });
  });
  protected readonly mapped = computed(() =>
    [this.home(), this.school()].every(
      (stop) => typeof stop?.latitude === 'number' && typeof stop.longitude === 'number',
    ),
  );
  private map: Leaflet.Map | undefined;
  private layer: Leaflet.LayerGroup | undefined;
  private leaflet: typeof Leaflet | undefined;
  private destroyed = false;

  constructor() {
    effect((onCleanup) => {
      const route = this.route();
      this.legs.set([]);
      if (!route) return;
      const request = this.routesApi.tripShape(route.id).subscribe({
        next: ({ legs }) => this.legs.set(legs.every((leg) => leg.points.length >= 2) ? legs : []),
        error: () => this.legs.set([]),
      });
      onCleanup(() => request.unsubscribe());
    });
    effect(() => {
      const home = this.home();
      const school = this.school();
      const trip = this.trip();
      if (this.ready()) this.draw(home, school, trip);
    });
    afterNextRender(() => void this.mount());
    this.destroyRef.onDestroy(() => {
      this.destroyed = true;
      this.map?.remove();
    });
  }

  private async mount() {
    try {
      const [module] = await Promise.all([import('leaflet'), loadMapStyles()]);
      // Angular's production build wraps Leaflet's CommonJS export in `default`.
      const L = (module as typeof Leaflet & { default?: typeof Leaflet }).default ?? module;
      if (this.destroyed) return;
      this.leaflet = L;
      this.map = L.map(this.canvas().nativeElement, {
        scrollWheelZoom: false,
        zoomControl: false,
      }).setView([48.27, 14.28], 13);
      L.control.zoom({ position: 'topright' }).addTo(this.map);
      L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
        className: 'route-basemap',
        maxZoom: 19,
        attribution:
          '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors',
      })
        .on('tileerror', () => this.unavailable.set(true))
        .addTo(this.map);
      this.layer = L.layerGroup().addTo(this.map);
      // Resizing must preserve a user's manual pan/zoom; only stop changes should fit the bounds.
      const observer = new ResizeObserver(() => this.map?.invalidateSize({ pan: false }));
      observer.observe(this.canvas().nativeElement);
      this.destroyRef.onDestroy(() => observer.disconnect());
      this.ready.set(true);
    } catch {
      if (!this.destroyed) this.unavailable.set(true);
    }
  }

  private draw(home: Stop | null, school: Stop | null, trip: ReturnType<typeof this.trip>) {
    const L = this.leaflet;
    if (!L || !this.layer || !this.map) return;
    this.layer.clearLayers();
    const points: Leaflet.LatLngTuple[] = [];
    for (const [stop, label] of [
      [home, 'A'],
      [school, 'B'],
    ] as const) {
      if (typeof stop?.latitude !== 'number' || typeof stop.longitude !== 'number') continue;
      const point: Leaflet.LatLngTuple = [stop.latitude, stop.longitude];
      points.push(point);
      const text = document.createElement('span');
      text.textContent = `${label}: ${stop.name}`;
      L.marker(point, {
        title: `${label}: ${stop.name}`,
        alt: stop.name,
        icon: L.divIcon({
          className: `commute-pin commute-pin--${label.toLowerCase()}`,
          html: `<span><b>${label}</b></span>`,
          iconSize: [30, 30],
          iconAnchor: [15, 15],
        }),
      })
        .bindPopup(text)
        .addTo(this.layer);
    }
    if (trip.length) {
      let riding = false;
      for (const { leg, color, label } of trip) {
        const walk = leg.mode === 'WALK';
        L.polyline(leg.points, {
          color,
          weight: 5,
          dashArray: walk ? '1 8' : undefined,
          className: walk ? 'trip-walk' : 'trip-ride',
        }).addTo(this.layer);
        points.push(...leg.points);
        if (walk) continue;
        if (riding) {
          const text = document.createElement('span');
          text.textContent = `Change at ${leg.from.name} for ${label}`;
          L.circleMarker([leg.from.latitude, leg.from.longitude], {
            color,
            radius: 7,
            weight: 3,
            fillColor: 'var(--night)',
            fillOpacity: 1,
          })
            .bindTooltip(text)
            .addTo(this.layer);
        }
        riding = true;
      }
    } else if (points.length === 2) {
      L.polyline(points, {
        color: 'var(--amber)', weight: 3, dashArray: '5 8', className: 'trip-preview',
      }).addTo(this.layer);
    }
    if (points.length)
      this.map.fitBounds(L.latLngBounds(points), {
        paddingTopLeft: [55, 85],
        paddingBottomRight: [55, 130],
        maxZoom: 15,
        animate: false,
      });
  }
}
