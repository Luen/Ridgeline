const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_hiker_01";
const BOB_UID = "bob_hiker_02";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validWaypoint(userId, overrides = {}) {
  const ts = new Date(Date.now() - 5000);
  return {
    userId,
    name: "Granite Saddle Camp",
    category: "CAMP",
    latitude: 47.6062,
    longitude: -122.3321,
    elevationMeters: 1842.5,
    notes: "Flat tent pad near meltwater creek",
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

function validTrack(userId, overrides = {}) {
  const ts = new Date(Date.now() - 5000);
  return {
    userId,
    name: "North Ridge Off-Track Loop",
    notes: "Scree descent below 2100m",
    distanceMeters: 11420.5,
    elevationGainMeters: 865.0,
    elevationLossMeters: 840.0,
    minElevationMeters: 1210.0,
    maxElevationMeters: 2075.0,
    durationMillis: 14400000,
    points: [
      { lat: 47.6062, lon: -122.3321, ele: 1210.0, t: 1700000000000 },
      { lat: 47.6110, lon: -122.3280, ele: 1520.0, t: 1700003600000 },
    ],
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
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

test("Unauthenticated users cannot read or write waypoints or tracks", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/waypoints`).get());
  await assertFails(
    unauthDb.doc(`users/${ALICE_UID}/waypoints/wp_1`).set(validWaypoint(ALICE_UID))
  );
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/tracks`).get());
  await assertFails(
    unauthDb.doc(`users/${ALICE_UID}/tracks/tr_1`).set(validTrack(ALICE_UID))
  );
});

test("Owner can create, list, update, and delete own waypoints with Kotlin-aligned payloads", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const wpRef = aliceDb.doc(`users/${ALICE_UID}/waypoints/wp_1`);

  await assertSucceeds(wpRef.set(validWaypoint(ALICE_UID)));
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/waypoints`).get());
  await assertSucceeds(wpRef.get());

  await assertSucceeds(
    wpRef.update({
      name: "Granite Saddle Bivy",
      notes: "Sheltered from NW wind",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(wpRef.delete());
});

test("Waypoints reject ghost fields, @DocumentId id key, bad coordinates, future timestamps, and immutable field mutation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  // Ghost field / shadow write
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/waypoints/wp_ghost`).set(
      validWaypoint(ALICE_UID, { isVerified: true })
    )
  );

  // @DocumentId `id` field forbidden in payload
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/waypoints/wp_id`).set(
      validWaypoint(ALICE_UID, { id: "wp_id" })
    )
  );

  // Out-of-bounds latitude
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/waypoints/wp_lat`).set(
      validWaypoint(ALICE_UID, { latitude: 120.0 })
    )
  );

  // Invalid category
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/waypoints/wp_cat`).set(
      validWaypoint(ALICE_UID, { category: "UNKNOWN_TYPE" })
    )
  );

  // Future timestamp
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/waypoints/wp_future`).set(
      validWaypoint(ALICE_UID, { createdAt: new Date(Date.now() + 60000) })
    )
  );

  // Immutable createdAt mutation on update
  const wpRef = aliceDb.doc(`users/${ALICE_UID}/waypoints/wp_immut`);
  await assertSucceeds(wpRef.set(validWaypoint(ALICE_UID)));
  await assertFails(
    wpRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Owner can create, list, rename, and delete own recorded tracks", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const trRef = aliceDb.doc(`users/${ALICE_UID}/tracks/tr_1`);

  await assertSucceeds(trRef.set(validTrack(ALICE_UID)));
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/tracks`).get());
  await assertSucceeds(
    trRef.update({
      name: "North Ridge Traverse",
      notes: "Clear views from the saddle",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Cannot mutate distanceMeters on update (only name, notes, updatedAt allowed)
  await assertFails(
    trRef.update({
      distanceMeters: 99999.0,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertSucceeds(trRef.delete());
});

test("Cross-user isolation blocks Bob from reading, listing, or modifying Alice's waypoints and tracks", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminDb = ctx.firestore();
    await adminDb.doc(`users/${ALICE_UID}/waypoints/wp_a`).set(validWaypoint(ALICE_UID));
    await adminDb.doc(`users/${ALICE_UID}/tracks/tr_a`).set(validTrack(ALICE_UID));
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.doc(`users/${ALICE_UID}/waypoints/wp_a`).get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/waypoints`).get());
  await assertFails(
    bobDb.doc(`users/${ALICE_UID}/waypoints/wp_a`).update({
      name: "Hijacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(bobDb.doc(`users/${ALICE_UID}/waypoints/wp_a`).delete());

  await assertFails(bobDb.doc(`users/${ALICE_UID}/tracks/tr_a`).get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/tracks`).get());
  await assertFails(bobDb.doc(`users/${ALICE_UID}/tracks/tr_a`).delete());
});
