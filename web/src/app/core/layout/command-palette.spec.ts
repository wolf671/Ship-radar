import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { FakeEventSource, stubBrowser, summary } from '../../testing/fakes';
import { CommandPalette } from './command-palette';

describe('CommandPalette', () => {
  let fixture: ComponentFixture<CommandPalette>;
  const field = () => document.querySelector<HTMLInputElement>('[role=combobox]')!;
  const current = () => document.querySelector('[aria-selected=true] .label')?.textContent;
  const press = (key: string) => {
    field().dispatchEvent(new KeyboardEvent('keydown', { key, cancelable: true }));
    fixture.detectChanges();
  };

  beforeEach(async () => {
    stubBrowser();
    // Not in jsdom
    Element.prototype.scrollIntoView = vi.fn();
    FakeEventSource.instances = [];
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    fixture = TestBed.createComponent(CommandPalette);
    fixture.componentRef.setInput('open', true);
    fixture.detectChanges();
    TestBed.inject(HttpTestingController)
      .expectOne('/api/v1/ports')
      .flush([{ locode: 'INMUN', name: 'Mundra' }]);
    await vi.waitFor(() => expect(field()).not.toBeNull());
  });

  afterEach(() => {
    fixture.destroy();
    vi.unstubAllGlobals();
  });

  it('moves with the arrow keys, around the ends too', () => {
    expect(current()).toBe('Live map');
    press('ArrowDown');
    expect(current()).toBe('Fleet');
    expect(field().getAttribute('aria-activedescendant')).toBe('palette-1');
    press('ArrowUp');
    press('ArrowUp');
    expect(current()).not.toBe('Live map');
  });

  it('opens the port with Enter and closes', async () => {
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    await vi.waitFor(() => {
      field().value = 'mun';
      field().dispatchEvent(new Event('input'));
      fixture.detectChanges();
      expect(current()).toBe('Mundra');
    });
    press('Enter');
    expect(navigate).toHaveBeenCalledWith(
      ['/'],
      expect.objectContaining({ queryParams: { port: 'INMUN' } }),
    );
    expect(fixture.componentInstance.open()).toBe(false);
  });

  it('asks backend for ships once after a pause, and says so when that fails', async () => {
    const http = TestBed.inject(HttpTestingController);
    const type = (text: string) => {
      field().value = text;
      field().dispatchEvent(new Event('input'));
      fixture.detectChanges();
    };
    const status = () => {
      fixture.detectChanges();
      return document.querySelector('[role=status]')?.textContent?.trim();
    };
    await vi.waitFor(() => {
      type('sea');
      http
        .expectOne('/api/v1/vessels?q=sea&limit=20')
        .flush({ items: [summary(1, { name: 'SEA KOTKA' })], total: 1, limit: 20, offset: 0 });
    });
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(current()).toBe('SEA KOTKA');
    });

    // The field is cleared when the dialog has finished opening, so type again until it stays
    await vi.waitFor(() => {
      type('zzz');
      http
        .expectOne('/api/v1/vessels?q=zzz&limit=20')
        .flush('', { status: 502, statusText: 'Bad Gateway' });
    });
    await vi.waitFor(() => expect(status()).toContain('could not be searched'));
    type('yyy');
    expect(status()).toBe('Searching');
  });
});
