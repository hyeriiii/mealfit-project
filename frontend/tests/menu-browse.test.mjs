import assert from 'node:assert/strict';
import test from 'node:test';
import { browseMenus } from '../src/data/menuBrowse.ts';

test('price preview includes both bounds, zero results, sorting and filter reset', () => {
  const menus = [{ price: 5000 }, { price: 6000 }, { price: 4000 }];
  assert.deepEqual(browseMenus(menus, { min: 4000, max: 5000 }, 'low').map(menu => menu.price), [4000, 5000]);
  assert.deepEqual(browseMenus(menus, { min: 0, max: 1000 }), []);
  assert.deepEqual(browseMenus(menus, null, 'high').map(menu => menu.price), [6000, 5000, 4000]);
  assert.deepEqual(browseMenus(menus, null), menus);
});
