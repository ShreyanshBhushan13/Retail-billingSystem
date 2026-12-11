import upload from './upload.jpg';
import login from './login-bg.jpg';
import profile from './profile.png';
import hisabKitabLogo from './hisabkitab-logo.png';

const storeLogoSvg =
  "data:image/svg+xml;utf8," +
  encodeURIComponent(
    `<svg xmlns="http://www.w3.org/2000/svg" width="128" height="128" viewBox="0 0 64 64">
      <defs>
        <linearGradient id="sg" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0%" stop-color="#f59e0b"/>
          <stop offset="100%" stop-color="#d97706"/>
        </linearGradient>
      </defs>
      <rect width="64" height="64" rx="14" fill="url(#sg)"/>
      <path d="M16 24l4-10h24l4 10" fill="none" stroke="#111827" stroke-width="3" stroke-linejoin="round"/>
      <path d="M14 24h36v4a6 6 0 0 1-12 0 6 6 0 0 1-12 0 6 6 0 0 1-12 0v-4z" fill="#fff"/>
      <path d="M19 34v16h26V34" fill="none" stroke="#fff" stroke-width="3" stroke-linejoin="round"/>
      <rect x="27" y="39" width="10" height="11" rx="1" fill="#111827"/>
    </svg>`
  );

const allItemsSvg =
  "data:image/svg+xml;utf8," +
  encodeURIComponent(
    `<svg xmlns="http://www.w3.org/2000/svg" width="128" height="128" viewBox="0 0 64 64">
      <defs>
        <linearGradient id="ag" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0%" stop-color="#3b82f6"/>
          <stop offset="100%" stop-color="#1d4ed8"/>
        </linearGradient>
      </defs>
      <rect width="64" height="64" rx="14" fill="url(#ag)"/>
      <rect x="14" y="14" width="15" height="15" rx="3" fill="#fff"/>
      <rect x="35" y="14" width="15" height="15" rx="3" fill="#fde047"/>
      <rect x="14" y="35" width="15" height="15" rx="3" fill="#fde047"/>
      <rect x="35" y="35" width="15" height="15" rx="3" fill="#fff"/>
    </svg>`
  );

const itemFallbackSvg =
  "data:image/svg+xml;utf8," +
  encodeURIComponent(
    `<svg xmlns="http://www.w3.org/2000/svg" width="128" height="128" viewBox="0 0 64 64">
      <rect width="64" height="64" rx="14" fill="#334155"/>
      <path d="M20 22l12-7 12 7v18l-12 7-12-7V22z" fill="none" stroke="#fff" stroke-width="3"/>
      <path d="M20 22l12 7 12-7M32 29v18" stroke="#fbbf24" stroke-width="2.5"/>
    </svg>`
  );

export const assets = {
  logo: storeLogoSvg,
  brandLogo: hisabKitabLogo,
  allItems: allItemsSvg,
  upload,
  login,
  profile,
  device: itemFallbackSvg,
};
