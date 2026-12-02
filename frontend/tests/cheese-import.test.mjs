import assert from 'node:assert/strict';
import test from 'node:test';
import { readCheeseCsv } from '../src/api/cheeseImport.ts';

test('official CSV filters prepared meals and keeps quoted names, sources, blanks and zeros', () => {
  const rows = readCheeseCsv([
    '\uFEFF식품코드,식품명,제조사명,영양성분함량 기준량,에너지(kcal),탄수화물(g),단백질(g),지방(g),나트륨(mg),출처명',
    '1,"치즈, 모짜렐라",제조사,100g,200,,18,15,0,공식 출처',
    '2,모짜렐라치즈치밥,제조사,100g,200,1,18,15,2,공식 출처',
    '3,모짜렐라치즈피자,제조사,100g,200,1,18,15,2,공식 출처',
  ].join('\r\n'));
  assert.equal(rows.length, 1);
  assert.equal(rows[0].foodName, '치즈, 모짜렐라');
  assert.equal(rows[0].manufacturer, '제조사');
  assert.equal(rows[0].source, '공식 출처');
  assert.equal(rows[0].carbohydrateG, null);
  assert.equal(rows[0].sodiumMg, 0);
});
