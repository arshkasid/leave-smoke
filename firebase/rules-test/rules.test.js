const fs = require('fs');
const { initializeTestEnvironment, assertSucceeds, assertFails } = require('@firebase/rules-unit-testing');
const firebase = require('firebase/compat/app');
require('firebase/compat/firestore');
const FV = firebase.firestore.FieldValue;
const TS = firebase.firestore.Timestamp;
const ts = () => FV.serverTimestamp();
let pass = 0, fail = 0;
async function t(name, p) { try { await p; pass++; console.log('ok   ' + name); } catch (e) { fail++; console.log('FAIL ' + name + ': ' + e.message); } }
const pair = (a, b) => a < b ? `${a}_${b}` : `${b}_${a}`;
const profile = (name) => ({ displayName: name, emoji: '🌱', quitDate: TS.fromMillis(Date.now() - 86400000 * 5), streakStartAt: TS.fromMillis(Date.now() - 86400000 * 3), lastMilestoneId: null, sharing: { streak: true, milestones: true, slips: false, sos: true }, updatedAt: ts() });
const invite = (owner, extra = {}) => Object.assign({ ownerUid: owner, ownerName: 'Al', ownerBuddyCount: 0, expiresAt: TS.fromMillis(Date.now() + 48 * 3600e3), createdAt: ts() }, extra);
async function join(db, me, code, owner, { deleteInvite = true } = {}) {
  const id = pair(me, owner);
  return db.runTransaction(async tx => {
    const inv = await tx.get(db.doc(`invites/${code}`));
    await tx.get(db.doc(`users/${me}`));
    await tx.get(db.doc(`buddyships/${id}`));
    tx.set(db.doc(`buddyships/${id}`), { members: [me, owner].sort(), createdAt: ts(), inviteCode: code });
    if (deleteInvite) tx.delete(db.doc(`invites/${code}`));
  });
}
(async () => {
  const env = await initializeTestEnvironment({ projectId: 'leave-smoke-test', firestore: { rules: fs.readFileSync(require('path').join(__dirname, '..', 'firestore.rules'), 'utf8'), host: '127.0.0.1', port: 8089 } });
  const alice = env.authenticatedContext('alice').firestore();
  const bob = env.authenticatedContext('bob').firestore();
  const carol = env.authenticatedContext('carol').firestore();
  const anon = env.unauthenticatedContext().firestore();
  const P = pair('alice', 'bob');

  await t('alice creates profile', assertSucceeds(alice.doc('profiles/alice').set(profile('Alice'))));
  await t('bob creates profile', assertSucceeds(bob.doc('profiles/bob').set(profile('Bob'))));
  await t('merge update dates to null', assertSucceeds(alice.doc('profiles/alice').set({ quitDate: null, streakStartAt: null, updatedAt: ts() }, { merge: true })));
  await t('profile extra field denied', assertFails(alice.doc('profiles/alice').set({ ...profile('Alice'), journal: 'x' })));
  await t('profile long name denied', assertFails(alice.doc('profiles/alice').set(profile('x'.repeat(41)))));
  await t('profile non-bool sharing denied', assertFails(alice.doc('profiles/alice').set({ ...profile('A'), sharing: { streak: 'yes' } })));
  await t('write other profile denied', assertFails(bob.doc('profiles/alice').set(profile('Hacker'))));
  await t('stranger read profile denied', assertFails(bob.doc('profiles/alice').get()));
  await t('list profiles denied', assertFails(bob.collection('profiles').get()));
  await t('anon read denied', assertFails(anon.doc('profiles/alice').get()));

  await t('alice creates invite', assertSucceeds(alice.doc('invites/ABC234').set(invite('alice'))));
  await t('alice users activeInvite', assertSucceeds(alice.doc('users/alice').set({ activeInvite: 'ABC234' }, { merge: true })));
  await t('invite bad code denied', assertFails(alice.doc('invites/ABC230').set(invite('alice'))));
  await t('invite for other owner denied', assertFails(bob.doc('invites/BBB234').set(invite('alice'))));
  await t('invite long expiry denied', assertFails(alice.doc('invites/CCC234').set(invite('alice', { expiresAt: TS.fromMillis(Date.now() + 5 * 86400e3) }))));
  await t('bob gets invite', assertSucceeds(bob.doc('invites/ABC234').get()));
  await t('bob gets missing invite', assertSucceeds(bob.doc('invites/ZZZ234').get()));
  await t('list invites denied', assertFails(bob.collection('invites').get()));
  await t('bob cannot delete invite outside join', assertFails(bob.doc('invites/ABC234').delete()));
  await t('get not-yet-existing pair', assertSucceeds(bob.doc(`buddyships/${P}`).get()));
  await t('carol get pair denied', assertFails(carol.doc(`buddyships/${P}`).get()));
  await t('join without consuming invite denied', assertFails(join(bob, 'bob', 'ABC234', 'alice', { deleteInvite: false })));
  await t('carol fakes pair with alice w/o invite denied', assertFails(carol.doc(`buddyships/${pair('alice', 'carol')}`).set({ members: ['alice', 'carol'], createdAt: ts(), inviteCode: 'QQQ234' })));
  await t('bob joins', assertSucceeds(join(bob, 'bob', 'ABC234', 'alice')));
  await t('invite consumed', assertSucceeds(bob.doc('invites/ABC234').get().then(s => { if (s.exists) throw new Error('still exists'); })));
  await t('bob reads alice profile', assertSucceeds(bob.doc('profiles/alice').get()));
  await t('carol reads alice profile denied', assertFails(carol.doc('profiles/alice').get()));
  await t('alice lists her buddyships', assertSucceeds(alice.collection('buddyships').where('members', 'array-contains', 'alice').get()));
  await t('alice lists all buddyships denied', assertFails(alice.collection('buddyships').get()));
  await t('buddyship update denied', assertFails(alice.doc(`buddyships/${P}`).update({ members: ['alice', 'carol'] })));

  const ev = (from, extra = {}) => Object.assign({ type: 'cheer', fromUid: from, createdAt: ts(), emoji: '👏' }, extra);
  await t('bob posts cheer', assertSucceeds(bob.collection(`buddyships/${P}/events`).add(ev('bob'))));
  await t('bob posts sos text', assertSucceeds(bob.collection(`buddyships/${P}/events`).add(ev('bob', { type: 'sos', text: "I'm having a craving" }))));
  await t('spoofed fromUid denied', assertFails(bob.collection(`buddyships/${P}/events`).add(ev('alice'))));
  await t('long text denied', assertFails(bob.collection(`buddyships/${P}/events`).add(ev('bob', { type: 'message', text: 'x'.repeat(281) }))));
  await t('bad type denied', assertFails(bob.collection(`buddyships/${P}/events`).add(ev('bob', { type: 'journal' }))));
  await t('extra field denied', assertFails(bob.collection(`buddyships/${P}/events`).add(ev('bob', { journal: 'secret' }))));
  await t('client createdAt denied', assertFails(bob.collection(`buddyships/${P}/events`).add(ev('bob', { createdAt: TS.now() }))));
  await t('alice reads feed', assertSucceeds(alice.collection(`buddyships/${P}/events`).orderBy('createdAt', 'desc').limit(50).get()));
  await t('carol reads feed denied', assertFails(carol.collection(`buddyships/${P}/events`).get()));
  await t('carol posts denied', assertFails(carol.collection(`buddyships/${P}/events`).add(ev('carol'))));

  const R = `buddyships/${P}/reflections/2026-W50`;
  await t('bob answers reflection', assertSucceeds(bob.doc(R).set({ prompt: 'Q?', answers: { bob: 'mine' }, updatedAt: ts() }, { merge: true })));
  await t('alice answers too', assertSucceeds(alice.doc(R).set({ prompt: 'Q?', answers: { alice: 'hers' }, updatedAt: ts() }, { merge: true })));
  await t('alice edits bob answer denied', assertFails(alice.doc(R).set({ prompt: 'Q?', answers: { bob: 'changed' }, updatedAt: ts() }, { merge: true })));
  await t('prompt change denied', assertFails(alice.doc(R).set({ prompt: 'Other', answers: { alice: 'x' }, updatedAt: ts() }, { merge: true })));
  await t('bad week id denied', assertFails(bob.doc(`buddyships/${P}/reflections/week50`).set({ prompt: 'Q', answers: { bob: 'a' }, updatedAt: ts() })));
  await t('carol reads reflection denied', assertFails(carol.doc(R).get()));

  await t('report create', assertSucceeds(alice.collection('reports').add({ reporterUid: 'alice', reportedUid: 'bob', reason: 'Spam', createdAt: ts() })));
  await t('report read denied', assertFails(alice.collection('reports').get()));
  await t('report spoof denied', assertFails(alice.collection('reports').add({ reporterUid: 'bob', reportedUid: 'alice', reason: 'x', createdAt: ts() })));

  // Block: alice blocks bob, removes buddyship (children first), then bob can't rejoin with a new code.
  await t('alice blocks bob', assertSucceeds(alice.doc('users/alice').set({ blocked: FV.arrayUnion('bob') }, { merge: true })));
  await t('bob cannot read alice private doc', assertFails(bob.doc('users/alice').get()));
  const evs = await alice.collection(`buddyships/${P}/events`).get();
  const batch = alice.batch(); evs.docs.forEach(d => batch.delete(d.ref));
  await t('alice deletes events in batch', assertSucceeds(batch.commit()));
  await t('alice deletes reflection', assertSucceeds(alice.doc(R).delete()));
  await t('alice deletes buddyship', assertSucceeds(alice.doc(`buddyships/${P}`).delete()));
  await t('bob loses profile access', assertFails(bob.doc('profiles/alice').get()));
  await t('alice new invite', assertSucceeds(alice.doc('invites/DEF234').set(invite('alice', { ownerBuddyCount: 0 }))));
  await t('blocked bob cannot rejoin', assertFails(join(bob, 'bob', 'DEF234', 'alice')));
  await t('carol can join', assertSucceeds(join(carol, 'carol', 'DEF234', 'alice')));
  await t('expired invite', assertSucceeds(env.withSecurityRulesDisabled(c => c.firestore().doc('invites/EXP234').set({ ownerUid: 'bob', ownerName: 'Bob', ownerBuddyCount: 0, expiresAt: TS.fromMillis(Date.now() - 1000), createdAt: TS.now() }))));
  await t('join expired denied', assertFails(join(carol, 'carol', 'EXP234', 'bob')));
  await t('owner deletes own invite', assertSucceeds(env.withSecurityRulesDisabled(() => null).then(() => bob.doc('invites/EXP234').delete())));
  await t('delete own profile', assertSucceeds(bob.doc('profiles/bob').delete()));
  await t('delete own users doc', assertSucceeds(alice.doc('users/alice').delete()));
  await env.cleanup();
  console.log(`\n${pass} passed, ${fail} failed`);
  process.exit(fail ? 1 : 0);
})().catch(e => { console.error(e); process.exit(2); });
