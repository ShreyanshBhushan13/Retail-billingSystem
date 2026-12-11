export const SHOP_TYPES = [
  { value: "GENERAL", label: "General Retail Store" },
  { value: "GROCERY", label: "Grocery & Kirana Mart" },
  { value: "PHARMACY", label: "Pharmacy & Medical Store" },
  { value: "ELECTRONICS", label: "Electronics & Appliances" },
  { value: "RESTAURANT", label: "Restaurant & Cafe" },
  { value: "APPAREL", label: "Apparel & Fashion" },
  { value: "BAKERY", label: "Bakery & Sweet Shop" },
  { value: "HARDWARE", label: "Hardware & Electricals" },
];

export const getShopTypeLabel = (code) => {
  const normalized = (code || "").trim().toUpperCase();
  const match = SHOP_TYPES.find((item) => item.value === normalized);
  return match ? match.label : code || "General Retail Store";
};
