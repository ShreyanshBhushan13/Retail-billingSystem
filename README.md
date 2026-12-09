# ðŸ›’ Retail Billing Software (AI-Powered POS System)

A full-stack, production-styled **Retail Billing & POS Application** built with **Spring Boot 3.2.5**, **React 19 (Vite)**, **MySQL**, **Razorpay**, and **Google Gemini 3.5 Flash Lite**.

---

## âœ¨ Key Features

### 1. Core POS & Checkout Engineering
- **Real-Time Inventory Deduction & Concurrency Safety:** Orders deduct `stockQuantity` inside `@Transactional` using pessimistic row locking (`LockModeType.PESSIMISTIC_WRITE`) to prevent overselling.
- **Automatic Stock Rollback & Stale Order Cleanup:** Cancelling/failing a Razorpay UPI order restores deducted stock immediately, and a `@Scheduled` job expires abandoned `PENDING` orders after 15 minutes.
- **Server-Side Pricing & Item-Wise GST:** Prices, item GST rates (0%, 5%, 12%, 18%, 28%), discounts, and grand totals are computed authoritatively on the backend.
- **Payment Modes + Split Payments:** Supports **Cash** (with Cash Tendered & Change Return calculator), **UPI (Razorpay)** with HMAC-SHA256 signature verification & `/payments/webhook`, and **Split (Cash + UPI)**.
- **Hold / Park Bill & Keyboard Shortcuts:** Park multi-customer carts at the counter and resume with one click; shortcuts `F2` (Barcode/SKU scan), `F8` (Cash), `F9` (UPI).
- **Barcode / SKU Scan & Bulk CSV Import:** Scan SKU/barcodes directly at checkout or bulk-import inventory via `.csv` upload.

### 2. Customer Loyalty, Promos, Refunds & Governance
- **Customer Loyalty Lookup:** Auto-lookup returning customers by phone number, earn 1 point per â‚¹100 spent, and redeem points at checkout.
- **Promo Codes:** Admin-managed percentage/flat coupons with minimum order caps and expiry dates.
- **Order Refunds, Filters & CSV Export:** Filter orders by keyword, payment method, status, and date range; export CSV; view/print tax receipts; issue refunds that restore stock and revert loyalty points.
- **Audit Trail:** Tracks order creation, refunds, restocks, item deletions, and promo changes with cashier/admin identity.

### 3. Gemini AI Store Copilot (`gemini-3.5-flash-lite`)
- **Ask Your Store (Natural-Language Q&A):** Query live sales, payment splits, top sellers, and low-stock risks from the Dashboard.
- **AI Smart Restock Advisor:** Generates urgency levels and suggested reorder quantities from low-stock items and 30-day sales velocity.
- **Multimodal Product Auto-Fill:** Upload a product image in Manage Items to auto-suggest name, category, description, price, and GST rate using Gemini Vision.
- **Structured Business Summary:** Generates structured JSON executive highlights, product insights, and growth recommendations from aggregated SQL metrics.

---

## Gemini API Key Setup

Keep the Gemini key out of source files and chat. Create a fresh key at https://aistudio.google.com/apikey. From the project folder, run `powershell.exe -ExecutionPolicy Bypass -File .\configure-gemini.ps1`; the helper asks for the key using hidden input and saves it to your Windows user environment. Open a new terminal after saving the variable so the backend can read it. The backend reads this value through application-local.properties without storing the key in that file.

To check whether the backend machine can reach Gemini over HTTPS, run this in PowerShell:

```powershell
Test-NetConnection generativelanguage.googleapis.com -Port 443
```

The result should show TcpTestSucceeded : True. If it shows False, check the computer internet connection, VPN, firewall, or proxy.

Start the local backend from the project folder:

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev,local"
```

AI requests use your Google AI Studio quota and may be subject to its limits or billing settings.


---

## ðŸš€ Running Locally

### Zero-Setup Local Run (`dev` profile with persistent H2 + seeded catalog)
```powershell
.\mvnw spring-boot:run "-Dspring-boot.run.profiles=dev,local"
```
Default seeded accounts:
- **Admin:** `admin@store.com` / `admin123`
- **Cashier:** `cashier@store.com` / `cashier123`
- **Sample Promo Code:** `SAVE10`

### Backend (MySQL)
```powershell
.\mvnw spring-boot:run
```

### Frontend
```powershell
cd client
npm install
npm run dev
```

### Docker Compose
```powershell
copy .env.example .env
# Fill in GEMINI_API_KEY and secrets inside .env
docker compose up --build
```
