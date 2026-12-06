import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import { after, before, beforeEach, test } from "node:test";
import {
  assertFails,
  assertSucceeds,
  initializeTestEnvironment,
} from "@firebase/rules-unit-testing";
import {
  collection,
  deleteDoc,
  doc,
  getDoc,
  getDocs,
  serverTimestamp,
  setDoc,
  updateDoc,
} from "firebase/firestore";

const projectId = "demo-dost";
const rules = await readFile(new URL("../../firestore.rules", import.meta.url), "utf8");
let testEnv;

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId,
    firestore: { rules },
  });
});

after(async () => {
  await testEnv?.cleanup();
});

beforeEach(async () => {
  await testEnv.clearFirestore();
});

function user(uid) {
  return testEnv.authenticatedContext(uid, {
    dostAgeCohort: "adult",
    dostAgeEligible: true,
    dostAgeEligibleUntil: Math.floor(Date.now() / 1000) + 3600,
  }).firestore();
}

function teenUser(uid) {
  return testEnv.authenticatedContext(uid, {
    dostAgeCohort: "teen",
  }).firestore();
}

function unverifiedUser(uid) {
  return testEnv.authenticatedContext(uid).firestore();
}

function post({
  authorUid = "alice",
  audience = "public",
  circleUids = [authorUid],
  media = [],
  totalMediaBytes = 0,
  status = "published",
} = {}) {
  return {
    authorUid,
    authorDisplayName: "Dost user",
    audience,
    circleUids,
    text: "Hello 🌱 https://example.com",
    media,
    totalMediaBytes,
    status,
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  };
}

async function seedMutualCircleContacts(firstUid, secondUid) {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    for (const uid of [firstUid, secondUid]) {
      await setDoc(doc(db, "circleProfiles", uid), {
        uid,
        ageCohort: "adult",
      });
    }
    await setDoc(doc(db, "circleContacts", firstUid, "contacts", secondUid), {
      status: "accepted",
    });
    await setDoc(doc(db, "circleContacts", secondUid, "contacts", firstUid), {
      status: "accepted",
    });
  });
}

test("teens can use Circle posts only; unverified and teen users cannot access Public posts", async () => {
  const teen = teenUser("teen");
  const adult = user("adult");
  const adultWithoutEligibility = testEnv.authenticatedContext("adult-no-eligibility", {
    dostAgeCohort: "adult",
  }).firestore();
  const unverified = unverifiedUser("unverified");
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await setDoc(doc(db, "posts", "public"), post({ authorUid: "adult" }));
    await setDoc(doc(db, "posts", "circle"), post({
      authorUid: "teen",
      audience: "circle",
      circleUids: ["teen"],
    }));
  });

  await assertFails(setDoc(doc(teen, "posts", "teen-public"), post({ authorUid: "teen" })));
  await assertSucceeds(setDoc(doc(teen, "posts", "teen-circle"), post({
    authorUid: "teen",
    audience: "circle",
    circleUids: ["teen"],
  })));
  await assertSucceeds(getDoc(doc(teen, "posts", "circle")));
  await assertFails(getDoc(doc(teen, "posts", "public")));
  await assertSucceeds(getDoc(doc(adult, "posts", "public")));
  await assertFails(setDoc(doc(adultWithoutEligibility, "posts", "adult-public"), post({
    authorUid: "adult-no-eligibility",
  })));
  await assertSucceeds(setDoc(doc(adultWithoutEligibility, "posts", "adult-circle"), post({
    authorUid: "adult-no-eligibility",
    audience: "circle",
    circleUids: ["adult-no-eligibility"],
  })));
  await assertFails(setDoc(doc(unverified, "posts", "unverified-circle"), post({
    authorUid: "unverified",
    audience: "circle",
    circleUids: ["unverified"],
  })));
  await assertFails(getDoc(doc(unverified, "posts", "circle")));
  await assertFails(getDoc(doc(unverified, "posts", "public")));
});

test("posts require sign-in, and only the server can publish a media post", async () => {
  const anonymous = testEnv.unauthenticatedContext().firestore();
  const alice = user("alice");
  await assertFails(setDoc(doc(anonymous, "posts", "text"), post()));
  await assertSucceeds(getDoc(doc(alice, "posts", "missing")));
  await assertSucceeds(setDoc(doc(alice, "posts", "text"), post()));
  await assertFails(setDoc(doc(alice, "posts", "media"), post({
    media: [{ assetId: "asset-1", mediaType: "image", mimeType: "image/png", sizeBytes: 10 }],
    totalMediaBytes: 10,
  })));
  await assertSucceeds(setDoc(doc(alice, "posts", "uploading"), post({
    media: [{ assetId: "asset-1", mediaType: "image", mimeType: "image/png", sizeBytes: 10 }],
    totalMediaBytes: 10,
    status: "uploading",
  })));
  await assertFails(updateDoc(doc(alice, "posts", "uploading"), { status: "published" }));
});

