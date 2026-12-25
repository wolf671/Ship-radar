import { Pipe, PipeTransform } from '@angular/core';

@Pipe({ name: 'knots' })
export class KnotsPipe implements PipeTransform {
  transform(speed: number | null | undefined): string {
    return speed == null ? '–' : `${speed.toFixed(1)} kn`;
  }
}
