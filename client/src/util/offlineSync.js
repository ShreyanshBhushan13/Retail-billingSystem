/** Syncs queued bills in order. Network failures preserve the current and later bills for retry. */
export async function syncOfflineQueue(entries, { send, remove, onAccepted, onRejected } = {}) {
  let syncedCount = 0;
  for (const entry of entries || []) {
    try {
      const response = await send(entry);
      await onAccepted?.(entry, response);
      await remove(entry.offlineRef);
      syncedCount += 1;
    } catch (error) {
      if (!error?.response) break;
      await onRejected?.(entry, error);
    }
  }
  return syncedCount;
}
