import test from "node:test";
import assert from "node:assert/strict";
import { formatInrChartLabel, formatInrCompact, formatInrExact } from "./formatCurrency.js";

test("formats Indian rupee amounts in Lakh, Crore, and comma-separated units", () => {
  assert.equal(formatInrCompact(1272107.2), "₹12.72 Lakh");
  assert.equal(formatInrCompact(1036107), "₹10.36 Lakh");
  assert.equal(formatInrCompact(236000), "₹2.36 Lakh");
  assert.equal(formatInrCompact(500000), "₹5 Lakh");
  assert.equal(formatInrCompact(12500000), "₹1.25 Cr");
  assert.equal(formatInrCompact(47200), "₹47,200");
  assert.equal(formatInrExact(1272107.2), "₹12,72,107.20");
});

test("formats compact chart labels and handles invalid or negative values", () => {
  assert.equal(formatInrChartLabel(1272107.2), "₹12.7L");
  assert.equal(formatInrChartLabel(47200), "₹47.2K");
  assert.equal(formatInrChartLabel(850), "₹850");
  assert.equal(formatInrCompact(null), "₹0");
  assert.equal(formatInrCompact(-250000), "-₹2.5 Lakh");
});
