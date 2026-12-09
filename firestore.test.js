const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require('@firebase/rules-unit-testing');
const { test, describe, before, after, beforeEach } = require('node:test');
const fs = require('node:fs');

const PROJECT_ID = 'memorybook-rules-test';
const ALICE_UID = 'alice_123';
const BOB_UID = 'bob_456';

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || '127.0.0.1:8085'
).split(':');
const emulatorPort = parseInt(emulatorPortStr, 10);

let testEnv;

function buildValidProfile(uid, ts) {
  return {
    userId: uid,
    displayName: 'Traveler One',
    email: 'traveler@example.com',
    albumCount: 3,
    photoCount: 12,
    createdAt: ts,
    updatedAt: ts,
  };
}

function buildValidAlbum(uid, ts) {
  return {
    userId: uid,
    title: 'PARIS',
    subtitle: '2025 Souvenirs',
    category: 'LOCATION',
    coverStyle: 'BLUSH_PARIS',
    coverPhotoPath: 'drawable://photo_paris_eiffel_1796818730207',
    showCoverArtwork: true,
    yearTag: 2025,
    locationTag: 'Paris',
    lastOpenedSpread: 1,
    pageCount: 4,
    photoCount: 3,
    pagesJson: '[{"pageIndex":0,"layoutType":"FULL_BLEED"}]',
    createdAt: ts,
    updatedAt: ts,
  };
}

function buildValidPhoto(uid, albumId, ts) {
  return {
    userId: uid,
    albumId,
    displayName: 'Eiffel Golden Hour',
    locationName: 'Paris',
    year: 2025,
    takenTimestamp: 1747236600000,
    aspectRatio: 0.75,
    caption: 'Sunset stroll in Paris',
    storagePath: 'drawable://photo_paris_eiffel_1796818730207',
    createdAt: ts,
    updatedAt: ts,
  };
}

describe('MemoryBook 3D Firestore Security Rules', () => {
  before(async () => {
    const rules = fs.readFileSync('./firestore.rules', 'utf8');
    testEnv = await initializeTestEnvironment({
      projectId: PROJECT_ID,
      firestore: {
        rules,
        host: emulatorHost,
        port: emulatorPort,
      },
    });
  });

  after(async () => {
    if (testEnv) {
      await testEnv.cleanup();
    }
  });

  beforeEach(async () => {
    if (testEnv) {
      await testEnv.clearFirestore();
    }
  });

  test('unauthenticated users cannot read or write profiles, albums, or photos', async () => {
    const unauthDb = testEnv.unauthenticatedContext().firestore();
    const ts = new Date(Date.now() - 1000);

    await assertFails(unauthDb.collection('users').doc(ALICE_UID).get());
    await assertFails(
      unauthDb.collection('users').doc(ALICE_UID).set(buildValidProfile(ALICE_UID, ts))
    );
    await assertFails(
      unauthDb
        .collection('users')
        .doc(ALICE_UID)
        .collection('albums')
        .doc('alb1')
        .set(buildValidAlbum(ALICE_UID, ts))
    );
    await assertFails(
      unauthDb
        .collection('users')
        .doc(ALICE_UID)
        .collection('albums')
        .doc('alb1')
        .collection('photos')
        .doc('ph1')
        .set(buildValidPhoto(ALICE_UID, 'alb1', ts))
    );
  });

  test('owner can create, read, update, and delete their profile, album, and photo', async () => {
    const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
    const created = new Date(Date.now() - 5000);
    const updated = new Date(Date.now() - 1000);

    const profileRef = aliceDb.collection('users').doc(ALICE_UID);
    await assertSucceeds(profileRef.set(buildValidProfile(ALICE_UID, created)));
    await assertSucceeds(profileRef.get());
    await assertSucceeds(profileRef.update({ albumCount: 4, updatedAt: updated }));

    const albumRef = profileRef.collection('albums').doc('alb1');
    await assertSucceeds(albumRef.set(buildValidAlbum(ALICE_UID, created)));
    await assertSucceeds(albumRef.get());
    await assertSucceeds(albumRef.update({ lastOpenedSpread: 2, updatedAt: updated }));

    const photoRef = albumRef.collection('photos').doc('ph1');
    await assertSucceeds(photoRef.set(buildValidPhoto(ALICE_UID, 'alb1', created)));
    await assertSucceeds(photoRef.get());
    await assertSucceeds(photoRef.update({ caption: 'Updated Paris caption', updatedAt: updated }));

    await assertSucceeds(photoRef.delete());
    await assertSucceeds(albumRef.delete());
  });

  test('cross-user reads, writes, and userId spoofing are rejected', async () => {
    const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
    const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
    const ts = new Date(Date.now() - 1000);

    await assertSucceeds(
      aliceDb
        .collection('users')
        .doc(ALICE_UID)
        .collection('albums')
        .doc('alb1')
        .set(buildValidAlbum(ALICE_UID, ts))
    );

    await assertFails(
      bobDb.collection('users').doc(ALICE_UID).collection('albums').doc('alb1').get()
    );
    await assertFails(
      bobDb
        .collection('users')
        .doc(ALICE_UID)
        .collection('albums')
        .doc('alb2')
        .set(buildValidAlbum(ALICE_UID, ts))
    );
    await assertFails(
      bobDb
        .collection('users')
        .doc(BOB_UID)
        .collection('albums')
        .doc('alb2')
        .set(buildValidAlbum(ALICE_UID, ts))
    );
  });

  test('schema validation rejects future timestamps, invalid categories, empty titles, extra keys, and mutated createdAt', async () => {
    const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
    const validTs = new Date(Date.now() - 2000);
    const futureTs = new Date(Date.now() + 60000);

    await assertFails(
      aliceDb
        .collection('users')
        .doc(ALICE_UID)
        .collection('albums')
        .doc('bad_future')
        .set(buildValidAlbum(ALICE_UID, futureTs))
    );

    await assertFails(
      aliceDb
        .collection('users')
        .doc(ALICE_UID)
        .collection('albums')
        .doc('bad_cat')
        .set({ ...buildValidAlbum(ALICE_UID, validTs), category: 'INVALID_CAT' })
    );

    await assertFails(
      aliceDb
        .collection('users')
        .doc(ALICE_UID)
        .collection('albums')
        .doc('bad_title')
        .set({ ...buildValidAlbum(ALICE_UID, validTs), title: '' })
    );

    await assertFails(
      aliceDb
        .collection('users')
        .doc(ALICE_UID)
        .collection('albums')
        .doc('bad_extra_id')
        .set({ ...buildValidAlbum(ALICE_UID, validTs), id: 'bad_extra_id' })
    );

    const goodRef = aliceDb.collection('users').doc(ALICE_UID).collection('albums').doc('good1');
    await assertSucceeds(goodRef.set(buildValidAlbum(ALICE_UID, validTs)));
    await assertFails(
      goodRef.update({
        createdAt: new Date(Date.now() - 500),
        updatedAt: new Date(Date.now() - 500),
      })
    );
  });
});
