import { TestBed } from '@angular/core/testing';
import { expect, it } from 'vitest';
import { Pager } from './pager';

it('goes through the pages and stops at both ends', () => {
  const fixture = TestBed.createComponent(Pager);
  fixture.componentRef.setInput('label', 'Pages');
  fixture.componentRef.setInput('size', 50);
  fixture.componentRef.setInput('total', 50);
  fixture.componentRef.setInput('page', 0);
  fixture.detectChanges();
  const element = fixture.nativeElement as HTMLElement;
  expect(element.querySelector('nav')).toBeNull();

  fixture.componentRef.setInput('total', 101);
  fixture.detectChanges();
  const [previous, next] = element.querySelectorAll('button');
  const seen = [next, next, next, previous, previous, previous].map((button) => {
    button.click();
    fixture.detectChanges();
    return element.querySelector('.numbers')!.textContent;
  });
  expect(seen).toEqual([
    '51–100 of 101',
    '101–101 of 101',
    '101–101 of 101',
    '51–100 of 101',
    '1–50 of 101',
    '1–50 of 101',
  ]);
  expect(previous.getAttribute('aria-disabled')).toBe('true');
});
