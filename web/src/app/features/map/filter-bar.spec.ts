import { ComponentFixture, TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it } from 'vitest';
import { FilterBar } from './filter-bar';

describe('FilterBar', () => {
  let fixture: ComponentFixture<FilterBar>;
  const chips = () => [...(fixture.nativeElement as HTMLElement).querySelectorAll('button')];
  const click = (label: string) => {
    chips()
      .find((c) => c.textContent!.trim() === label)!
      .click();
    fixture.detectChanges();
  };

  beforeEach(() => {
    fixture = TestBed.createComponent(FilterBar);
    fixture.componentRef.setInput('filter', { risk: [], origins: [] });
    fixture.componentRef.setInput('origins', ['REPLAY', 'SIMULATED']);
    fixture.detectChanges();
  });

  it('switches chips on and off, and clears them all', () => {
    const { filter } = fixture.componentInstance;
    expect(chips()).toHaveLength(6);
    click('HIGH');
    click('UNKNOWN');
    click('SIMULATED');
    expect(filter()).toEqual({ risk: ['HIGH', 'UNKNOWN'], origins: ['SIMULATED'] });
    expect(chips()[0].getAttribute('aria-pressed')).toBe('true');
    click('HIGH');
    expect(filter().risk).toEqual(['UNKNOWN']);
    click('Clear');
    expect(filter()).toEqual({ risk: [], origins: [] });
    expect(chips()).toHaveLength(6);
  });

  it('tells the live sources apart', () => {
    fixture.componentRef.setInput('origins', ['LIVE_DIGITRAFFIC', 'LIVE_OTHER']);
    fixture.detectChanges();
    expect(chips().map((c) => c.textContent!.trim())).toEqual(
      expect.arrayContaining(['LIVE Digitraffic', 'LIVE Open Waters']),
    );
  });
});
