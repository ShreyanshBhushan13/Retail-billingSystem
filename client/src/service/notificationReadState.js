export const SEEN_NOTIFICATIONS_KEY = "retail-pos-seen-notifications-v1";
export const DISMISSED_NOTIFICATIONS_KEY = "retail-pos-dismissed-notifications-v1";

export const notificationKey = (item) =>
  `${item.type || "alert"}:${item.movementId ?? (item.itemId || item.title || "store")}`;

const readSetFromStorage = (storageKey, storage) => {
  try {
    storage ??= globalThis.localStorage;
    const saved = JSON.parse(storage?.getItem(storageKey) || "[]");
    return new Set(Array.isArray(saved) ? saved : []);
  } catch {
    return new Set();
  }
};

const persistSetToStorage = (storageKey, keys, storage) => {
  const next = new Set(keys);
  try {
    storage ??= globalThis.localStorage;
    storage?.setItem(storageKey, JSON.stringify([...next]));
  } catch {
    // State still applies in memory when browser storage is unavailable.
  }
  return next;
};

export const readSeenNotifications = (storage) =>
  readSetFromStorage(SEEN_NOTIFICATIONS_KEY, storage);

export const persistSeenNotifications = (keys, storage) =>
  persistSetToStorage(SEEN_NOTIFICATIONS_KEY, keys, storage);

export const markNotificationSeen = (seen, key, storage) =>
  persistSeenNotifications([...seen, key], storage);

export const markAllNotificationsSeen = (seen, notifications, storage) =>
  persistSeenNotifications([...seen, ...notifications.map(notificationKey)], storage);

export const readDismissedNotifications = (storage) =>
  readSetFromStorage(DISMISSED_NOTIFICATIONS_KEY, storage);

export const dismissNotification = (dismissed, key, storage) =>
  persistSetToStorage(DISMISSED_NOTIFICATIONS_KEY, [...dismissed, key], storage);

export const dismissNotifications = (dismissed, keys, storage) =>
  persistSetToStorage(DISMISSED_NOTIFICATIONS_KEY, [...dismissed, ...keys], storage);

export const countUnreadNotifications = (notifications, seen, dismissed = new Set()) =>
  notifications.filter((item) => {
    const key = notificationKey(item);
    return !dismissed.has(key) && !seen.has(key);
  }).length;
