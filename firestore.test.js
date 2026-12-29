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

function pastDate(offsetMs = 5000) {
  return new Date(Date.now() - offsetMs);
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

test("Unauthenticated user: denied all reads and writes", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("customers").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("customers").doc("1001").set({
      name: "Unauthorized",
      phone: "01700000000",
      address: "",
      openingBalance: 0,
      currentBalance: 0,
      localCreatedAt: 1700000000000,
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );
});

test("UserProfile: owner create/get/update succeeds; list, spoofing & cross-user fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate(10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      email: "alice@gmail.com",
      displayName: "Alice Enterprise",
      shopName: "Dragon Enterprise",
      shopPhone: "01711223344",
      shopAddress: "Dhaka",
      darkMode: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());
  await assertFails(aliceDb.collection("users").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      shopName: "Hijacked",
      updatedAt: pastDate(1000),
    })
  );

  // Partial shop settings update succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      shopName: "Business Management",
      shopPhone: "01800000000",
      shopAddress: "Mirpur",
      updatedAt: pastDate(1000),
    })
  );

  // Partial custom theme update succeeds, invalid hex fails
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      themePrimaryHex: "#1565C0",
      themeSecondaryHex: "#1E88E5",
      themeAccentHex: "#0D47A1",
      themeBgHex: "#EFF6FF",
      themePhotoOpacity: 0.35,
      themePhotoTarget: "BOTH",
      updatedAt: pastDate(900),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      themePrimaryHex: "not-a-hex",
      themePhotoTarget: "BOTH",
      updatedAt: pastDate(800),
    })
  );

  // Ghost field & userId spoofing rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      email: "alice@gmail.com",
      displayName: "Alice",
      shopName: "Spoof",
      shopPhone: "",
      shopAddress: "",
      darkMode: false,
      createdAt: created,
      updatedAt: created,
    })
  );
});

