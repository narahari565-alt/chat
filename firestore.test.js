const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";
const CHARLIE_UID = "charlie_uid_789";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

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

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("directory").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("chats").where("memberUids", "array-contains", ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Hacker",
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("User profile: owner create, partial update, cross-user isolation, and ghost-field rejection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  // Valid create
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      phoneNumber: "+919876543210",
      phoneHash: "a1b2c3d4e5f6",
      chatHandle: "alice_sync",
      bio: "Always online",
      statusText: "Building ChatSync",
      statusEmoji: "✨",
      avatarColorHex: "#00E5B8",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Valid partial update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      statusText: "Available",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject createdAt mutation
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Bob",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Cross-user read & write blocked
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hijacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Directory & exact-match lookups: single doc get allowed, blanket list denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("directory").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      chatHandle: "alice_sync",
      avatarColorHex: "#00E5B8",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("phone_lookup").doc("hash_9876543210").set({
      userId: ALICE_UID,
      displayName: "Alice",
      avatarColorHex: "#00E5B8",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("handle_lookup").doc("alice_sync").set({
      userId: ALICE_UID,
      displayName: "Alice",
      avatarColorHex: "#00E5B8",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob can get single doc when he knows ID/hash
  await assertSucceeds(bobDb.collection("directory").doc(ALICE_UID).get());
  await assertSucceeds(bobDb.collection("phone_lookup").doc("hash_9876543210").get());
  await assertSucceeds(bobDb.collection("handle_lookup").doc("alice_sync").get());

  // Blanket list denied on all three
  await assertFails(bobDb.collection("directory").get());
  await assertFails(bobDb.collection("phone_lookup").get());
  await assertFails(bobDb.collection("handle_lookup").get());

  // Bob cannot overwrite Alice's lookup entry
  await assertFails(
    bobDb.collection("phone_lookup").doc("hash_9876543210").update({
      displayName: "Bob",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Chats & Messages: member access, filtered queries, non-member denial, and video chunks", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = new Date(Date.now() - 5000);
  const chatId = "dm_alice_bob";

  // Alice creates DM with Bob
  await assertSucceeds(
    aliceDb.collection("chats").doc(chatId).set({
      type: "direct",
      title: "",
      avatarColorHex: "#4DA6FF",
      createdBy: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      memberNames: { [ALICE_UID]: "Alice", [BOB_UID]: "Bob" },
      lastMessageText: "Hey Bob!",
      lastMessageType: "text",
      lastMessageSenderId: ALICE_UID,
      lastMessageAt: now,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Filtered query matching Kotlin ChatRepository succeeds for members
  await assertSucceeds(
    bobDb.collection("chats").where("memberUids", "array-contains", BOB_UID).get()
  );

  // Unfiltered query on chats fails
  await assertFails(aliceDb.collection("chats").get());

  // Non-member Charlie cannot read chat
  await assertFails(charlieDb.collection("chats").doc(chatId).get());

  // Member Bob sends a message and updates lastMessage metadata
  const msgId = "msg_001";
  await assertSucceeds(
    bobDb.collection("chats").doc(chatId).collection("messages").doc(msgId).set({
      chatId,
      senderId: BOB_UID,
      senderName: "Bob",
      type: "text",
      text: "Hello Alice!",
      mediaDurationMs: 0,
      mediaChunkCount: 0,
      memberUids: [ALICE_UID, BOB_UID],
      createdAt: new Date(Date.now() - 2000),
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  await assertSucceeds(
    bobDb.collection("chats").doc(chatId).update({
      lastMessageText: "Hello Alice!",
      lastMessageType: "text",
      lastMessageSenderId: BOB_UID,
      lastMessageAt: new Date(Date.now() - 2000),
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // Filtered message query succeeds for Alice
  await assertSucceeds(
    aliceDb
      .collection("chats")
      .doc(chatId)
      .collection("messages")
      .where("memberUids", "array-contains", ALICE_UID)
      .get()
  );

  // Unfiltered message query fails
  await assertFails(
    aliceDb.collection("chats").doc(chatId).collection("messages").get()
  );

  // Non-member Charlie cannot send message into chat
  await assertFails(
    charlieDb.collection("chats").doc(chatId).collection("messages").doc("msg_bad").set({
      chatId,
      senderId: CHARLIE_UID,
      senderName: "Charlie",
      type: "text",
      text: "Intrusion",
      mediaDurationMs: 0,
      mediaChunkCount: 0,
      memberUids: [ALICE_UID, BOB_UID, CHARLIE_UID],
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Video chunk write & read by members
  const videoMsgId = "msg_video_001";
  await assertSucceeds(
    aliceDb
      .collection("chats")
      .doc(chatId)
      .collection("messages")
      .doc(videoMsgId)
      .collection("chunks")
      .doc("chunk_0")
      .set({
        index: 0,
        dataBase64: "AAAAIGZ0eXBpc29t",
        senderId: ALICE_UID,
        memberUids: [ALICE_UID, BOB_UID],
        createdAt: new Date(Date.now() - 1000),
      })
  );

  await assertSucceeds(
    bobDb
      .collection("chats")
      .doc(chatId)
      .collection("messages")
      .doc(videoMsgId)
      .collection("chunks")
      .where("memberUids", "array-contains", BOB_UID)
      .get()
  );

  await assertFails(
    charlieDb
      .collection("chats")
      .doc(chatId)
      .collection("messages")
      .doc(videoMsgId)
      .collection("chunks")
      .get()
  );

  await assertFails(
    charlieDb
      .collection("chats")
      .doc(chatId)
      .collection("messages")
      .doc(videoMsgId)
      .collection("chunks")
      .where("memberUids", "array-contains", ALICE_UID)
      .get()
  );
});
