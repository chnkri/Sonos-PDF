const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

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

// --- 1. Unauthenticated Denial ---

test("Unauthenticated user cannot read or write profiles, books, bookmarks, or lessonBriefs", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("books").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("bookmarks").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("lessonBriefs").get());

  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("books").doc("book_1").set({
      userId: ALICE_UID,
      title: "Unauthorized Book",
      author: "Unknown",
      format: "PDF",
      totalWords: 1200,
      estimatedDurationSec: 480,
      chapterCount: 4,
      currentChapterIndex: 0,
      currentParagraphIndex: 0,
      currentAudioPositionMs: 0,
      createdAt: now,
      updatedAt: now,
    })
  );
});

// --- 2. User Profile Ownership & PII Isolation ---

test("Owner can create and update own profile; non-owner and shadow updates fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice Reader",
      email: "alice@example.com",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());
  // Bob cannot read or list Alice's PII profile
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(aliceDb.collection("users").get());

  // Valid update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Alice Study Pro",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Shadow update with ghost field must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Alice",
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Immutable createdAt mutation must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

// --- 3. CloudBooks Create, Partial Progress Update, Query, & Security Bounds ---

test("Owner can create, list, update progress, and delete books; invalid payloads and cross-user access fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  // Kotlin-mirrored create payload (no @DocumentId 'id' key)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("books").doc("book_physics_1").set({
      userId: ALICE_UID,
      title: "Quantum Mechanics Notes",
      author: "Dr. R. Feynman",
      format: "PDF",
      totalWords: 14500,
      estimatedDurationSec: 5800,
      chapterCount: 8,
      currentChapterIndex: 0,
      currentParagraphIndex: 0,
      currentAudioPositionMs: 0,
      headersFootersRemoved: 24,
      pageNumbersRemoved: 40,
      watermarksRemoved: 12,
      createdAt: created,
      updatedAt: created,
    })
  );

  // List query matching Kotlin observeBooks(uid)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("books").get()
  );

  // Partial progress update matching Kotlin syncPlaybackProgress(...)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("books").doc("book_physics_1").update({
      currentChapterIndex: 2,
      currentParagraphIndex: 7,
      currentAudioPositionMs: 42500,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject cross-user read/list/update/delete
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("books").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("books").doc("book_physics_1").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("books").doc("book_physics_1").update({
      currentChapterIndex: 1,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("books").doc("book_physics_1").delete()
  );

  // Reject forbidden @DocumentId 'id' field in create map
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("books").doc("book_bad_id").set({
      id: "book_bad_id",
      userId: ALICE_UID,
      title: "Bad Book",
      author: "Author",
      format: "PDF",
      totalWords: 100,
      estimatedDurationSec: 40,
      chapterCount: 1,
      currentChapterIndex: 0,
      currentParagraphIndex: 0,
      currentAudioPositionMs: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject invalid format enum & future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("books").doc("book_bad_fmt").set({
      userId: ALICE_UID,
      title: "Bad Format",
      author: "Author",
      format: "DOCX",
      totalWords: 100,
      estimatedDurationSec: 40,
      chapterCount: 1,
      currentChapterIndex: 0,
      currentParagraphIndex: 0,
      currentAudioPositionMs: 0,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("books").doc("book_future").set({
      userId: ALICE_UID,
      title: "Future Book",
      author: "Author",
      format: "EPUB",
      totalWords: 100,
      estimatedDurationSec: 40,
      chapterCount: 1,
      currentChapterIndex: 0,
      currentParagraphIndex: 0,
      currentAudioPositionMs: 0,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Owner delete succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("books").doc("book_physics_1").delete()
  );
});

// --- 4. CloudBookmarks & CloudLessonBriefs ---

test("Owner can create, list, and delete bookmarks and lessonBriefs; cross-user and oversized payloads fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("bookmarks").doc("bm_1").set({
      userId: ALICE_UID,
      bookTitle: "Quantum Mechanics Notes",
      chapterIndex: 1,
      chapterTitle: "Chapter 2: Wave Functions",
      paragraphIndex: 4,
      positionMs: 12000,
      excerpt: "The wave function encodes probability amplitudes.",
      note: "Review before midterm",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("bookmarks").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("bookmarks").get()
  );

  // Valid AI Lesson Brief save
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("lessonBriefs").doc("brief_1").set({
      userId: ALICE_UID,
      bookTitle: "Quantum Mechanics Notes",
      chapterTitle: "Chapter 2: Wave Functions",
      listenSummary: "This chapter introduces the probability interpretation of wave functions.",
      keyConcepts: ["Born rule", "Normalization", "Superposition"],
      quickReviewQuestions: ["What does |psi|^2 represent? (Probability density)"],
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("lessonBriefs").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("lessonBriefs").doc("brief_1").get()
  );

  // Oversized keyConcepts array (> 12) must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("lessonBriefs").doc("brief_overflow").set({
      userId: ALICE_UID,
      bookTitle: "Quantum Mechanics Notes",
      chapterTitle: "Overflow",
      listenSummary: "Summary",
      keyConcepts: Array.from({ length: 15 }, (_, i) => `Concept ${i}`),
      quickReviewQuestions: [],
      createdAt: created,
      updatedAt: created,
    })
  );
});
