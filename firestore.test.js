const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_parent_1";
const BOB_UID = "bob_parent_2";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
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

test("Unauthenticated user cannot read or write profiles or books", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 2000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("books").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("books").doc("book_1").set({
      userId: ALICE_UID,
      title: "Küçük Prens",
      pages: 112,
      readDate: "2026-12-20",
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Owner can create, read, list (including empty), update, and delete books", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const booksRef = aliceDb.collection("users").doc(ALICE_UID).collection("books");

  // Empty subcollection list succeeds
  await assertSucceeds(booksRef.get());

  const created = new Date(Date.now() - 10000);
  const updated = new Date(Date.now() - 1000);

  // Create without optional notes and without @DocumentId "id"
  await assertSucceeds(
    booksRef.doc("book_1").set({
      userId: ALICE_UID,
      title: "Küçük Prens",
      pages: 112,
      readDate: "2026-12-20",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Create with optional notes
  await assertSucceeds(
    booksRef.doc("book_2").set({
      userId: ALICE_UID,
      title: "Şeker Portakalı",
      pages: 184,
      readDate: "2026-12-25",
      notes: "Çok beğenerek okudu",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Query ordered by readDate descending (matches LibraryRepository)
  await assertSucceeds(booksRef.orderBy("readDate", "desc").get());

  // Partial update preserves createdAt and userId
  await assertSucceeds(
    booksRef.doc("book_1").update({
      title: "Küçük Prens (Resimli)",
      pages: 120,
      readDate: "2026-12-21",
      notes: "Harika bir hikaye",
      updatedAt: updated,
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    booksRef.doc("book_1").update({
      createdAt: updated,
      updatedAt: updated,
    })
  );

  // Reject shadow/ghost field or @DocumentId "id" key
  await assertFails(
    booksRef.doc("book_3").set({
      id: "book_3",
      userId: ALICE_UID,
      title: "İzinsiz Alan",
      pages: 50,
      readDate: "2026-12-22",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Delete succeeds
  await assertSucceeds(booksRef.doc("book_1").delete());
});

test("Validation blocks invalid book values and future timestamps", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const booksRef = aliceDb.collection("users").doc(ALICE_UID).collection("books");
  const now = new Date(Date.now() - 2000);
  const future = new Date(Date.now() + 60000);

  // Empty title
  await assertFails(
    booksRef.doc("bad_1").set({
      userId: ALICE_UID,
      title: "",
      pages: 50,
      readDate: "2026-12-20",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Zero/negative pages
  await assertFails(
    booksRef.doc("bad_2").set({
      userId: ALICE_UID,
      title: "Test",
      pages: 0,
      readDate: "2026-12-20",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bad date format
  await assertFails(
    booksRef.doc("bad_3").set({
      userId: ALICE_UID,
      title: "Test",
      pages: 45,
      readDate: "20.12.2026",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Tampered future timestamp
  await assertFails(
    booksRef.doc("bad_4").set({
      userId: ALICE_UID,
      title: "Test",
      pages: 45,
      readDate: "2026-12-20",
      createdAt: future,
      updatedAt: future,
    })
  );

  // Explicit null optional field rejected
  await assertFails(
    booksRef.doc("bad_5").set({
      userId: ALICE_UID,
      title: "Test",
      pages: 45,
      readDate: "2026-12-20",
      notes: null,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Cross-user isolation blocks Alice from accessing Bob's profile or books", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const bobRef = context.firestore().collection("users").doc(BOB_UID);
    const ts = new Date(Date.now() - 10000);
    await bobRef.set({
      userId: BOB_UID,
      studentName: "Ayşe Yılmaz",
      createdAt: ts,
      updatedAt: ts,
    });
    await bobRef.collection("books").doc("bob_book").set({
      userId: BOB_UID,
      title: "Bob Kitabı",
      pages: 80,
      readDate: "2026-12-10",
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("books").get());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("books").doc("bob_book").get()
  );
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("books").doc("bob_book").delete()
  );
});

test("Owner can create and update user profile studentName", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const profileRef = aliceDb.collection("users").doc(ALICE_UID);
  const created = new Date(Date.now() - 5000);
  const updated = new Date(Date.now() - 1000);

  await assertSucceeds(
    profileRef.set({
      userId: ALICE_UID,
      studentName: "Elif Demir",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(profileRef.get());
  await assertSucceeds(
    profileRef.update({
      studentName: "Elif Yılmaz",
      updatedAt: updated,
    })
  );
  // Cannot list all users
  await assertFails(aliceDb.collection("users").get());
  // Cannot inject extra field
  await assertFails(
    profileRef.update({
      role: "admin",
      updatedAt: updated,
    })
  );
});
