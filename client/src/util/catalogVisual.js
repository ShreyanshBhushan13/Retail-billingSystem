const PRESETS = [
  {
    keywords: ["fridge", "refrigerator", "cooler", "freezer", "ac", "washer", "appliance", "tv", "oven"],
    c1: "#0f766e",
    c2: "#134e4a",
    label: "APPLIANCE",
    icon: "<rect x='20' y='11' width='24' height='36' rx='3' fill='none' stroke='#fff' stroke-width='2.6'/><line x1='20' y1='25' x2='44' y2='25' stroke='#fbbf24' stroke-width='2.2'/><line x1='24' y1='16' x2='24' y2='21' stroke='#fff' stroke-width='2.2' stroke-linecap='round'/><line x1='24' y1='29' x2='24' y2='36' stroke='#fff' stroke-width='2.2' stroke-linecap='round'/>",
  },
  {
    keywords: ["biscuit", "cookie", "snack", "chips", "namkeen", "cracker", "wafer", "chocolate", "candy"],
    c1: "#b45309",
    c2: "#78350f",
    label: "SNACKS",
    icon: "<circle cx='32' cy='28' r='14' fill='#fde68a' opacity='0.22' stroke='#fff' stroke-width='2.6'/><circle cx='27' cy='24' r='2' fill='#fbbf24'/><circle cx='36' cy='25' r='2' fill='#fbbf24'/><circle cx='31' cy='32' r='2' fill='#fbbf24'/><circle cx='37' cy='33' r='1.7' fill='#fff'/>",
  },
  {
    keywords: ["milk", "dairy", "curd", "paneer", "butter", "cheese", "ghee", "yogurt"],
    c1: "#0284c7",
    c2: "#0c4a6e",
    label: "DAIRY",
    icon: "<path d='M25 14h14l2 7v24H23V21l2-7z' fill='none' stroke='#fff' stroke-width='2.6' stroke-linejoin='round'/><line x1='23' y1='21' x2='41' y2='21' stroke='#bae6fd' stroke-width='2.2'/><path d='M27 31h10' stroke='#fbbf24' stroke-width='2.6' stroke-linecap='round'/>",
  },
  {
    keywords: ["tea", "coffee", "juice", "soda", "cola", "water", "drink", "beverage", "shake"],
    c1: "#7c3aed",
    c2: "#4c1d95",
    label: "DRINK",
    icon: "<path d='M22 18h18l-2 25H24L22 18z' fill='none' stroke='#fff' stroke-width='2.6' stroke-linejoin='round'/><path d='M32 18l5-7' stroke='#fbbf24' stroke-width='2.4' stroke-linecap='round'/><line x1='23' y1='26' x2='39' y2='26' stroke='#ddd6fe' stroke-width='2'/>",
  },
  {
    keywords: ["bread", "cake", "bakery", "pastry", "bun", "muffin", "donut", "croissant"],
    c1: "#be185d",
    c2: "#831843",
    label: "BAKERY",
    icon: "<path d='M18 33c0-8 6-14 14-14s14 6 14 14v8H18v-8z' fill='none' stroke='#fff' stroke-width='2.6' stroke-linejoin='round'/><path d='M22 33c3 2 6-2 10 0s7-2 10 0' fill='none' stroke='#fbbf24' stroke-width='2.2'/>",
  },
  {
    keywords: ["phone", "mobile", "laptop", "cable", "charger", "earphone", "watch", "electronic", "usb"],
    c1: "#2563eb",
    c2: "#1e3a8a",
    label: "TECH",
    icon: "<rect x='22' y='12' width='20' height='32' rx='3' fill='none' stroke='#fff' stroke-width='2.6'/><circle cx='32' cy='39' r='1.8' fill='#fbbf24'/><line x1='28' y1='16' x2='36' y2='16' stroke='#93c5fd' stroke-width='2' stroke-linecap='round'/>",
  },
  {
    keywords: ["rice", "atta", "flour", "dal", "oil", "sugar", "salt", "spice", "masala", "grocery", "fruit", "veg"],
    c1: "#15803d",
    c2: "#14532d",
    label: "GROCERY",
    icon: "<path d='M20 22h24l-2 22H22l-2-22z' fill='none' stroke='#fff' stroke-width='2.6' stroke-linejoin='round'/><path d='M26 22v-3a6 6 0 0 1 12 0v3' fill='none' stroke='#fbbf24' stroke-width='2.4'/>",
  },
  {
    keywords: ["medicine", "tablet", "capsule", "syrup", "vitamin", "pharma", "health", "bandage"],
    c1: "#dc2626",
    c2: "#7f1d1d",
    label: "HEALTH",
    icon: "<rect x='18' y='16' width='28' height='24' rx='5' fill='none' stroke='#fff' stroke-width='2.6'/><path d='M32 22v12M26 28h12' stroke='#fbbf24' stroke-width='3' stroke-linecap='round'/>",
  },
  {
    keywords: ["soap", "shampoo", "cream", "lotion", "perfume", "paste", "brush", "cosmetic", "care"],
    c1: "#0891b2",
    c2: "#164e63",
    label: "CARE",
    icon: "<rect x='24' y='20' width='16' height='24' rx='4' fill='none' stroke='#fff' stroke-width='2.6'/><path d='M29 20v-5h6v5M26 15h12' stroke='#fbbf24' stroke-width='2.4' stroke-linecap='round'/>",
  },
  {
    keywords: ["shirt", "tshirt", "jeans", "dress", "shoe", "cloth", "apparel", "jacket", "cap"],
    c1: "#4f46e5",
    c2: "#312e81",
    label: "FASHION",
    icon: "<path d='M23 15l9 4 9-4 6 7-5 5-3-2v18H25V25l-3 2-5-5 6-7z' fill='none' stroke='#fff' stroke-width='2.4' stroke-linejoin='round'/>",
  },
];

