const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_host_123";
const BOB_UID = "bob_client_456";
const CHARLIE_UID = "charlie_outsider_789";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(offsetMs = 1000) {
  return new Date(Date.now() - offsetMs);
}

function makeRoomPayload(hostUid, overrides = {}) {
  const now = pastDate(5000);
  return {
    roomCode: "SKY482",
    hostUid,
    hostName: "Pilot-Alice",
    publicRoom: true,
    phase: "LOBBY",
    arenaId: 0,
    gameModeId: 0,
    durationSec: 300,
    scoreLimit: 15,
    botCount: 3,
    botDifficultyId: 1,
    tickRate: 30,
    snapshotRate: 15,
    maxHumans: 8,
    humanCount: 1,
    memberUids: [hostUid],
    createdAt: now,
    updatedAt: now,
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

test("Unauthenticated user: denied across all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("online_rooms").where("publicRoom", "==", true).get());
  await assertFails(
    unauthDb.collection("online_rooms").doc("SKY482").set(makeRoomPayload(ALICE_UID))
  );
});

test("User profile: owner CRUD succeeds, cross-user & ghost fields fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate(10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      nickname: "AceAlice",
      selectedAircraftId: 0,
      matchesPlayed: 0,
      totalEliminations: 0,
      wins: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      nickname: "AceAlice2",
      matchesPlayed: 1,
      totalEliminations: 4,
      wins: 1,
      updatedAt: pastDate(1000),
    })
  );

  // Cross-user read & write rejected
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({ nickname: "Hijacked", updatedAt: pastDate(500) })
  );

  // Ghost field & future timestamp rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      nickname: "FutureAce",
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Online rooms: host create, public query, client join/leave, terminal lock", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Host creates room SKY482
  await assertSucceeds(
    aliceDb.collection("online_rooms").doc("SKY482").set(makeRoomPayload(ALICE_UID))
  );

  // Unfiltered list fails; filtered public query succeeds
  await assertFails(bobDb.collection("online_rooms").get());
  await assertSucceeds(
    bobDb.collection("online_rooms").where("publicRoom", "==", true).where("phase", "==", "LOBBY").get()
  );

  // Bob joins room SKY482 cleanly
  await assertSucceeds(
    bobDb.collection("online_rooms").doc("SKY482").update({
      memberUids: [ALICE_UID, BOB_UID],
      humanCount: 2,
      updatedAt: pastDate(500),
    })
  );

  // Bob cannot hijack hostUid or mutate arenaId
  await assertFails(
    bobDb.collection("online_rooms").doc("SKY482").update({
      arenaId: 3,
      updatedAt: pastDate(400),
    })
  );

  // Bob leaves room SKY482 cleanly
  await assertSucceeds(
    bobDb.collection("online_rooms").doc("SKY482").update({
      memberUids: [ALICE_UID],
      humanCount: 1,
      updatedAt: pastDate(300),
    })
  );

  // Host closes room -> terminal state prevents subsequent updates
  await assertSucceeds(
    aliceDb.collection("online_rooms").doc("SKY482").update({
      phase: "CLOSED",
      updatedAt: pastDate(200),
    })
  );
  await assertFails(
    aliceDb.collection("online_rooms").doc("SKY482").update({
      phase: "LOBBY",
      updatedAt: pastDate(100),
    })
  );
});

test("Subcollections: players, inputs, and state enforce membership and host authority", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const roomRef = aliceDb.collection("online_rooms").doc("SKY482");

  await assertSucceeds(roomRef.set(makeRoomPayload(ALICE_UID)));
  await assertSucceeds(
    bobDb.collection("online_rooms").doc("SKY482").update({
      memberUids: [ALICE_UID, BOB_UID],
      humanCount: 2,
      updatedAt: pastDate(1000),
    })
  );

  const created = pastDate(2000);
  // Bob creates own player slot; Charlie (outsider) fails
  await assertSucceeds(
    bobDb.collection("online_rooms").doc("SKY482").collection("players").doc(BOB_UID).set({
      playerUid: BOB_UID,
      hostUid: ALICE_UID,
      name: "Pilot-Bob",
      aircraftId: 2,
      team: 1,
      ready: true,
      assignedPlayerId: 0,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    charlieDb.collection("online_rooms").doc("SKY482").collection("players").doc(CHARLIE_UID).set({
      playerUid: CHARLIE_UID,
      hostUid: ALICE_UID,
      name: "Intruder",
      aircraftId: 0,
      team: 0,
      ready: true,
      assignedPlayerId: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Host assigns assignedPlayerId = 2 to Bob; Host lists players with hostUid filter
  await assertSucceeds(
    roomRef.collection("players").doc(BOB_UID).update({
      assignedPlayerId: 2,
      updatedAt: pastDate(500),
    })
  );
  await assertSucceeds(
    roomRef.collection("players").where("hostUid", "==", ALICE_UID).get()
  );

  // Bob writes input; Host queries inputs; Charlie cannot read inputs
  await assertSucceeds(
    bobDb.collection("online_rooms").doc("SKY482").collection("inputs").doc(BOB_UID).set({
      playerUid: BOB_UID,
      hostUid: ALICE_UID,
      seq: 1,
      moveX: 0.5,
      moveY: -0.25,
      aimX: 1.0,
      aimY: 0.0,
      firing: true,
      boostPressed: false,
      abilityPressed: false,
      autoAim: false,
      clientTimeMs: Date.now(),
      updatedAt: pastDate(400),
    })
  );
  await assertSucceeds(
    roomRef.collection("inputs").where("hostUid", "==", ALICE_UID).get()
  );
  await assertFails(
    charlieDb.collection("online_rooms").doc("SKY482").collection("inputs").doc(BOB_UID).get()
  );

  // Host writes world state payloadB64; Bob reads; Bob cannot write; Charlie cannot read
  const sampleB64 = Buffer.from([1, 2, 3, 4, 5]).toString("base64");
  await assertSucceeds(
    roomRef.collection("state").doc("world").set({
      kind: "WORLD",
      hostUid: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      tick: 12,
      payloadB64: sampleB64,
      updatedAt: pastDate(200),
    })
  );
  await assertSucceeds(
    bobDb.collection("online_rooms").doc("SKY482").collection("state").doc("world").get()
  );
  await assertFails(
    bobDb.collection("online_rooms").doc("SKY482").collection("state").doc("world").set({
      kind: "WORLD",
      hostUid: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      tick: 13,
      payloadB64: sampleB64,
      updatedAt: pastDate(100),
    })
  );
  await assertFails(
    charlieDb.collection("online_rooms").doc("SKY482").collection("state").doc("world").get()
  );
});
