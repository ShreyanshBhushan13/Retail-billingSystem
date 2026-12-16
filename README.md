# HisabKitab — Multi-Store AI Retail Billing & POS

A full-stack, multi-store **Retail Billing & POS SaaS Application** built with **Spring Boot 3.2.5 (Java 17+)**, **React 19 (Vite)**, **MySQL / TiDB Cloud**, **Razorpay UPI**, and **Google Gemini AI**.

## Live Deployment
- **Frontend (Vercel):** https://hisabkitab-pos.vercel.app
- **Backend API (Render):** https://hisabkitab-backend-pwgj.onrender.com *(free-tier instance may take ~30–50s to wake up on first request)*
- **Database:** Managed MySQL-compatible **TiDB Cloud** (`billing_app`)

## Tech Stack & Frameworks
| Layer | Technology |
| --- | --- |
| **Frontend** | React 19, Vite 7, React Router 7, Bootstrap 5, Axios |
| **Backend** | Java 17, Spring Boot 3.2.5, Spring Security (JWT + Google OAuth), Spring Data JPA |
| **Database & Migrations** | MySQL / TiDB Cloud (Prod), H2 (Dev), Flyway 10 |
| **AI & ML** | Google Gemini API, Pure-Java Ridge Regression & Holt Seasonal Forecasting, RFM + K-Means |
| **Real-Time & Caching** | Server-Sent Events (`SseEmitter`), Redis (`ForecastCacheService` with in-memory fallback) |
| **Payments & Email** | Razorpay UPI, JavaMailSender (SMTP) + Gmail HTTPS Relay |
| **Deployment & CI** | Vercel (Frontend), Render + Docker (Backend), GitHub Actions CI, Maven, ESLint |

## System Architecture
```mermaid
flowchart LR
  U["Shop Owner / Cashier (Phone, Tablet, Laptop)"] --> V["React 19 + Vite (Vercel)"]
  V -->|"REST API + JWT + SSE Live Stream"| R["Spring Boot 3.2.5 (Render + Docker)"]
  R --> T["TiDB Cloud (MySQL-compatible DB)"]
  R --> C["Redis / In-Memory Cache (Forecasts)"]
  R --> G["Google Gemini AI + Ridge ML Engine"]
  R --> P["Razorpay UPI Checkout & Webhooks"]
  R --> M["Gmail HTTPS Relay / SMTP (OTP & Receipts)"]
```

---

## Key Features

### 1. Multi-Store Tenant Architecture & Access Control
- **Store Registration & Isolation:** Every store gets its own `storeId`, `storeCode`, shop name, shop type, logo, contact details, catalog, categories, orders, customers, promos, loyalty rules, and audit logs.
- **Inter-Store Stock Transfers:** Admins can request a transfer, destination admins approve and map products, source admins dispatch, and destination admins record partial or complete receipts. Dispatch and receipt update each store's stock ledger and preserve batch, expiry, and purchase-cost details.
- **Role-Based Access (`ADMIN` / `CASHIER`):** Store Admins create and manage Cashier accounts, reset cashier passwords, toggle access, and receive real-time **Store Notifications** when cashiers sign in or stock runs low.
- **Store Recovery Code:** Admins can generate a Store Recovery Code in **Manage → Settings** and use it on the Login screen to reset a forgotten admin password safely.

### 2. Core POS Billing & Inventory Management
- **Fast POS Checkout:** Search by name, category, SKU, barcode scan, or voice; add items via the `+` button; click any item or category card to inspect details & descriptions.
- **Concurrency-Safe Stock Deduction:** Orders deduct `stockQuantity` inside `@Transactional` using pessimistic row locking (`LockModeType.PESSIMISTIC_WRITE`), with automatic stock rollback on cancelled/expired UPI orders.
- **Server-Side Pricing & Item-Wise GST:** Authoritative backend calculation for item GST rates (`0%`, `5%`, `12%`, `18%`, `28%`), promo discounts, loyalty redemption, and grand totals.
- **Payment Modes:** **Cash** (with tendered & change calculator), **UPI (Razorpay)** with QR/verification & webhook support, and **Split (Cash + UPI)**.
- **Hold / Park Bill & Shortcuts:** Park multiple active carts at the counter; keyboard shortcuts `F2` (Search/SKU), `F8` (Cash), `F9` (UPI).
- **Offline Cash Queue:** Cash bills can be recorded locally during an outage, then synced with a stable client order reference when connectivity returns. The POS shows pending, synced, and rejected-for-review bills; stock is revalidated by the server on sync.
- **Archive, Restore & Permanent Delete:** Archiving categories or items preserves historical bills and stock logs, with options to **Restore** or **Delete permanently** from the Archive tab.
- **Custom & AI Catalog Media:** Upload photos from PC or generate descriptions and product/category visuals with AI (with smart category/item-matched SVG fallbacks).

