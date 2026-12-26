import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  effect,
  ElementRef,
  inject,
  input,
  output,
  signal,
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
import { Chokepoint, Port, Signal, TrackFeature } from '../../core/api/models';
import { LiveVessel } from '../../core/api/vessel-store';
import { ConfigService } from '../../core/config/app-config';
import { EmptyState } from '../../shared/ui/empty-state';
import { bundledStyle, loadOnlineStyle } from './basemap';
import {
  overlayLayers,
  placeFeatures,
  signalFeatures,
  SourceId,
  SOURCES,
  trackFeatures,
  vesselFeatures,
} from './map-layers';
import { Viewport } from './regions';

// The build does not bundle the worker, so angular.json copies it to the assets
setWorkerUrl(new URL('/assets/maplibre-gl-worker.mjs', document.baseURI).href);

const MIN_REDRAW_MS = 1000;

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
        This browser has no WebGL 2. The vessels are also listed on the Vessels page.
      </app-empty-state>
    }
  `,
  styles: `
    :host,
    .map {
      display: block;
      height: 100%;
    }
    /* The popup is white in dark mode too, and MapLibre creates it outside this component */
    :host ::ng-deep .maplibregl-popup-content {
      color: #222;
      font: var(--mat-sys-body-small);
    }
    .unsupported {
      inset: 0;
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
  /** Becomes true once the online map may be tried. */
  readonly allowOnline = input(false);

  readonly vesselClick = output<number>();
  readonly onlineChange = output<boolean>();

  protected readonly unsupported = signal(false);

  private readonly config = inject(ConfigService).config;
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
      if ('bounds' in viewport) map.fitBounds(viewport.bounds, { padding: 24 });
      else map.flyTo(viewport);
    });
    effect(() => {
      if (this.map() && this.allowOnline()) void this.useOnlineMap();
    });
  }

  private createMap(): void {
    if (!document.createElement('canvas').getContext('webgl2')) {
      this.unsupported.set(true);
      return;
    }
    // Starts with the bundled map, so there is always something to see
    const map = new MapLibre({
      container: this.container().nativeElement,
      style: bundledStyle(),
      center: [60, 25],
      zoom: 2,
      // The page shows the credits itself, because they depend on the data
      attributionControl: false,
      dragRotate: false,
      pitchWithRotate: false,
    });
    map.touchZoomRotate.disableRotation();
    map.addControl(new NavigationControl({ showCompass: false }), 'bottom-right');
    // Fires for every style, and a new style starts without our layers
    map.on('style.load', () => this.addOverlay(map));
    map.on('error', (event) => console.warn('Map:', event.error));
    map.on('click', 'vessels', (event) => {
      const mmsi: unknown = event.features?.[0]?.properties['mmsi'];
      if (typeof mmsi === 'number') this.vesselClick.emit(mmsi);
    });
    map.on('click', 'signals', (event) => {
      if (map.queryRenderedFeatures(event.point, { layers: ['vessels'] }).length > 0) return;
      // The most severe is on top. setText, never setHTML: other people wrote the titles
      const text: unknown = event.features?.[0]?.properties['text'];
      if (typeof text === 'string') new Popup().setLngLat(event.lngLat).setText(text).addTo(map);
    });
    for (const layer of ['vessels', 'signals']) {
      map.on('mouseenter', layer, () => (map.getCanvas().style.cursor = 'pointer'));
      map.on('mouseleave', layer, () => (map.getCanvas().style.cursor = ''));
    }
    this.map.set(map);
  }

  private async useOnlineMap(): Promise<void> {
    const style = await loadOnlineStyle(this.config());
    if (this.destroyed) return;
    if (style) this.map()?.setStyle(style, { diff: false });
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
    for (const id of SOURCES) map.addSource(id, { type: 'geojson', data: data[id] });
    for (const layer of overlayLayers(this.selected()?.mmsi)) map.addLayer(layer);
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