test("Customers & LedgerEntries: empty list, CRUD, partial update, cross-user & timestamp bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate(15000);

  // Empty subcollection list must succeed
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("customers").get()
  );

  // Create customer (no @DocumentId `id` field, omit null promisedPayDateMillis)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("customers").doc("1700000001001").set({
      name: "করিম স্টোর",
      phone: "01711000111",
      address: "ঢাকা",
      openingBalance: 500,
      currentBalance: 500,
      localCreatedAt: 1700000001000,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject extra `id` field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("customers").doc("1700000001002").set({
      id: "1700000001002",
      name: "Ghost Id",
      phone: "017",
      address: "",
      openingBalance: 0,
      currentBalance: 0,
      localCreatedAt: 1700000001000,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("customers").doc("1700000001003").set({
      name: "Future",
      phone: "017",
      address: "",
      openingBalance: 0,
      currentBalance: 0,
      localCreatedAt: 1700000001000,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Partial update on promisedPayDateMillis and currentBalance
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("customers").doc("1700000001001").update({
      currentBalance: 1200.5,
      updatedAt: pastDate(2000),
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("customers").doc("1700000001001").update({
      promisedPayDateMillis: 1799000000000,
      updatedAt: pastDate(1000),
    })
  );

  // Ledger entry create & update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("ledgerEntries").doc("1700000002001").set({
      customerId: 1700000001001,
      type: "SALE",
      saleAmount: 700.5,
      depositAmount: 0,
      balanceAfter: 1200.5,
      description: "নগদ ও বাকি বিক্রয়",
      paymentMethod: "নগদ",
      txTimestamp: 1700000002000,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Cross-user access denied
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("customers").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("customers").doc("1700000001001").delete()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("ledgerEntries").doc("1700000002001").get()
  );
});

test("Products, CatalogTags, Suppliers, Purchases, Sales & Orders (including terminal status lock)", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = pastDate(10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("catalogTags").doc("101").set({
      kind: "CATEGORY",
      name: "ইলেকট্রনিক্স",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("products").doc("201").set({
      name: "রাইস কুকার",
      category: "ইলেকট্রনিক্স",
      brand: "ওয়ালটন",
      stockUnit: "পিস",
      purchasePrice: 1800,
      sellingPrice: 2250,
      stock: 15,
      details: "১.৮ লিটার",
      photoData: "ZmFrZV9pbWFnZV9kYXRh",
      localUpdatedAt: 1700000000000,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("products").doc("202").set({
      name: "অতিরিক্ত বড় ছবি",
      category: "ইলেকট্রনিক্স",
      brand: "ওয়ালটন",
      stockUnit: "পিস",
      purchasePrice: 100,
      sellingPrice: 120,
      stock: 1,
      details: "",
      photoData: "a".repeat(150001),
      localUpdatedAt: 1700000000000,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("suppliers").doc("301").set({
      name: "রহিম ট্রেডার্স",
      entityType: "COMPANY",
      companyName: "রহিম লিঃ",
      phone: "01800000000",
      address: "চট্টগ্রাম",
      category: "হোলসেল",
      notes: "",
      receivableAmount: 0,
      payableAmount: 5000,
      localCreatedAt: 1700000000000,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("supplierTransactions").doc("302").set({
      supplierId: 301,
      direction: "DEBO",
      amount: 5000,
      description: "মাল ক্রয়",
      txTimestamp: 1700000001000,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("purchases").doc("401").set({
      productId: 201,
      productName: "রাইস কুকার",
      supplierName: "রহিম ট্রেডার্স",
      quantity: 5,
      unitCost: 1800,
      totalCost: 9000,
      note: "নতুন স্টক",
      txTimestamp: 1700000002000,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("sales").doc("501").set({
      invoiceNo: "INV-00001",
      customerId: 1700000001001,
      customerName: "করিম স্টোর",
      customerPhone: "01711000111",
      walkIn: false,
      subtotal: 2250,
      discount: 50,
      grandTotal: 2200,
      paidAmount: 2000,
      dueAmount: 200,
      itemsSummary: "রাইস কুকার (১ পিস)",
      itemsJson: "[]",
      txTimestamp: 1700000003000,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Order lifecycle: PENDING -> DELIVERED works; DELIVERED -> PENDING rejected
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("orders").doc("601").set({
      orderNo: "ORD-00001",
      customerName: "করিম স্টোর",
      customerPhone: "01711000111",
      deliveryAddress: "ঢাকা",
      deliveryDateMillis: 1700086400000,
      status: "PENDING",
      totalAmount: 2250,
      itemsSummary: "রাইস কুকার (১ পিস)",
      itemsJson: "[]",
      notes: "",
      localCreatedAt: 1700000000000,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("orders").doc("601").update({
      status: "DELIVERED",
      deliveredAt: 1700050000000,
      updatedAt: pastDate(2000),
    })
  );

  // Reverting DELIVERED back to PENDING must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("orders").doc("601").update({
      status: "PENDING",
      updatedAt: pastDate(1000),
    })
  );
});

test("Staff, Attendance, Advances, Notes & Notifications: owner CRUD succeeds; invalid doc IDs fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = pastDate(10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("staff").doc("701").set({
      name: "জামাল",
      role: "বিক্রয়কর্মী",
      phone: "01900000000",
      monthlySalary: 12000,
      joinedAt: 1700000000000,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("staffAttendance").doc("702").set({
      staffId: 701,
      dateKey: "2026-11-28",
      status: "PRESENT",
      reason: "",
      txTimestamp: 1700000001000,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("staffAttendance").doc("704").set({
      staffId: 701,
      dateKey: "2026-11-29",
      status: "HALF_DAY",
      reason: "দুপুরের পর ছুটি",
      txTimestamp: 1700000001500,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("staffAttendance").doc("705").set({
      staffId: 701,
      dateKey: "2026-11-30",
      status: "INVALID_STATUS",
      reason: "",
      txTimestamp: 1700000001600,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("staffAdvances").doc("703").set({
      staffId: 701,
      amount: 1000,
      note: "অগ্রিম",
      txTimestamp: 1700000002000,
      sheetYearMonth: "2026-11",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("staffAdvances").doc("703").update({
      amount: 1500,
      note: "পরিবর্তিত অগ্রিম",
      txTimestamp: 1700000002500,
      sheetYearMonth: "2026-11",
      updatedAt: pastDate(1000),
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("staffAdvances").doc("704").set({
      staffId: 701,
      amount: 500,
      note: "অগ্রিম",
      txTimestamp: 1700000002000,
      sheetYearMonth: "invalid-month",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("staffSalaryPayments").doc("706").set({
      staffId: 701,
      yearMonth: "2026-11",
      paidAmount: 4633.33,
      paidAtTimestamp: 1700000002900,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("staffSalaryPayments").doc("707").set({
      staffId: 701,
      yearMonth: "invalid",
      paidAmount: 1000,
      paidAtTimestamp: 1700000002900,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("notes").doc("801").set({
      title: "গুরুত্বপূর্ণ নোট",
      content: "আগামীকাল মাল আসবে",
      tag: "সাধারণ",
      pinned: true,
      localUpdatedAt: 1700000003000,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("notifications").doc("901").set({
      title: "ডেলিভারি সফল",
      message: "অর্ডার সম্পন্ন হয়েছে",
      type: "ORDER",
      read: false,
      txTimestamp: 1700000004000,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("notifications").doc("901").update({
      read: true,
      updatedAt: pastDate(1000),
    })
  );

  // Invalid doc ID fails regex
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("notes").doc("bad id!").set({
      title: "x",
      content: "y",
      tag: "সাধারণ",
      pinned: false,
      localUpdatedAt: 1700000003000,
      createdAt: created,
      updatedAt: created,
    })
  );
});

test("Parked Bills: owner CRUD succeeds; negative total and cross-user access denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate(10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("parkedBills").doc("1001").set({
      label: "করিম স্টোর",
      customerId: 101,
      customerName: "করিম স্টোর",
      customerPhone: "01711000111",
      itemsJson: "[]",
      discount: 0,
      paidAmount: 0,
      paidEditedManually: false,
      note: "টাকা আনতে গেছে",
      totalAmount: 1500,
      localCreatedAt: 1700000005000,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("parkedBills").doc("1002").set({
      label: "ভুল বিল",
      customerName: "",
      customerPhone: "",
      itemsJson: "[]",
      discount: 0,
      paidAmount: 0,
      paidEditedManually: false,
      note: "",
      totalAmount: -10,
      localCreatedAt: 1700000005000,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("parkedBills").doc("1001").get()
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("parkedBills").doc("1001").update({
      label: "করিম স্টোর (আপডেট)",
      note: "ফিরে এসেছে",
      totalAmount: 1650,
      updatedAt: pastDate(1000),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("parkedBills").doc("1001").delete()
  );
});

