import test from 'node:test';
import assert from 'node:assert/strict';
import { planImport, runImport } from './performance-production-import.mjs';

// In-memory stand-in that mirrors the real endpoints: create round = 409 when it exists, PUT scores replaces the
// entry for a member (CLEAR deletes), POST donation moves "latest" for a same-day or newer snapshot, and a
// write for an inactive member is refused. It records every call so the tests can assert what was never touched.
function fakeApi(seed = {}) {
  const db = {
    members: seed.members ?? [
      { memberId: 'm1', active: true }, { memberId: 'm2', active: true }, { memberId: 'm3', active: true },
      { memberId: 'gone', active: false }],
    rounds: new Map(Object.entries(seed.rounds ?? {}).map(([k, v]) => [Number(k), v])),
    scores: new Map(Object.entries(seed.scores ?? {})),   // "round|member" -> {kind, score}
    donations: new Map(Object.entries(seed.donations ?? {})), // member -> {latest, updates}
  };
  const calls = [];
  const activeIds = () => new Set(db.members.filter((m) => m.active).map((m) => m.memberId));
  async function api(method, path, body) {
    calls.push({ method, path, body });
    const url = new URL(path, 'http://x');
    if (method === 'GET' && url.pathname === '/members') return { status: 200, body: db.members.filter((m) => m.active).map((m) => ({ memberId: m.memberId })) };
    if (method === 'GET' && url.pathname === '/performance/rounds')
      return { status: 200, body: { passThreshold: 230, rounds: [...db.rounds].map(([roundNo, date]) => ({ roundNo, date })).sort((a, b) => a.roundNo - b.roundNo) } };
    if (method === 'GET' && url.pathname === '/performance') {
      const active = activeIds();
      return { status: 200, body: { members: [...active].map((memberId) => ({ memberId, scores: [...db.scores]
        .filter(([key]) => key.endsWith('|' + memberId)).map(([key, value]) => ({ roundNo: Number(key.split('|')[0]), ...value })) })) } };
    }
    const donationRead = url.pathname.match(/^\/performance\/members\/(.+)\/donations$/);
    if (method === 'GET' && donationRead) { const d = db.donations.get(decodeURIComponent(donationRead[1])) ?? { latest: null, updates: [] }; return { status: 200, body: d }; }
    if (method === 'POST' && url.pathname === '/admin/performance/rounds') {
      if (db.rounds.has(body.roundNo)) return { status: 409 };
      db.rounds.set(body.roundNo, body.date); return { status: 201, body };
    }
    const scoreWrite = url.pathname.match(/^\/admin\/performance\/rounds\/(\d+)\/scores$/);
    if (method === 'PUT' && scoreWrite) {
      const roundNo = Number(scoreWrite[1]);
      if (!db.rounds.has(roundNo)) return { status: 404 };
      if (body.entries.some((e) => !activeIds().has(e.memberId))) return { status: 400 };
      for (const e of body.entries) {
        if (e.kind === 'CLEAR') db.scores.delete(roundNo + '|' + e.memberId);
        else db.scores.set(roundNo + '|' + e.memberId, { kind: e.kind, score: e.score ?? null });
      }
      return { status: 204 };
    }
    const donationWrite = url.pathname.match(/^\/admin\/performance\/members\/(.+)\/donations$/);
    if (method === 'POST' && donationWrite) {
      const memberId = decodeURIComponent(donationWrite[1]);
      if (!activeIds().has(memberId)) return { status: 400 };
      const d = db.donations.get(memberId) ?? { latest: null, updates: [] };
      d.updates.push({ total: body.total, recordedOn: body.recordedOn });
      if (!d.latest || body.recordedOn >= d.latest.recordedOn) d.latest = { total: body.total, recordedOn: body.recordedOn };
      db.donations.set(memberId, d); return { status: 201, body };
    }
    return { status: 404 };
  }
  return { api, db, calls };
}