### 3. Configurable Loyalty, Promos, Receipts & Analytics
- **Store-Controlled Loyalty Points:** Enable/disable loyalty points per store and configure earn percentage, ₹ value per point, minimum order amount, and expiry date.
- **Tax Invoice & Refund Receipts:** Printable receipts featuring the store's logo, address, phone, email, GSTIN, item breakdown, refund reason, loyalty summary, and **Powered by HisabKitab** branding.
- **Dashboard & Demand Forecasting:** Lifetime, monthly (Lakh/Crore formatted), and daily revenue metrics, payment channel breakdown, date-range filters, order CSV export, and AI demand forecasting.

### 4. Multilingual & Multimodal Gemini AI Assistant
- **Live Store & General Q&A:** Floating and full-page AI Assistant connected to the store's live `inventoryCatalog`, `categories`, `storeProfile`, and sales metrics — supports text, voice input/speech, image upload, and camera snapshots in multiple languages.
- **AI Auto-Fill & Operations:** Auto-fill item SKU, GST, description, and image; auto-fill category description and illustration; scan supplier invoices; generate restock & purchase plans.

---

## Gemini API Key Setup

Keep your Gemini API key out of source files and Git commits. Create a key at <https://aistudio.google.com/apikey> and run the helper from `Retail-billingSystem-main`:

```powershell
powershell.exe -ExecutionPolicy Bypass -File .\configure-gemini.ps1
```

Open a new terminal afterward so the backend picks up the environment variable. To verify HTTPS connectivity to Gemini:

```powershell
Test-NetConnection generativelanguage.googleapis.com -Port 443
```

---

## Running Locally

### Start the Backend and Frontend Together
From the workspace root (the folder containing `package.json` and `dev.mjs`), run:
```powershell
npm run dev
```
This starts the frontend on `http://localhost:5174/` and the backend in the same terminal. If MySQL is running on port 3306 (or `SPRING_DATASOURCE_URL` is set), the launcher uses MySQL; otherwise it uses persistent H2, which has separate accounts and data. Keep the terminal open while using the app.
To switch databases, stop the current backend with `Ctrl+C`, start or configure MySQL, then run `npm run dev` again.
For local email signup without SMTP, the H2 development profile prints the one-time verification code in this terminal. This fallback is disabled outside the development profile; configure SMTP to deliver codes by email.
Successful password sign-ins, Google sign-ins, and account sign-ups queue an account activity email to the account's registered email address. For local delivery, create or edit `Retail-billingSystem-main/.env` and add only the SMTP settings shown in `.env.example` (or fill every placeholder before copying the full sample, since it also contains database settings). Then restart the backend. The launcher loads that file for the backend; existing shell environment variables take precedence. Email alerts are best effort and do not block authentication or registration.
For Google sign-in, the OAuth Web client must authorize both local origins `http://localhost:5174` and `http://127.0.0.1:5174`, and its client ID must match in the frontend and backend.

### Option 1: Full App (MySQL + Vite) from Workspace Root
Install frontend dependencies once:
```powershell
cd Retail-billingSystem-main/client
npm install
```

Start the MySQL backend (`http://localhost:8080`):
```powershell
cd Retail-billingSystem-main
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=mysql-dev,local"
```

Start your local MySQL service first. Check that `Test-NetConnection localhost -Port 3306` returns `TcpTestSucceeded: True`.

Start the React frontend (`http://127.0.0.1:5174/`):
```powershell
cd Retail-billingSystem-main/client
npm run dev -- --host 127.0.0.1
```

### Option 2: Zero-Setup Development Mode (Persistent H2)
```powershell
cd Retail-billingSystem-main
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local,dev"
```

Keep `dev` last so its H2 datasource settings take precedence over any MySQL settings in `application-local.properties`.

### Environment & Database Notes
- Local Spring Boot runs load an optional `.env` from the backend project directory (or the nested backend directory when launched from the workspace root); set `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD`, and `SMTP_FROM` there for sign-in alerts and email OTPs. Environment variables supplied by the shell or deployment take precedence.
- Configure `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, and `JWT_SECRET_KEY` (at least 32 characters) for MySQL/production runs (see `.env.example`).
- MySQL schemas are managed with Flyway migrations (`V2` through `V12` in `src/main/resources/db/migration`).
- Import `postman_collection.json` for API testing across auth, stores, catalog, orders, and AI endpoints.

---

## Testing & Verification

### Backend Tests
```powershell
cd Retail-billingSystem-main
.\mvnw.cmd test
```

### Frontend Lint, Tests & Production Build
```powershell
cd Retail-billingSystem-main/client
npm run lint
npm test
npm run build
```

### Docker Compose
```powershell
copy .env.example .env
# Fill in GEMINI_API_KEY and required secrets inside .env
# For Google admin sign-in, set GOOGLE_CLIENT_ID and VITE_GOOGLE_CLIENT_ID to the same Web client ID.
# For signup/sign-in alerts and email OTPs, set SMTP_USERNAME/SMTP_FROM to your sender and SMTP_PASSWORD to its SMTP password (for Gmail, use a Google App Password).
docker compose up --build
```
