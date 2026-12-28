/** west, south, east, north in degrees. West is larger than east when the area crosses the 180 degree meridian. */
export type Area = readonly [number, number, number, number];

export const WORLD: Area = [-180, -90, 180, 90];

const width = ([west, , east]: Area) => (east - west + 360) % 360 || 360;
const wrap = (lon: number) => ((((lon + 180) % 360) + 360) % 360) - 180;
const round = (degrees: number) => Math.round(degrees * 100) / 100;

export function contains(area: Area, lat: number, lon: number): boolean {
  const [west, south, east, north] = area;
  return (
    lat >= south &&
    lat <= north &&
    (west <= east ? lon >= west && lon <= east : lon >= west || lon <= east)
  );
}

/** Whether all of the second area lies in the first. */
export function covers(area: Area, view: Area): boolean {
  if (width(area) === 360) return view[1] >= area[1] && view[3] <= area[3];
  return (
    width(view) <= width(area) &&
    contains(area, view[1], view[0]) &&
    contains(area, view[3], view[2])
  );
}

/** Whether the first area is much wider than the second: after zooming in, its ships are mostly out of view. */
export function muchWider(area: Area, view: Area): boolean {
  return width(area) > 5 * width(view);
}

/** What the map shows. It counts on past 180 degrees when somebody drags it around the world. */
export function areaOf(west: number, south: number, east: number, north: number): Area {
  const [bottom, top] = [Math.max(-90, round(south)), Math.min(90, round(north))];
  return east - west >= 360
    ? [-180, bottom, 180, top]
    : [round(wrap(west)), bottom, round(wrap(east)), top];
}

/** Half as much again on every side, so that a small move needs no new request. */
export function pad([west, south, east, north]: Area): Area {
  const right = west <= east ? east : east + 360;
  const [x, y] = [(right - west) / 2, (north - south) / 2];
  return areaOf(west - x, south - y, right + x, north + y);
}
