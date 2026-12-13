import test from "node:test";
import assert from "node:assert/strict";
import { syncOfflineQueue } from "../src/util/offlineSync.js";

test("offline sync removes accepted bills and continues past server-rejected bills", async () => {
  const removed = [];
  const rejected = [];
  const entries = [{ offlineRef: "OFF-1" }, { offlineRef: "OFF-2" }, { offlineRef: "OFF-3" }];
  const count = await syncOfflineQueue(entries, {
    send: async (entry) => {
      if (entry.offlineRef === "OFF-2") throw { response: { status: 409 } };
      return { data: { orderId: `SYNC-${entry.offlineRef}` } };
    },
    remove: async (ref) => removed.push(ref),
    onRejected: async (entry) => rejected.push(entry.offlineRef),
  });

  assert.equal(count, 2);
  assert.deepEqual(removed, ["OFF-1", "OFF-3"]);
  assert.deepEqual(rejected, ["OFF-2"]);
});

test("network failure preserves the current and later queued bills for retry", async () => {
  const attempted = [];
  const removed = [];
  const entries = [{ offlineRef: "OFF-1" }, { offlineRef: "OFF-2" }, { offlineRef: "OFF-3" }];
  const count = await syncOfflineQueue(entries, {
    send: async (entry) => {
      attempted.push(entry.offlineRef);
      if (entry.offlineRef === "OFF-2") throw new TypeError("network unavailable");
      return { data: {} };
    },
    remove: async (ref) => removed.push(ref),
  });

  assert.equal(count, 1);
  assert.deepEqual(attempted, ["OFF-1", "OFF-2"]);
  assert.deepEqual(removed, ["OFF-1"]);
});
