import assert from "node:assert/strict";
import test from "node:test";
import {
  countUnreadNotifications,
  dismissNotification,
  dismissNotifications,
  markAllNotificationsSeen,
  markNotificationSeen,
  notificationKey,
  readDismissedNotifications,
  readSeenNotifications,
} from "../src/service/notificationReadState.js";

const alertList = [
  { type: "LOW_STOCK", itemId: "item-1", title: "Low stock" },
  { type: "OUT_OF_STOCK", itemId: "item-2", title: "Out of stock" },
];

const makeStorage = () => {
  const values = new Map();
  return {
    getItem: (key) => values.get(key) ?? null,
    setItem: (key, value) => values.set(key, value),
  };
};

test("marks one alert seen and persists it for admin and cashier views", () => {
  const storage = makeStorage();
  const initial = readSeenNotifications(storage);
  const updated = markNotificationSeen(initial, notificationKey(alertList[0]), storage);

  assert.equal(countUnreadNotifications(alertList, updated), 1);
  assert.deepEqual([...readSeenNotifications(storage)], ["LOW_STOCK:item-1"]);
  assert.equal(countUnreadNotifications(alertList, readSeenNotifications(storage)), 1);
});

test("mark all seen clears the unread count and survives reload", () => {
  const storage = makeStorage();
  const allSeen = markAllNotificationsSeen(new Set(), alertList, storage);

  assert.equal(countUnreadNotifications(alertList, allSeen), 0);
  assert.equal(countUnreadNotifications(alertList, readSeenNotifications(storage)), 0);
});

test("malformed stored data and unavailable storage do not break notifications", () => {
  const malformedStorage = {
    getItem: () => "{bad json",
    setItem: () => { throw new Error("storage disabled"); },
  };
  const seen = readSeenNotifications(malformedStorage);
  assert.equal(seen.size, 0);
  assert.equal(markNotificationSeen(seen, "LOW_STOCK:item-1", malformedStorage).has("LOW_STOCK:item-1"), true);
});

test("dismissing single or read notifications excludes them from unread count", () => {
  const storage = makeStorage();
  const dismissedOne = dismissNotification(readDismissedNotifications(storage), notificationKey(alertList[0]), storage);
  assert.equal(countUnreadNotifications(alertList, new Set(), dismissedOne), 1);

  const dismissedAll = dismissNotifications(dismissedOne, [notificationKey(alertList[1])], storage);
  assert.equal(countUnreadNotifications(alertList, new Set(), dismissedAll), 0);
  assert.equal(readDismissedNotifications(storage).size, 2);
});
