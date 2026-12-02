import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { allMenus, menus } from '../src/data/menus.ts';

test('keeps original menu records and shows the 39 active items', () => {
  assert.equal(allMenus.length, 41);
  assert.equal(menus.length, 39);
  assert.deepEqual(allMenus.filter(menu => !menus.includes(menu)).map(menu => menu.id),
    ['ramen-2', 'korean-7']);
  const backendCatalog = JSON.parse(readFileSync(
    new URL('../../backend/src/main/resources/review-menus.json', import.meta.url), 'utf8'));
  assert.deepEqual(allMenus.map(menu => menu.id).sort(), Object.keys(backendCatalog).sort());
});
