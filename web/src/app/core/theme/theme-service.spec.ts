import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { ThemeService } from './theme-service';

describe('ThemeService', () => {
  beforeEach(() => localStorage.clear());
  afterEach(() => localStorage.clear());

  it('starts dark, switches the page and remembers it', () => {
    const theme = TestBed.inject(ThemeService);
    expect(theme.theme()).toBe('dark');
    theme.toggle();
    expect(document.documentElement.dataset['theme']).toBe('light');

    TestBed.resetTestingModule();
    expect(TestBed.inject(ThemeService).theme()).toBe('light');
  });

  it('gives the map the colours of the page', () => {
    document.documentElement.style.setProperty('--risk-high', ' #123456');
    expect(TestBed.inject(ThemeService).mapColors().riskHigh).toBe('#123456');
    document.documentElement.style.removeProperty('--risk-high');
  });
});