test("Circle posts require a current mutual accepted contact and cannot be read after blocking", async () => {
  await seedMutualCircleContacts("alice", "bob");
  const alice = user("alice");
  const bob = user("bob");
  const stranger = user("mallory");
  await assertSucceeds(setDoc(doc(alice, "posts", "circle"), post({
    audience: "circle",
    circleUids: ["alice", "bob"],
  })));
  await assertSucceeds(getDoc(doc(bob, "posts", "circle")));
  await assertFails(getDoc(doc(stranger, "posts", "circle")));

  await testEnv.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), "peopleBlocks", "alice", "blockedUsers", "bob"), {
      createdAt: new Date(),
    });
  });
  await assertFails(getDoc(doc(bob, "posts", "circle")));
});

test("public posts are hidden from blocked users and authors cannot change audience", async () => {
  const alice = user("alice");
  const bob = user("bob");
  await assertSucceeds(setDoc(doc(alice, "posts", "public"), post()));
  await assertSucceeds(getDoc(doc(bob, "posts", "public")));
  await assertFails(getDocs(collection(bob, "posts")));
  await assertSucceeds(updateDoc(doc(alice, "posts", "public"), {
    text: "Updated post text",
    updatedAt: serverTimestamp(),
  }));
  await assertFails(updateDoc(doc(alice, "posts", "public"), { audience: "circle" }));
  await assertFails(deleteDoc(doc(alice, "posts", "public")));

  await testEnv.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), "peopleBlocks", "bob", "blockedUsers", "alice"), {
      createdAt: new Date(),
    });
  });
  await assertFails(getDoc(doc(bob, "posts", "public")));
});

test("a user can block a Public author who is not a Circle contact", async () => {
  const alice = user("alice");
  const bob = user("bob");
  await assertSucceeds(setDoc(doc(alice, "posts", "public-block"), post()));
  await assertSucceeds(setDoc(doc(bob, "peopleBlocks", "bob", "blockedUsers", "alice"), {
    createdAt: serverTimestamp(),
  }));
  await assertFails(getDoc(doc(bob, "posts", "public-block")));
});

test("manually removed posts are inaccessible even to their author", async () => {
  const alice = user("alice");
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), "posts", "removed"), post({
      status: "removed",
    }));
  });
  await assertFails(getDoc(doc(alice, "posts", "removed")));
});

test("comments, likes, bookmarks, mutes, and reports are scoped to signed-in users", async () => {
  const alice = user("alice");
  const bob = user("bob");
  const outsider = user("mallory");
  await assertSucceeds(setDoc(doc(alice, "posts", "public"), post()));

  const comment = doc(bob, "posts", "public", "comments", "comment-1");
  const commentData = {
    authorUid: "bob",
    authorDisplayName: "Dost user",
    text: "Nice post 👋",
    mentionUids: [],
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  };
  await assertFails(setDoc(comment, commentData));
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), "posts", "public", "comments", "comment-1"), {
      ...commentData,
      createdAt: new Date(),
      updatedAt: new Date(),
    });
  });
  await assertSucceeds(updateDoc(comment, {
    text: "Edited comment",
    updatedAt: serverTimestamp(),
  }));
  await assertFails(updateDoc(comment, {
    mentionUids: ["mallory"],
    updatedAt: serverTimestamp(),
  }));
  await assertFails(deleteDoc(doc(outsider, "posts", "public", "comments", "comment-1")));
  await assertSucceeds(setDoc(doc(bob, "posts", "public", "likes", "bob"), {
    authorUid: "bob",
    createdAt: serverTimestamp(),
  }));
  await assertFails(setDoc(doc(bob, "postBookmarks", "bob", "items", "public"), {
    postId: "public",
    postAuthorUid: "mallory",
    createdAt: serverTimestamp(),
  }));
  await assertSucceeds(setDoc(doc(bob, "postBookmarks", "bob", "items", "public"), {
    postId: "public",
    postAuthorUid: "alice",
    createdAt: serverTimestamp(),
  }));
  await assertSucceeds(setDoc(doc(bob, "postMutes", "bob", "authors", "alice"), {
    createdAt: serverTimestamp(),
  }));

  await assertSucceeds(setDoc(doc(bob, "postReports", "report-1"), {
    reporterUid: "bob",
    targetUid: "alice",
    postId: "public",
    reason: "Spam",
    status: "open",
    createdAt: serverTimestamp(),
  }));
  await assertFails(getDoc(doc(bob, "postReports", "report-1")));
});
