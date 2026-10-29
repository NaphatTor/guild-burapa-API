// Add-only sender for the guild performance import. It talks to the existing ADMIN endpoints only and never calls a
// member, role or status endpoint. It reads first, writes only what is missing, and refuses the whole run when
// anything looks unsafe. Nothing is deleted or overwritten:
//   - a round is created only when it does not exist (an existing round with another date is skipped and reported);
//   - a score is written only for a member who has no score in that round (CLEAR is never sent);
//   - donation snapshots are written only for a member with no donation data at all (otherwise skipped and reported),
//     because a same-day or newer snapshot would move the member's "latest" total.
// `api(method, path, body)` returns `{ status, body }`. The caller supplies the signed-in ADMIN session.

const ROUND_WINDOW = 100000;

export function planImport(payload, state) {
  const plan = { createRounds: [], scoreWrites: {}, donationWrites: [], skipped: [], refusals: [] };
  const active = new Set(state.activeMemberIds);
  const payloadMembers = new Set();
  for (const entries of Object.values(payload.scores || {})) for (const entry of entries) payloadMembers.add(entry.memberId);
  for (const memberId of Object.keys(payload.donations || {})) payloadMembers.add(memberId);
  for (const memberId of payloadMembers) {
    if (!active.has(memberId)) plan.refusals.push({ code: 'MEMBER_NOT_ACTIVE', memberId });
  }
  if (plan.refusals.length) return plan;

  const existingRounds = new Map(state.rounds.map((round) => [round.roundNo, round.date]));
  const blockedRounds = new Set();
  for (const round of payload.rounds || []) {
    if (!existingRounds.has(round.roundNo)) plan.createRounds.push({ roundNo: round.roundNo, date: round.date });
    else if (existingRounds.get(round.roundNo) !== round.date) {
      blockedRounds.add(round.roundNo);
      plan.skipped.push({ kind: 'round', roundNo: round.roundNo, reason: 'ROUND_DATE_DIFFERS' });
    }
  }
  const knownRounds = new Set([...(payload.rounds || []).map((round) => round.roundNo)]);
  for (const [roundKey, entries] of Object.entries(payload.scores || {})) {
    const roundNo = Number(roundKey);
    if (!knownRounds.has(roundNo)) { plan.refusals.push({ code: 'SCORE_FOR_UNKNOWN_ROUND', roundNo }); continue; }
    if (blockedRounds.has(roundNo)) continue;
    const have = state.scoreOwners[roundNo] || new Set();
    const missing = [];
    for (const entry of entries) {
      if (have.has(entry.memberId)) plan.skipped.push({ kind: 'score', roundNo, memberId: entry.memberId, reason: 'SCORE_ALREADY_RECORDED' });
      else missing.push(entry);
    }
    if (missing.length) plan.scoreWrites[roundNo] = missing;
  }
  for (const [memberId, records] of Object.entries(payload.donations || {})) {
    if ((state.donationCounts[memberId] || 0) > 0) {
      plan.skipped.push({ kind: 'donation', memberId, reason: 'MEMBER_ALREADY_HAS_DONATION_DATA', snapshots: records.length });
      continue;
    }
    const dates = new Set();
    for (const record of records) {
      if (dates.has(record.recordedOn)) { plan.refusals.push({ code: 'DUPLICATE_DONATION_DATE', memberId }); break; }
      dates.add(record.recordedOn);
    }
    for (const record of [...records].sort((a, b) => a.recordedOn.localeCompare(b.recordedOn))) {
      plan.donationWrites.push({ memberId, total: record.total, recordedOn: record.recordedOn });
    }
  }
  return plan;
}

export async function readState(api, payload) {
  const members = await api('GET', '/members');
  if (members.status !== 200) throw new Error('READ_MEMBERS_' + members.status);
  const rounds = await api('GET', '/performance/rounds');
  if (rounds.status !== 200) throw new Error('READ_ROUNDS_' + rounds.status);
  const overview = await api('GET', '/performance?recentRounds=' + ROUND_WINDOW);
  if (overview.status !== 200) throw new Error('READ_OVERVIEW_' + overview.status);
  const scoreOwners = {};
  const scores = [];
  for (const member of overview.body.members) {
    for (const score of member.scores) {
      (scoreOwners[score.roundNo] ||= new Set()).add(member.memberId);
      scores.push({ memberId: member.memberId, ...score });
    }
  }
  const donationCounts = {};
  const donationHistories = {};
  for (const memberId of Object.keys(payload.donations || {})) {
    const history = await api('GET', '/performance/members/' + encodeURIComponent(memberId) + '/donations');
    if (history.status !== 200) throw new Error('READ_DONATIONS_' + history.status);
    donationHistories[memberId] = history.body;
    donationCounts[memberId] = (history.body.latest ? 1 : 0) + history.body.updates.length;
  }
  return {
    activeMemberIds: members.body.map((member) => member.memberId),
    rounds: rounds.body.rounds,
    scoreOwners,
    scores,
    donationCounts,
    donationHistories,
    passThreshold: rounds.body.passThreshold,
  };
}

