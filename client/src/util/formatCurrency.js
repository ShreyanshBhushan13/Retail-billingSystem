const exactFormatters = new Map();

const getInrFormatter = (decimals) => {
  if (!exactFormatters.has(decimals)) {
    exactFormatters.set(
      decimals,
      new Intl.NumberFormat("en-IN", {
        style: "currency",
        currency: "INR",
        minimumFractionDigits: decimals,
        maximumFractionDigits: decimals,
      })
    );
  }
  return exactFormatters.get(decimals);
};

const toSafeNumber = (amount) => {
  const num = Number(amount);
  return Number.isFinite(num) ? num : 0;
};

const formatCompactUnit = (value, divisor, unit) => {
  const scaled = (Math.abs(value) / divisor).toFixed(2).replace(/\.?0+$/, "");
  const sign = value < 0 ? "-" : "";
  return `${sign}₹${scaled} ${unit}`;
};

export const formatInrExact = (amount, decimals = 2) =>
  getInrFormatter(decimals).format(toSafeNumber(amount));

export const formatInrCompact = (amount, smallDecimals = 0) => {
  const safe = toSafeNumber(amount);
  const abs = Math.abs(safe);

  if (abs >= 1_00_00_000) {
    return formatCompactUnit(safe, 1_00_00_000, "Cr");
  }
  if (abs >= 1_00_000) {
    return formatCompactUnit(safe, 1_00_000, "Lakh");
  }
  return formatInrExact(safe, smallDecimals);
};

export const formatInrChartLabel = (amount) => {
  const safe = toSafeNumber(amount);
  const abs = Math.abs(safe);

  if (abs >= 1_00_00_000) {
    return `${safe < 0 ? "-" : ""}₹${(abs / 1_00_00_000).toFixed(1).replace(/\.0$/, "")}Cr`;
  }
  if (abs >= 1_00_000) {
    return `${safe < 0 ? "-" : ""}₹${(abs / 1_00_000).toFixed(1).replace(/\.0$/, "")}L`;
  }
  if (abs >= 1_000) {
    return `${safe < 0 ? "-" : ""}₹${(abs / 1_000).toFixed(1).replace(/\.0$/, "")}K`;
  }
  return formatInrExact(safe, 0);
};
