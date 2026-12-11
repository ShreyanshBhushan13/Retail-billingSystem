export const getStoreLoyaltyPolicy = (storeSettings, referenceDate = new Date()) => {
  const validUntil = (storeSettings?.loyaltyValidUntil || "").trim();
  let expired = false;
  if (validUntil) {
    const todayIso = `${referenceDate.getFullYear()}-${String(referenceDate.getMonth() + 1).padStart(2, "0")}-${String(referenceDate.getDate()).padStart(2, "0")}`;
    expired = todayIso > validUntil;
  }
  const toggledOn = storeSettings?.loyaltyEnabled !== false;
  const active = toggledOn && !expired;
  const earnPercent = Number(storeSettings?.loyaltyEarnPercent) > 0 ? Number(storeSettings.loyaltyEarnPercent) : 1;
  const pointValue = Number(storeSettings?.loyaltyPointValue) > 0 ? Number(storeSettings.loyaltyPointValue) : 1;
  const minOrderAmount = Number(storeSettings?.loyaltyMinOrderAmount) >= 0 ? Number(storeSettings.loyaltyMinOrderAmount) : 0;

  return {
    toggledOn,
    expired,
    active,
    earnPercent,
    pointValue,
    minOrderAmount,
    validUntil,
  };
};

export const estimateEarnedLoyaltyPoints = (policy, orderAmount) => {
  if (!policy?.active || orderAmount <= 0 || orderAmount < policy.minOrderAmount) {
    return 0;
  }
  return Math.floor((orderAmount * (policy.earnPercent / 100)) / policy.pointValue);
};
