import assert from 'node:assert/strict';
import test from 'node:test';
import { getRecommendations } from '../src/api/recommendations.ts';

const criteria = { maxBudget: 4000, goal: 'BALANCED', preferredMenuIds: [], favoriteMenuIds: [], prioritizeFavorites: true };

test('a submitted recommendation uses one JSON request', async context => {
  const fetch = context.mock.method(globalThis, 'fetch', async (url, options) => {
    assert.equal(url, '/api/tools/campusmeal/recommendations');
    assert.equal(options.method, 'POST');
    assert.deepEqual(JSON.parse(options.body), criteria);
    return Response.json([]);
  });
  assert.deepEqual(await getRecommendations(criteria), []);
  assert.equal(fetch.mock.callCount(), 1);
});

test('returns control after a network timeout and supports a manual retry', async context => {
  let attempts = 0;
  context.mock.method(globalThis, 'fetch', async (_url, { signal }) => {
    if (++attempts === 2) return Response.json([]);
    return new Promise((_resolve, reject) => signal.addEventListener('abort', () => reject(signal.reason), { once: true }));
  });
  await assert.rejects(getRecommendations(criteria, 20), { name: 'AbortError' });
  assert.equal(attempts, 1);
  assert.deepEqual(await getRecommendations(criteria), []);
  assert.equal(attempts, 2);
});

test('rejects unsuccessful HTTP responses and unexpected payloads', async context => {
  const responses = [new Response(null, { status: 403 }), Response.json({ unrelated: true })];
  context.mock.method(globalThis, 'fetch', async () => responses.shift());
  await assert.rejects(getRecommendations(criteria));
  await assert.rejects(getRecommendations(criteria));
});
