import { TestBed } from '@angular/core/testing';
import { describe, expect, it, vi } from 'vitest';
import { stubBrowser } from '../../testing/fakes';
import { AppDock, DockItem } from './dock';

const ITEMS: DockItem[] = [
  { id: 'SHIPS', label: 'Ships', icon: 'a', active: true },
  { id: 'NEWS', label: 'News', icon: 'b', active: false },
  { id: 'INDIA', label: 'India view', icon: 'c' },
];

describe('AppDock', () => {
  it('names every icon, says which layers are on, and works with the keyboard', () => {
    stubBrowser();
    const fixture = TestBed.createComponent(AppDock);
    fixture.componentRef.setInput('items', ITEMS);
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    const items = [...page.querySelectorAll('li')];
    expect(
      items.map((i) => ['aria-label', 'role', 'aria-checked'].map((a) => i.getAttribute(a))),
    ).toEqual([
      ['Ships', 'menuitemcheckbox', 'true'],
      ['News', 'menuitemcheckbox', 'false'],
      ['India view', 'menuitem', null],
    ]);
    expect(items.map((i) => i.querySelector('.dot') !== null)).toEqual([true, false, false]);

    const picked = vi.fn();
    fixture.componentInstance.picked.subscribe(picked);
    const list = page.querySelector('ul')!;
    list.dispatchEvent(new Event('focus'));
    for (const code of ['ArrowRight', 'Enter']) {
      list.dispatchEvent(new KeyboardEvent('keydown', { code, key: code }));
      fixture.detectChanges();
    }
    expect(picked).toHaveBeenCalledWith('NEWS');
  });
});
