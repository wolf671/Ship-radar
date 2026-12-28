import { describe, expect, it } from 'vitest';
import { summary } from '../../testing/fakes';
import { Port } from '../api/models';
import { search } from './search';

const ship = (mmsi: number, name: string | null) => summary(mmsi, { name });
const port = (locode: string, name: string) => ({ locode, name }) as Port;

const SHIPS = [ship(230000001, 'SEA KOTKA'), ship(999000005, 'KOTKA STAR'), ship(111, null)];
const PORTS = [port('FIKTK', 'Kotka'), port('INMUN', 'Mundra')];
const labels = (text: string) => search(text, SHIPS, PORTS).map((h) => `${h.group}: ${h.label}`);

describe('search', () => {
  it('finds ships and ports, the start of the name first', () => {
    expect(labels(' kot')).toEqual(['Ships: KOTKA STAR', 'Ships: SEA KOTKA', 'Ports: Kotka']);
  });

  it('finds a ship by MMSI and a port by code, and says where they lead', () => {
    expect(search('9990', SHIPS, PORTS)[0]).toMatchObject({
      path: '/',
      params: { mmsi: 999000005 },
      origin: 'SIMULATED',
    });
    expect(search('inmu', SHIPS, PORTS)[0].params).toEqual({ port: 'INMUN' });
    expect(labels('111')).toEqual(['Ships: Unnamed ship']);
  });

  it('offers the pages before anything is typed', () => {
    expect(new Set(search('', SHIPS, PORTS).map((h) => h.group))).toEqual(new Set(['Pages']));
    expect(labels('arrival')).toEqual(['Pages: Arrival accuracy']);
  });

  it('returns nothing for nonsense, and never a very long list', () => {
    expect(labels('zzz')).toEqual([]);
    const many = Array.from({ length: 100 }, (_, i) => ship(i, `BOAT ${i}`));
    expect(search('boat', many, [])).toHaveLength(6);
  });
});
