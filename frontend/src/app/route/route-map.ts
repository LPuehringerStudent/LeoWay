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
// No red here: on this page red means late.
const rideColors = ['var(--amber)', 'var(--on-night)'];
const walkColor = 'var(--on-night-muted)';

function loadMapStyles(): Promise<void> {
  if (!mapStyles) {
    mapStyles = new Promise<void>((resolve, reject) => {
      const link = document.createElement('link');
      link.rel = 'stylesheet';
      // Not content-hashed: nginx serves /assets/ with no-cache. Renamed from map.css, which caches still held
      // with a one-year immutable header (#161).
      link.href = new URL('assets/route-map.css', document.baseURI).href;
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
  templateUrl: './route-map.html',
  styleUrl: './route-map.css',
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
      if (!walk && !colors.has(label)) {
        colors.set(label, rideColors[colors.size % rideColors.length]);
      }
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
      if (!route) {
        return;
      }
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
      if (this.ready()) {
        this.draw(home, school, trip);
      }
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
      if (this.destroyed) {
        return;
      }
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
      if (!this.destroyed) {
        this.unavailable.set(true);
      }
    }
  }

  private draw(home: Stop | null, school: Stop | null, trip: ReturnType<typeof this.trip>) {
    const L = this.leaflet;
    if (!L || !this.layer || !this.map) {
      return;
    }
    this.layer.clearLayers();
    const points: Leaflet.LatLngTuple[] = [];
    for (const [stop, label] of [
      [home, 'A'],
      [school, 'B'],
    ] as const) {
      if (typeof stop?.latitude !== 'number' || typeof stop.longitude !== 'number') {
        continue;
      }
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
        if (walk) {
          continue;
        }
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
        color: 'var(--amber)',
        weight: 3,
        dashArray: '5 8',
        className: 'trip-preview',
      }).addTo(this.layer);
    }
    if (points.length) {
      this.map.fitBounds(L.latLngBounds(points), {
        paddingTopLeft: [32, 32],
        paddingBottomRight: [65, 50],
        maxZoom: 15,
        animate: false,
      });
    }
  }
}
