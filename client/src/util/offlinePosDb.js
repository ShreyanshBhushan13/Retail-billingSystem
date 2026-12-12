const DB_NAME = "hisabkitab_offline_pos";
const DB_VERSION = 1;
const STORE_CATALOG = "catalog_cache";
const STORE_ORDERS = "pending_orders";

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
    tx.objectStore(STORE_ORDERS).put(entry);
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
  });
  return entry;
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
