import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  effect,
  ElementRef,
  inject,
  input,
  output,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import type { FeatureCollection } from 'geojson';
import {
  GeoJSONSource,
  Map as MapLibre,
  NavigationControl,
  Popup,
  setWorkerUrl,
} from 'maplibre-gl';
import type { StyleSpecification } from 'maplibre-gl';
import { Area, areaOf, WORLD } from '../../core/api/area';
import { Chokepoint, Port, Signal, TrackFeature } from '../../core/api/models';
import { LiveVessel } from '../../core/api/vessel-store';
import { ConfigService } from '../../core/config/app-config';
import { ThemeService } from '../../core/theme/theme-service';
import { SIGNAL_TYPES } from '../../shared/signals';
import { EmptyState } from '../../shared/ui/empty-state';
import { bundledStyle, loadOnlineStyle, recolor } from './basemap';
import { distanceIcon, ICON_OPTIONS, SHIP } from './icons';
import {
  overlayLayers,
  placeFeatures,
  signalFeatures,
  SourceId,
  SOURCES,
  trackFeatures,
  VESSEL_LAYERS,
  vesselFeatures,
} from './map-layers';
import { Viewport } from './regions';

// The build does not bundle the worker, so angular.json copies it to the assets
setWorkerUrl(new URL('/assets/maplibre-gl-worker.mjs', document.baseURI).href);

const MIN_REDRAW_MS = 1000;
/** The bar, the dock and the credits float over the map. */
const EDGES = { top: 96, bottom: 120, left: 24, right: 24 };

