import assert from 'node:assert/strict';
import test from 'node:test';
import {
  analyzeDiary, customFoodId, deleteEntry, diaryKey, entryPrice, foodCostByDate, forDate, localDate, mealsOfDay,
  nutritionBasis, portionAtIntake, weeklyDiary, readDiary, saveEntry, writeDiary,
} from '../src/data/diary.ts';
import { menus } from '../src/data/menus.ts';

const [breakfast, lunch, dinner] = mealsOfDay;
const first = { id: 'a', date: '2026-11-28', meal: breakfast, menuId: 'ramen-1',
  quantity: 1, unitPrice: 2500, intake: null };
const approved = { reviewStatus: 'APPROVED', servingSize: '100 g',
  energyKcal: 120, carbohydrateG: 22, proteinG: 6, fatG: null, sodiumMg: 0 };

test('restores and edits directly entered foods without counting unverified nutrition', () => {
  const saved = new Map();
  const storage = { getItem: key => saved.get(key), setItem: (key, value) => saved.set(key, value) };
  const custom = { ...first, id: 'custom', menuId: customFoodId, customName: '샌드위치',
    unitPrice: 0, paidAmount: 4500, intake: { amount: 1, unit: 'serving' } };
  writeDiary(storage, saveEntry([first], custom));
  const records = readDiary(storage);
  assert.deepEqual(records, [first, custom]);
  assert.equal(foodCostByDate(records).get(first.date), 7000);
  assert.equal(analyzeDiary(records, new Map()).counted, 0);
  assert.equal(saveEntry(records, { ...custom, customName: '토스트' })[1].customName, '토스트');
  assert.throws(() => saveEntry([], { ...custom, customName: ' ' }));
});

test('uses the shared serving reference for grams and portions and keeps partial dishes separate', () => {
  const values = { energyKcal: 400, carbohydrateG: 60, proteinG: 20, fatG: null, sodiumMg: 800 };
  const portion = { grams: 500, values, componentOnly: false };
  const oneServing = { ...first, intake: { amount: 1, unit: 'portion' } };
  const measured = { ...first, id: 'b', intake: { amount: 250, unit: 'g' } };
  const records = new Map([[first.menuId, { portion, original: approved }]]);
  assert.equal(portionAtIntake(portion, { amount: 0.5, unit: 'portion' }).energyKcal, 200);
  const totals = analyzeDiary([oneServing, measured], records).totals;
  assert.deepEqual(totals.map(item => item.value), [600, 90, 30, null, 1200]);
  assert.equal(analyzeDiary([{ ...measured, intake: { amount: 250, unit: 'mL' } }], records).counted, 0);
  const component = { ...portion, componentOnly: true };
  assert.equal(portionAtIntake(component, measured.intake), null);
  assert.equal(portionAtIntake(component, measured.intake, true).energyKcal, 200);
  assert.equal(portionAtIntake(component, oneServing.intake).energyKcal, 400);
  assert.equal(analyzeDiary([measured], new Map([[first.menuId, {
    original: approved, portion: { ...portion, values: null },
  }]])).counted, 0);
});

test('supports repeated menus by date and meal with edits and deletions', () => {
  let entries = saveEntry([], first);
  entries = saveEntry(entries, { ...first, id: 'b', meal: lunch });
  entries = saveEntry(entries, { ...first, id: 'c', date: '2026-11-29' });
  entries = saveEntry(entries, { ...entries[1], meal: dinner, quantity: 2 });
  assert.deepEqual(forDate(entries, first.date).map(entry => entry.meal), [breakfast, dinner]);
  assert.deepEqual([...foodCostByDate(entries).values()], [7500, 2500]);
  assert.deepEqual(deleteEntry(entries, 'b').map(entry => entry.id), ['a', 'c']);
  assert.throws(() => saveEntry([], { ...first, date: '2026-02-30' }));
  assert.throws(() => saveEntry([], { ...first, quantity: 0 }));
  assert.equal(localDate(new Date(2026, 0, 2)), '2026-01-02');
});

test('uses a separate storage key and restores menu, intake and historic unit price', () => {
  const favorites = 'campusmeal-frontend-preferences-v1';
  const saved = new Map([[favorites, '{"favorites":["ramen-1"]}']]);
  const storage = { getItem: key => saved.get(key), setItem: (key, value) => saved.set(key, value) };
  assert.deepEqual(readDiary(storage), []);
  const record = { ...first, intake: { amount: 135, unit: 'g' } };
  writeDiary(storage, [record]);
  assert.ok(saved.has(diaryKey));
  assert.deepEqual(readDiary(storage), [record]);
  assert.equal(saved.get(favorites), '{"favorites":["ramen-1"]}');
  assert.equal(entryPrice({ id: first.menuId, price: 4000 }, first), 2500);
  assert.equal(entryPrice({ id: 'ramen-3', price: 3000 }, first), 3000);
  assert.equal(menus.length, 39);
  assert.equal(menus.some(item => ['ramen-2', 'korean-7'].includes(item.id)), false);
});

test('sums matched actual intake without using order quantity or turning unknowns into zeros', () => {
  const results = analyzeDiary([
    { ...first, quantity: 3, intake: { amount: 150, unit: 'g' } },
    { ...first, id: 'b' },
    { ...first, id: 'c', intake: { amount: 100, unit: 'mL' } },
    { ...first, id: 'd', menuId: 'drink', intake: { amount: 50, unit: 'mL' } },
  ], new Map([[first.menuId, approved], ['drink', { ...approved, servingSize: '100mL', proteinG: null }]]));
  assert.deepEqual(results.rows.map(row => row.counted), [true, false, false, true]);
  assert.deepEqual(results.totals.map(item => item.value), [240, 44, 9, null, 0]);
  assert.deepEqual(results.totals.map(item => item.count), [2, 2, 1, 0, 2]);
});

test('requires approved comparable bases and distinguishes one serving from 100 g', () => {
  const oneServing = [0x31, 0xc778, 0xbd84].map(point => String.fromCodePoint(point)).join('');
  const menu = { ...first, intake: { amount: 2, unit: 'serving' } };
  const results = basis => analyzeDiary([menu], new Map([[first.menuId, basis]])).totals[0].value;
  assert.equal(results(approved), null);
  assert.equal(results({ ...approved, servingSize: oneServing }), 240);
  assert.equal(results({ ...approved, servingSize: oneServing, reviewStatus: 'PENDING_REVIEW' }), null);
  assert.equal(results({ ...approved, servingSize: oneServing, referenceOnly: true }), null);
  assert.deepEqual(nutritionBasis(oneServing + ' (250 mL)'), { amount: 1, unit: 'serving',
    equivalent: { amount: 250, unit: 'mL' } });
  assert.equal(nutritionBasis('unknown'), null);
});

test('weekly totals use saved payment, count meal slots once, and respond to edits and deletions', () => {
  const today = new Date(2026, 10, 30);
  const current = { ...first, date: '2026-11-30', paidAmount: 4500, quantity: 2 };
  const second = { ...current, id: 'b', paidAmount: 2000 };
  const prior = { ...first, id: 'c', date: '2026-11-29' };
  let records = [current, second, prior];
  assert.equal(weeklyDiary(records, today).total, 6500);
  assert.equal(weeklyDiary(records, today).meals, 1);
  assert.equal(foodCostByDate(records).get(prior.date), 2500);
  records = saveEntry(records, { ...current, paidAmount: 3000 });
  assert.equal(weeklyDiary(records, today).total, 5000);
  assert.equal(weeklyDiary(deleteEntry(records, 'b'), today).total, 3000);
});