export async function runImport(api, payload, options = {}) {
  const state = await readState(api, payload);
  const plan = planImport(payload, state);
  const summary = {
    mode: options.apply ? 'apply' : 'dry-run',
    before: { rounds: state.rounds.length, scores: state.scores.length, passThreshold: state.passThreshold,
      donationSnapshots: Object.values(state.donationCounts).reduce((a, b) => a + b, 0) },
    wouldCreateRounds: plan.createRounds.length,
    wouldWriteScores: Object.values(plan.scoreWrites).reduce((sum, list) => sum + list.length, 0),
    wouldWriteDonationSnapshots: plan.donationWrites.length,
    skipped: plan.skipped,
    refusals: plan.refusals,
    written: { rounds: 0, scores: 0, donationSnapshots: 0 },
    problems: [],
  };
  if (plan.refusals.length || !options.apply) return { summary, state };
  if (options.confirm !== 'WRITE-NEW-ONLY') throw new Error('CONFIRM_REQUIRED');

  for (const round of plan.createRounds) {
    const result = await api('POST', '/admin/performance/rounds', round);
    if (result.status === 201) summary.written.rounds++;
    else if (result.status === 409) summary.problems.push({ step: 'round', roundNo: round.roundNo, status: 409, note: 'already existed, left alone' });
    else { summary.problems.push({ step: 'round', roundNo: round.roundNo, status: result.status }); return { summary, state }; }
  }
  for (const [roundNo, entries] of Object.entries(plan.scoreWrites)) {
    // Re-read the owners right before writing so a score added in the meantime is never replaced.
    const fresh = await api('GET', '/performance?recentRounds=' + ROUND_WINDOW);
    if (fresh.status !== 200) { summary.problems.push({ step: 'recheck', roundNo, status: fresh.status }); return { summary, state }; }
    const owners = new Set();
    for (const member of fresh.body.members) for (const score of member.scores) if (String(score.roundNo) === roundNo) owners.add(member.memberId);
    const safe = entries.filter((entry) => !owners.has(entry.memberId));
    if (safe.length !== entries.length) summary.problems.push({ step: 'scores', roundNo, note: 'score appeared meanwhile, left alone', count: entries.length - safe.length });
    if (!safe.length) continue;
    const result = await api('PUT', '/admin/performance/rounds/' + roundNo + '/scores', { entries: safe });
    if (result.status === 204) summary.written.scores += safe.length;
    else { summary.problems.push({ step: 'scores', roundNo, status: result.status }); return { summary, state }; }
  }
  const checked = new Set();
  const blocked = new Set();
  for (const write of plan.donationWrites) {
    if (!checked.has(write.memberId)) {
      // Once per member, right before the first write: data that appeared meanwhile blocks that member's snapshots.
      const history = await api('GET', '/performance/members/' + encodeURIComponent(write.memberId) + '/donations');
      if (history.status !== 200) { summary.problems.push({ step: 'donation-recheck', status: history.status }); return { summary, state }; }
      checked.add(write.memberId);
      if ((history.body.latest ? 1 : 0) + history.body.updates.length > 0) {
        blocked.add(write.memberId);
        summary.problems.push({ step: 'donation', memberId: write.memberId, note: 'member gained donation data meanwhile, left alone' });
      }
    }
    if (blocked.has(write.memberId)) continue;
    const result = await api('POST', '/admin/performance/members/' + encodeURIComponent(write.memberId) + '/donations',
      { total: write.total, recordedOn: write.recordedOn });
    if (result.status === 201) summary.written.donationSnapshots++;
    else { summary.problems.push({ step: 'donation', status: result.status }); return { summary, state }; }
  }
  const after = await readState(api, payload);
  summary.after = { rounds: after.rounds.length, scores: after.scores.length,
    donationSnapshots: Object.values(after.donationCounts).reduce((a, b) => a + b, 0) };
  const stored = new Map(after.scores.map((score) => [score.roundNo + '|' + score.memberId, score]));
  const mismatches = [];
  for (const [roundKey, entries] of Object.entries(payload.scores || {})) {
    for (const entry of entries) {
      const found = stored.get(roundKey + '|' + entry.memberId);
      const wanted = entry.kind + ':' + (entry.score ?? '');
      const got = found ? found.kind + ':' + (found.score ?? '') : 'missing';
      if (got !== wanted && !summary.skipped.some((s) => s.kind === 'score' && String(s.roundNo) === roundKey && s.memberId === entry.memberId)) mismatches.push({ roundNo: roundKey, memberId: entry.memberId });
    }
  }
  summary.verifyMismatches = mismatches;
  return { summary, state, after };
}
