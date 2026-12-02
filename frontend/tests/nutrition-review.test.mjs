import assert from 'node:assert/strict';
import test from 'node:test';
import { batchReviewRequest, reviewRequest } from '../src/api/nutrition.ts';

test('starts full search through the authenticated local API', async context => {
  const mock = context.mock.method(globalThis, 'fetch', async (url, options) => {
    assert.equal(url, '/api/tools/campusmeal/admin/nutrition/batch/search');
    assert.equal(options.method, 'POST');
    assert.equal(options.headers.get('Authorization'), 'Bearer test-only');
    return Response.json({ running: true, rows: [] }, { status: 202 });
  });
  assert.deepEqual(await batchReviewRequest('test-only', '/search', { method: 'POST' }), { running: true, rows: [] });
  assert.equal(mock.mock.callCount(), 1);
});

test('submits only explicit approval pairs and handles access denial', async context => {
  const selection = { selections: [{ menuId: 'korean-1', foodCode: 'selected' }] };
  context.mock.method(globalThis, 'fetch', async (url, options) => {
    if (!url.endsWith('/batch/approvals')) return new Response(null, { status: 401 });
    assert.equal(options.method, 'PUT');
    assert.deepEqual(JSON.parse(options.body), selection);
    return Response.json({ running: false, rows: [] });
  });
  await batchReviewRequest('test-only', '/approvals', { method: 'PUT',
    headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(selection) });
  await assert.rejects(reviewRequest('korean-1', 'test-only'), /관리자 토큰/);
});

test('keeps the school menu ID when searching by an edited Korean term', async context => {
  const params = new URLSearchParams({ pageNo: '1', term: '치킨 마요덮밥' });
  context.mock.method(globalThis, 'fetch', async (url, options) => {
    const request = new URL(url, 'http://localhost');
    assert.match(request.pathname, /\/japanese-5\/search$/);
    assert.equal(request.searchParams.get('term'), '치킨 마요덮밥');
    assert.equal(options.method, 'POST');
    return Response.json({ searchTerm: '치킨 마요덮밥', candidates: [] });
  });
  const result = await reviewRequest('japanese-5', 'test-only', '/search?' + params, { method: 'POST' });
  assert.equal(result.searchTerm, '치킨 마요덮밥');
});

test('targets unapproved menus and surfaces unsuitable approval errors', async context => {
  context.mock.method(globalThis, 'fetch', async (url, options) => {
    if (options.method === 'POST') {
      assert.equal(url, '/api/tools/campusmeal/admin/nutrition/batch/search-unapproved');
      return Response.json({ running: true, rows: [] }, { status: 202 });
    }
    return new Response(null, { status: 422 });
  });
  await batchReviewRequest('test-only', '/search-unapproved', { method: 'POST' });
  await assert.rejects(batchReviewRequest('test-only', '/approvals', { method: 'PUT' }), /개별 승인/);
});

test('sends documented individual approval and reopening as separate decisions', async context => {
  const sent = [];
  context.mock.method(globalThis, 'fetch', async (url, options) => {
    assert.equal(url, '/api/tools/campusmeal/admin/nutrition/chinese-7/decision');
    assert.equal(options.method, 'PUT');
    sent.push(JSON.parse(options.body));
    return Response.json([]);
  });
  const decisions = [
    { foodCode: 'fixture', status: 'APPROVED', confirmed: true, relationship: '비교 자료', reason: '검토 근거' },
    { foodCode: 'fixture', status: 'PENDING_REVIEW' },
  ];
  for (const decision of decisions) {
    await reviewRequest('chinese-7', 'test-only', '/decision', { method: 'PUT', body: JSON.stringify(decision) });
  }
  assert.deepEqual(sent, decisions);
});

test('sends approval replacement with the expected current code and loads its history separately', async context => {
  const expected = { foodCode: 'B', previousFoodCode: 'A', confirmed: true, relationship: '관련성', reason: '근거' };
  context.mock.method(globalThis, 'fetch', async (url, options) => {
    if (options.method === 'PUT') {
      assert.equal(url, '/api/tools/campusmeal/admin/nutrition/korean-1/replacement');
      assert.deepEqual(JSON.parse(options.body), expected);
      return Response.json([{ foodCode: 'B', reviewStatus: 'APPROVED' }]);
    }
    assert.equal(url, '/api/tools/campusmeal/admin/nutrition/korean-1/history');
    return Response.json([{ previous: { foodCode: 'A' }, next: { foodCode: 'B' } }]);
  });
  const updated = await reviewRequest('korean-1', 'test-only', '/replacement', {
    method: 'PUT', body: JSON.stringify(expected),
  });
  assert.equal(updated[0].foodCode, 'B');
  const history = await reviewRequest('korean-1', 'test-only', '/history');
  assert.equal(history[0].previous.foodCode, 'A');
});
