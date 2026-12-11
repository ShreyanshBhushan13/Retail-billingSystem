export const normalizeIndianMobileInput = (value = "") => {
  let digits = String(value).replace(/\D/g, "");
  if (digits.length === 12 && digits.startsWith("91")) digits = digits.slice(2);
  if (digits.length === 11 && digits.startsWith("0")) digits = digits.slice(1);
  return digits.slice(0, 10);
};

export const isValidIndianMobile = (value = "") => /^[6-9]\d{9}$/.test(value);