const getInitials = (name = "") => {
  const parts = String(name).trim().split(/\s+/).filter(Boolean);
  if (parts.length === 0) return "HK";
  if (parts.length === 1) return parts[0].replace(/[^A-Za-z0-9]/g, "").slice(0, 2).toUpperCase() || "HK";
  return ((parts[0][0] || "") + (parts[1][0] || "")).toUpperCase();
};

const getLabel = (name = "") => {
  const clean = String(name).replace(/[^A-Za-z0-9 ]/g, "").trim();
  return (clean.slice(0, 10) || "CATALOG").toUpperCase();
};

export const getCatalogVisual = (name = "") => {
  const text = String(name || "").toLowerCase();
  const matched = PRESETS.find((p) => p.keywords.some((kw) => text.includes(kw)));
  const c1 = matched ? matched.c1 : "#334155";
  const c2 = matched ? matched.c2 : "#0f172a";
  const label = matched ? matched.label : getLabel(name);
  const icon = matched
    ? matched.icon
    : `<circle cx='32' cy='26' r='14' fill='#fbbf24' opacity='0.18' stroke='#fbbf24' stroke-width='2'/><text x='32' y='31' text-anchor='middle' fill='#ffffff' font-family='Arial,sans-serif' font-size='14' font-weight='bold'>${getInitials(name)}</text>`;

  const svg = `<svg xmlns='http://www.w3.org/2000/svg' width='128' height='128' viewBox='0 0 64 64'><defs><linearGradient id='g' x1='0' y1='0' x2='1' y2='1'><stop offset='0%' stop-color='${c1}'/><stop offset='100%' stop-color='${c2}'/></linearGradient></defs><rect width='64' height='64' rx='14' fill='url(#g)'/>${icon}<text x='32' y='58' text-anchor='middle' fill='#ffffff' font-family='Arial,sans-serif' font-size='7' font-weight='bold' opacity='0.92'>${label}</text></svg>`;
  return `data:image/svg+xml;utf8,${encodeURIComponent(svg)}`;
};

export const resolveCatalogImageSrc = (imgUrl, name) => {
  if (imgUrl && !String(imgUrl).includes("auto-product-generic.svg")) {
    return imgUrl;
  }
  return getCatalogVisual(name);
};