const payload = () => ({
  schemaVersion: 1,
  rounds: [{ roundNo: 1, date: '2026-09-20' }, { roundNo: 2, date: '2026-09-27' }],
  scores: {
    1: [{ memberId: 'm1', kind: 'SCORE', score: 300 }, { memberId: 'm2', kind: 'ABSENT' }, { memberId: 'm3', kind: 'NO_SCORE' }],
    2: [{ memberId: 'm1', kind: 'SCORE', score: 250 }, { memberId: 'm2', kind: 'SCORE', score: 100 }],
  },
  donations: {
    m1: [{ total: 1000, recordedOn: '2026-10-04' }, { total: 1500, recordedOn: '2026-10-11' }],
    m2: [{ total: 700, recordedOn: '2026-10-11' }],
  },
});
const OPTIONS = { apply: true, confirm: 'WRITE-NEW-ONLY' };
const writes = (calls) => calls.filter((c) => c.method !== 'GET');

test('empty target: everything lands, only the performance admin endpoints are used', async () => {
  const { api, db, calls } = fakeApi();
  const { summary } = await runImport(api, payload(), OPTIONS);
  assert.deepEqual(summary.written, { rounds: 2, scores: 5, donationSnapshots: 3 });
  assert.equal(summary.problems.length, 0);
  assert.deepEqual(summary.verifyMismatches, []);
  assert.equal(db.donations.get('m1').latest.total, 1500);
  for (const call of writes(calls)) {
    assert.ok(call.path.startsWith('/admin/performance/'), call.path);
    assert.ok(['POST', 'PUT'].includes(call.method));
    assert.ok(!JSON.stringify(call.body).includes('CLEAR'));
  }
  assert.ok(!calls.some((c) => c.path.startsWith('/admin/members')), 'no member endpoint is ever called');
  assert.deepEqual(db.members.map((m) => m.active), [true, true, true, false], 'member status unchanged');
});

test('dry run writes nothing', async () => {
  const { api, calls } = fakeApi();
  const { summary } = await runImport(api, payload(), { apply: false });
  assert.equal(writes(calls).length, 0);
  assert.equal(summary.wouldWriteScores, 5);
  assert.equal(summary.wouldWriteDonationSnapshots, 3);
});

test('apply without the confirm word is refused before any write', async () => {
  const { api, calls } = fakeApi();
  await assert.rejects(runImport(api, payload(), { apply: true }), /CONFIRM_REQUIRED/);
  assert.equal(writes(calls).length, 0);
});

test('existing scores, rounds and donations are never overwritten or deleted', async () => {
  const { api, db } = fakeApi({
    rounds: { 1: '2026-09-20' },
    scores: { '1|m1': { kind: 'SCORE', score: 111 } },
    donations: { m2: { latest: { total: 5, recordedOn: '2026-10-11' }, updates: [{ total: 5, recordedOn: '2026-10-11' }] } },
  });
  const { summary } = await runImport(api, payload(), OPTIONS);
  assert.deepEqual(db.scores.get('1|m1'), { kind: 'SCORE', score: 111 }, 'existing score kept');
  assert.deepEqual(db.donations.get('m2').latest, { total: 5, recordedOn: '2026-10-11' }, 'existing donation kept');
  assert.equal(db.donations.get('m2').updates.length, 1);
  assert.equal(db.donations.get('m1').updates.length, 2, 'member without donation data still gets theirs');
  assert.ok(summary.skipped.some((s) => s.reason === 'SCORE_ALREADY_RECORDED' && s.memberId === 'm1'));
  assert.ok(summary.skipped.some((s) => s.reason === 'MEMBER_ALREADY_HAS_DONATION_DATA' && s.memberId === 'm2'));
  assert.equal(summary.written.rounds, 1, 'only the missing round is created');
  assert.equal(summary.written.scores, 4);
});

test('a member whose earlier run stopped half way is reported as incomplete, never topped up or hidden', async () => {
  const { api, db } = fakeApi({
    donations: { m1: { latest: { total: 100, recordedOn: '2026-10-04' }, updates: [] } },
  });
  const { summary } = await runImport(api, payload(), OPTIONS);
  const skip = summary.skipped.find((s) => s.memberId === 'm1' && s.kind === 'donation');
  assert.equal(skip.reason, 'MEMBER_DONATION_DATA_INCOMPLETE');
  assert.equal(skip.stored, 1);
  assert.equal(db.donations.get('m1').updates.length, 0, 'nothing is written on top of existing data');
});

