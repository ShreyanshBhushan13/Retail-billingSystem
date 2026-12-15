const DB_NAME = "hisabkitab_offline_pos";
const DB_VERSION = 2;
const STORE_CATALOG = "catalog_cache";
const STORE_ORDERS = "pending_orders";
const STORE_SYNCED_ORDERS = "synced_orders";

function openDb() {
  if (typeof indexedDB === "undefined") {
    return Promise.resolve(null);
  }
  return new Promise((resolve, reject) => {
    const req = indexedDB.open(DB_NAME, DB_VERSION);
    req.onupgradeneeded = () => {
      const db = req.result;
      if (!db.objectStoreNames.contains(STORE_CATALOG)) {
        db.createObjectStore(STORE_CATALOG, { keyPath: "key" });
      }
      if (!db.objectStoreNames.contains(STORE_ORDERS)) {
        db.createObjectStore(STORE_ORDERS, { keyPath: "offlineRef" });
      }
      if (!db.objectStoreNames.contains(STORE_SYNCED_ORDERS)) {
        db.createObjectStore(STORE_SYNCED_ORDERS, { keyPath: "offlineRef" });
      }
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
}

export async function saveCatalogCache(storeId, data) {
  try {
    const db = await openDb();
    if (!db) return;
    await new Promise((resolve, reject) => {
      const tx = db.transaction(STORE_CATALOG, "readwrite");
      tx.objectStore(STORE_CATALOG).put({
        key: storeId || "default",
        ...data,
        savedAt: new Date().toISOString(),
      });
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
  } catch {
    // ignore IndexedDB errors
  }
}

export async function loadCatalogCache(storeId) {
  try {
    const db = await openDb();
    if (!db) return null;
    return await new Promise((resolve) => {
      const tx = db.transaction(STORE_CATALOG, "readonly");
      const req = tx.objectStore(STORE_CATALOG).get(storeId || "default");
      req.onsuccess = () => resolve(req.result || null);
      req.onerror = () => resolve(null);
    });
  } catch {
    return null;
  }
}

export async function enqueueOfflineOrder(entry) {
  const db = await openDb();
  if (!db) {
    throw new Error("Offline storage unavailable in this browser");
  }
  await new Promise((resolve, reject) => {
    const tx = db.transaction(STORE_ORDERS, "readwrite");
      tx.objectStore(STORE_ORDERS).put({ ...entry, status: "PENDING", attempts: 0 });
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
  });
  return entry;
}

export async function markOfflineOrderNeedsReview(entry, reason) {
  const db = await openDb();
  if (!db) return;
  await new Promise((resolve, reject) => {
    const tx = db.transaction(STORE_ORDERS, "readwrite");
    const store = tx.objectStore(STORE_ORDERS);
    const request = store.get(entry.offlineRef);
    request.onsuccess = () => {
      if (request.result) store.put({
        ...request.result,
        status: "NEEDS_REVIEW",
        attempts: (request.result.attempts || 0) + 1,
        lastError: reason || "The server rejected this bill",
        lastAttemptAt: new Date().toISOString(),
      });
    };
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
  });
}

export async function markOfflineOrderSynced(entry, serverOrderId) {
  const db = await openDb();
  if (!db) return;
  await new Promise((resolve, reject) => {
    const tx = db.transaction([STORE_ORDERS, STORE_SYNCED_ORDERS], "readwrite");
    const pending = tx.objectStore(STORE_ORDERS);
    const request = pending.get(entry.offlineRef);
    request.onsuccess = () => {
      const stored = request.result || entry;
      const syncedStore = tx.objectStore(STORE_SYNCED_ORDERS);
      syncedStore.put({
        ...stored,
        status: "SYNCED",
        serverOrderId: serverOrderId || null,
        syncedAt: new Date().toISOString(),
      });
      const historyRequest = syncedStore.getAll();
      historyRequest.onsuccess = () => {
        const oldestFirst = (historyRequest.result || []).sort((left, right) =>
          (left.syncedAt || "").localeCompare(right.syncedAt || ""));
        oldestFirst.slice(0, Math.max(0, oldestFirst.length - 100))
          .forEach((oldEntry) => syncedStore.delete(oldEntry.offlineRef));
      };
      pending.delete(entry.offlineRef);
    };
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
  });
}

export async function archiveReviewedOfflineOrder(entry, status, details = {}) {
  const db = await openDb();
  if (!db) return;
  await new Promise((resolve, reject) => {
    const tx = db.transaction([STORE_ORDERS, STORE_SYNCED_ORDERS], "readwrite");
    const pending = tx.objectStore(STORE_ORDERS);
    const request = pending.get(entry.offlineRef);
    request.onsuccess = () => {
      const stored = request.result || entry;
      const reviewedAt = new Date().toISOString();
      tx.objectStore(STORE_SYNCED_ORDERS).put({
        ...stored,
        ...details,
        status,
        reviewedAt,
        syncedAt: reviewedAt,
      });
      pending.delete(entry.offlineRef);
    };
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
  });
}

export async function listRecentlySyncedOrders(storeId, limit = 10) {
  try {
    const db = await openDb();
    if (!db) return [];
    const all = await new Promise((resolve) => {
      const tx = db.transaction(STORE_SYNCED_ORDERS, "readonly");
      const request = tx.objectStore(STORE_SYNCED_ORDERS).getAll();
      request.onsuccess = () => resolve(Array.isArray(request.result) ? request.result : []);
      request.onerror = () => resolve([]);
    });
    return all.filter((entry) => !storeId || entry.storeId === storeId)
      .sort((left, right) => (right.syncedAt || "").localeCompare(left.syncedAt || ""))
      .slice(0, limit);
  } catch {
    return [];
  }
}

export async function listOfflineOrders(storeId) {
  try {
    const db = await openDb();
    if (!db) return [];
    const all = await new Promise((resolve) => {
      const tx = db.transaction(STORE_ORDERS, "readonly");
      const req = tx.objectStore(STORE_ORDERS).getAll();
      req.onsuccess = () => resolve(Array.isArray(req.result) ? req.result : []);
      req.onerror = () => resolve([]);
    });
    return storeId ? all.filter((o) => o.storeId === storeId) : all;
  } catch {
    return [];
  }
}

export async function removeOfflineOrder(offlineRef) {
  try {
    const db = await openDb();
    if (!db) return;
    await new Promise((resolve) => {
      const tx = db.transaction(STORE_ORDERS, "readwrite");
      tx.objectStore(STORE_ORDERS).delete(offlineRef);
      tx.oncomplete = () => resolve();
      tx.onerror = () => resolve();
    });
  } catch {
    // ignore
  }
}