/** The only class that talks to MapLibre. */
@Component({
  selector: 'app-map-view',
  imports: [EmptyState],
  // The stylesheet is an asset too: only this page needs it
  template: `
    <link rel="stylesheet" href="/assets/maplibre-gl.css" />
    <div #container class="map"></div>
    @if (unsupported()) {
      <app-empty-state class="unsupported" title="The map cannot be shown">
        This browser has no WebGL 2. All ships are also on the Fleet page.
      </app-empty-state>
    }
  `,
  styles: `
    :host,
    .map {
      display: block;
      height: 100%;
    }
    /* MapLibre creates its parts outside this component */
    :host ::ng-deep {
      .maplibregl-popup-content {
        background: var(--raised);
        border: 1px solid var(--border);
        border-radius: var(--radius-control);
        color: var(--text);
        font: var(--font-small);
        padding: 12px 32px 12px 12px;
      }
      .maplibregl-popup-tip {
        display: none;
      }
      .maplibregl-popup-close-button {
        color: var(--text);
        font-size: 18px;
        height: 28px;
        width: 28px;
      }
      .maplibregl-ctrl-bottom-left {
        bottom: calc(var(--credits-height, 20px) + 8px);
        z-index: 3;
      }
      .maplibregl-ctrl-group {
        background: var(--glass);
        border: 1px solid var(--border);
        border-radius: var(--radius-control);
        box-shadow: var(--shadow);
      }
      .maplibregl-ctrl-group button + button {
        border-color: var(--border);
      }
    }
    @media (max-width: 767px) {
      :host ::ng-deep .maplibregl-ctrl-bottom-left {
        bottom: calc(var(--credits-height, 28px) + 72px);
      }
    }
    :host-context([data-theme='dark']) ::ng-deep .maplibregl-ctrl-icon {
      filter: invert(1);
    }
    .unsupported {
      inset: 30% 0 auto;
      position: absolute;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MapView {
  readonly vessels = input.required<LiveVessel[]>();
  readonly ports = input<Port[]>([]);
  readonly chokepoints = input<Chokepoint[]>([]);
  readonly signals = input<Signal[]>([]);
  readonly track = input<TrackFeature>();
  readonly selected = input<LiveVessel>();
  readonly viewport = input<Viewport>();
  /** How far from the middle a place is shown, when a panel covers a part of the map. */
  readonly offset = input<[number, number]>([0, 0]);
  /** Becomes true once the online map may be tried. */
  readonly allowOnline = input(false);

  readonly vesselClick = output<number>();
  readonly onlineChange = output<boolean>();
  /** What the map shows after every move. The whole world when there is no map. */
  readonly viewChange = output<Area>();

  protected readonly unsupported = signal(false);

  private readonly config = inject(ConfigService).config;
  private readonly colors = inject(ThemeService).mapColors;
  private readonly onlineStyle = signal<StyleSpecification | undefined>(undefined);
  private readonly style = computed(() => {
    const online = this.onlineStyle();
    return online ? recolor(online, this.colors()) : bundledStyle(this.colors());
  });
  private shownStyle?: StyleSpecification;
  private readonly container = viewChild.required<ElementRef<HTMLElement>>('container');
  private readonly map = signal<MapLibre | undefined>(undefined);
  private redrawTimer?: ReturnType<typeof setTimeout>;
  private lastRedraw = 0;
  private destroyed = false;

  constructor() {
    afterNextRender(() => this.createMap());
    inject(DestroyRef).onDestroy(() => {
      this.destroyed = true;
      clearTimeout(this.redrawTimer);
      this.map()?.remove();
    });

    effect(() => {
      this.vessels();
      this.redrawVessels();
    });
    effect(() => this.setData('ports', placeFeatures(this.ports())));
    effect(() => this.setData('chokepoints', placeFeatures(this.chokepoints())));
    effect(() => this.setData('signals', signalFeatures(this.signals())));
    effect(() => this.setData('track', trackFeatures(this.track(), this.selected())));
    effect(() => {
      const mmsi = this.selected()?.mmsi ?? -1;
      const map = this.map();
      if (map?.getLayer('selected')) map.setFilter('selected', ['==', ['get', 'mmsi'], mmsi]);
    });
    effect(() => {
      const viewport = this.viewport();
      const map = this.map();
      if (!map || !viewport) return;
      if ('bounds' in viewport) map.fitBounds(viewport.bounds, { padding: EDGES });
      else map.flyTo({ ...viewport, offset: untracked(this.offset) });
    });
    effect(() => {
      const map = this.map();
      const style = this.style();
      if (map && style !== this.shownStyle) {
        this.shownStyle = style;
        map.setStyle(style, { diff: false });
      }
    });
    effect(() => {
      if (this.map() && this.allowOnline()) void this.useOnlineMap();
    });
  }

  private createMap(): void {
    if (!document.createElement('canvas').getContext('webgl2')) {
      this.unsupported.set(true);
      this.viewChange.emit(WORLD);
      return;
    }
    // Starts with the bundled map, so there is always something to see
    this.shownStyle = this.style();
    const map = new MapLibre({
      container: this.container().nativeElement,
      style: this.shownStyle,
      center: [60, 25],
      zoom: 2,
      // The page shows the credits itself, because they depend on the data
      attributionControl: false,
      dragRotate: false,
      pitchWithRotate: false,
    });
    map.touchZoomRotate.disableRotation();
    map.addControl(new NavigationControl({ showCompass: false }), 'bottom-left');
    // Fires for every style, and a new style starts without our layers
    map.on('style.load', () => this.addOverlay(map));
    map.on('error', (event) => console.warn('Map:', event.error));
    map.on('moveend', () => {
      const b = map.getBounds();
      this.viewChange.emit(areaOf(b.getWest(), b.getSouth(), b.getEast(), b.getNorth()));
    });
    map.on('click', VESSEL_LAYERS, (event) => {
      const mmsi: unknown = event.features?.[0]?.properties['mmsi'];
      if (typeof mmsi === 'number') this.vesselClick.emit(mmsi);
    });
    map.on('click', 'signals', (event) => {
      if (map.queryRenderedFeatures(event.point, { layers: VESSEL_LAYERS }).length > 0) return;
      // The most severe is on top. setText, never setHTML: other people wrote the titles
      const text: unknown = event.features?.[0]?.properties['text'];
      if (typeof text === 'string') new Popup().setLngLat(event.lngLat).setText(text).addTo(map);
    });
    for (const layer of [...VESSEL_LAYERS, 'signals']) {
      map.on('mouseenter', layer, () => (map.getCanvas().style.cursor = 'pointer'));
      map.on('mouseleave', layer, () => (map.getCanvas().style.cursor = ''));
    }
    this.map.set(map);
  }

  private async useOnlineMap(): Promise<void> {
    const style = await loadOnlineStyle(this.config());
    if (this.destroyed) return;
    if (style) this.onlineStyle.set(style);
    this.onlineChange.emit(style !== null);
  }

  private addOverlay(map: MapLibre): void {
    const data: Record<SourceId, FeatureCollection> = {
      vessels: vesselFeatures(this.vessels()),
      ports: placeFeatures(this.ports()),
      chokepoints: placeFeatures(this.chokepoints()),
      signals: signalFeatures(this.signals()),
      track: trackFeatures(this.track(), this.selected()),
    };
    map.addImage('ship', distanceIcon(SHIP), ICON_OPTIONS);
    for (const { type, shape } of SIGNAL_TYPES) {
      map.addImage(`signal-${type}`, distanceIcon(shape), ICON_OPTIONS);
    }
    for (const id of SOURCES) map.addSource(id, { type: 'geojson', data: data[id] });
    for (const layer of overlayLayers(this.colors(), this.selected()?.mmsi)) map.addLayer(layer);
  }

  /** At most once per second, and always with the newest data. */
  private redrawVessels(): void {
    if (this.redrawTimer !== undefined) return;
    const wait = Math.max(0, this.lastRedraw + MIN_REDRAW_MS - Date.now());
    this.redrawTimer = setTimeout(() => {
      this.redrawTimer = undefined;
      this.lastRedraw = Date.now();
      this.setData('vessels', vesselFeatures(this.vessels()));
    }, wait);
  }

  /** Does nothing while a style loads: addOverlay then uses the current data. */
  private setData(id: SourceId, data: FeatureCollection): void {
    this.map()?.getSource<GeoJSONSource>(id)?.setData(data);
  }
}