test('a round that exists with another date is left alone with its scores', async () => {
  const { api, db } = fakeApi({ rounds: { 1: '2026-01-01' } });
  const { summary } = await runImport(api, payload(), OPTIONS);
  assert.equal(db.rounds.get(1), '2026-01-01');
  assert.ok(![...db.scores.keys()].some((key) => key.startsWith('1|')));
  assert.ok(summary.skipped.some((s) => s.reason === 'ROUND_DATE_DIFFERS'));
});

test('a departed or inactive member in the payload refuses the whole run with zero writes', async () => {
  const bad = payload();
  bad.scores[1].push({ memberId: 'gone', kind: 'SCORE', score: 50 });
  const { api, calls } = fakeApi();
  const { summary } = await runImport(api, bad, OPTIONS);
  assert.equal(writes(calls).length, 0);
  assert.deepEqual(summary.refusals.map((r) => r.code), ['MEMBER_NOT_ACTIVE']);
});

test('running twice writes nothing the second time', async () => {
  const { api, db } = fakeApi();
  await runImport(api, payload(), OPTIONS);
  const snapshot = JSON.stringify([[...db.scores], [...db.donations]]);
  const second = await runImport(api, payload(), OPTIONS);
  assert.deepEqual(second.summary.written, { rounds: 0, scores: 0, donationSnapshots: 0 });
  assert.equal(JSON.stringify([[...db.scores], [...db.donations]]), snapshot);
});

test('a score that appears between the read and the write is not replaced', async () => {
  const { api, db } = fakeApi();
  let injected = false;
  const racing = async (method, path, body) => {
    if (method === 'PUT' && !injected) { injected = true; db.scores.set('1|m1', { kind: 'SCORE', score: 999 }); }
    return api(method, path, body);
  };
  // Inject just before the first PUT's re-read result is used: the re-read happens after the injection point.
  const original = racing;
  const wrapped = async (method, path, body) => {
    if (method === 'GET' && path.startsWith('/performance?') && !injected && db.rounds.size > 0) { injected = true; db.scores.set('1|m1', { kind: 'SCORE', score: 999 }); }
    return original(method, path, body);
  };
  const { summary } = await runImport(wrapped, payload(), OPTIONS);
  assert.deepEqual(db.scores.get('1|m1'), { kind: 'SCORE', score: 999 });
  assert.ok(summary.problems.some((p) => p.step === 'scores' && /left alone/.test(p.note)));
});

test('planImport is pure: same input, same plan', () => {
  const state = { activeMemberIds: ['m1', 'm2', 'm3'], rounds: [], scoreOwners: {}, donationCounts: {} };
  assert.deepEqual(planImport(payload(), state), planImport(payload(), state));
});

test('a member repeated inside one round refuses the run before any write', async () => {
  const { api, calls } = fakeApi();
  const bad = payload();
  const round = Object.keys(bad.scores)[0];
  bad.scores[round].push({ ...bad.scores[round][0] });
  const { summary } = await runImport(api, bad, OPTIONS);
  assert.ok(summary.refusals.some((r) => r.code === 'DUPLICATE_SCORE_MEMBER'));
  assert.equal(writes(calls).length, 0);
});

test('scores are sent in batches of at most 200', async () => {
  const members = Array.from({ length: 450 }, (_, i) => ({ memberId: 'x' + i, active: true }));
  const { api, calls } = fakeApi({ members });
  const big = { rounds: [{ roundNo: 1, date: '2026-09-20' }], scores: { 1: members.map((m) => ({ memberId: m.memberId, kind: 'SCORE', score: 1 })) }, donations: {} };
  const { summary } = await runImport(api, big, OPTIONS);
  const puts = calls.filter((c) => c.method === 'PUT');
  assert.deepEqual(puts.map((c) => c.body.entries.length), [200, 200, 50]);
  assert.equal(summary.written.scores, 450);
});
