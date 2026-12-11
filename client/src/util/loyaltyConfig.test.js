import test from "node:test";
import assert from "node:assert/strict";
import { estimateEarnedLoyaltyPoints, getStoreLoyaltyPolicy } from "./loyaltyConfig.js";

test("calculates active loyalty rules, minimum order gate, and expiry date", () => {
  const fixedToday = new Date("2026-12-11T10:00:00");
  const activePolicy = getStoreLoyaltyPolicy(
    {
      loyaltyEnabled: true,
      loyaltyEarnPercent: 5,
      loyaltyPointValue: 2,
      loyaltyMinOrderAmount: 500,
      loyaltyValidUntil: "2026-12-31",
    },
    fixedToday
  );
  assert.equal(activePolicy.active, true);
  assert.equal(estimateEarnedLoyaltyPoints(activePolicy, 450), 0);
  assert.equal(estimateEarnedLoyaltyPoints(activePolicy, 1000), 25);

  const expiredPolicy = getStoreLoyaltyPolicy(
    {
      loyaltyEnabled: true,
      loyaltyEarnPercent: 5,
      loyaltyPointValue: 2,
      loyaltyMinOrderAmount: 0,
      loyaltyValidUntil: "2026-12-01",
    },
    fixedToday
  );
  assert.equal(expiredPolicy.expired, true);
  assert.equal(expiredPolicy.active, false);
  assert.equal(estimateEarnedLoyaltyPoints(expiredPolicy, 1000), 0);
});
