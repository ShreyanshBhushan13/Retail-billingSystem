export const SEEN_NOTIFICATIONS_KEY = "retail-pos-seen-notifications-v1";

export const notificationKey = (item) => `${item.type || "alert"}:${item.itemId || item.title || "store"}`;

export const readSeenNotifications = (storage) => {
  try {
    storage ??= globalThis.localStorage;
    const saved = JSON.parse(storage?.getItem(SEEN_NOTIFICATIONS_KEY) || "[]");
    return new Set(Array.isArray(saved) ? saved : []);
  } catch {
    return new Set();
  }
};

export const persistSeenNotifications = (keys, storage) => {
  const seen = new Set(keys);
  try {
    storage ??= globalThis.localStorage;
    storage?.setItem(SEEN_NOTIFICATIONS_KEY, JSON.stringify([...seen]));
  } catch {
    // Seen state still applies for the current page when browser storage is unavailable.
  }
  return seen;
};

export const markNotificationSeen = (seen, key, storage) =>
  persistSeenNotifications([...seen, key], storage);

export const markAllNotificationsSeen = (seen, notifications, storage) =>
  persistSeenNotifications([...seen, ...notifications.map(notificationKey)], storage);

export const countUnreadNotifications = (notifications, seen) =>
  notifications.filter((item) => !seen.has(notificationKey(item))).length;
