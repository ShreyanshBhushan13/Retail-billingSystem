# ÃƒÆ’Ã‚Â°Ãƒâ€¦Ã‚Â¸ÃƒÂ¢Ã¢â€šÂ¬Ã‚ÂºÃƒÂ¢Ã¢â€šÂ¬Ã¢â€žÂ¢ Retail Billing Software (AI-Powered POS System)

A full-stack, production-styled **Retail Billing & POS Application** built with **Spring Boot 3.5.16**, **React 19 (Vite)**, **MySQL**, **Razorpay**, and **Google Gemini 3.5 Flash Lite**.

---

## ÃƒÆ’Ã‚Â¢Ãƒâ€¦Ã¢â‚¬Å“Ãƒâ€šÃ‚Â¨ Key Features

### 1. Core POS & Checkout Engineering
- **Real-Time Inventory Deduction & Concurrency Safety:** Orders deduct `stockQuantity` inside `@Transactional` using pessimistic row locking (`LockModeType.PESSIMISTIC_WRITE`) to prevent overselling.
- **Automatic Stock Rollback & Stale Order Cleanup:** Cancelling/failing a Razorpay UPI order restores deducted stock immediately, and a `@Scheduled` job expires abandoned `PENDING` orders after 15 minutes.
- **Server-Side Pricing & Item-Wise GST:** Prices, item GST rates (0%, 5%, 12%, 18%, 28%), discounts, and grand totals are computed authoritatively on the backend.
- **Payment Modes + Split Payments:** Supports **Cash** (with Cash Tendered & Change Return calculator), **UPI (Razorpay)** with HMAC-SHA256 signature verification & `/payments/webhook`, and **Split (Cash + UPI)**.
- **Hold / Park Bill & Keyboard Shortcuts:** Park multi-customer carts at the counter and resume with one click; shortcuts `F2` (Barcode/SKU scan), `F8` (Cash), `F9` (UPI).
- **Barcode / SKU Scan & Bulk CSV Import:** Scan SKU/barcodes directly at checkout or bulk-import inventory via `.csv` upload.

### 2. Customer Loyalty, Promos, Refunds & Governance
- **Customer Loyalty Lookup:** Auto-lookup returning customers by phone number, earn 1 point per ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡Ãƒâ€šÃ‚Â¹100 spent, and redeem points at checkout.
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

## ÃƒÆ’Ã‚Â°Ãƒâ€¦Ã‚Â¸Ãƒâ€¦Ã‚Â¡ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬ Running Locally

### Start the full app with one command
From the workspace folder that contains this project folder, run:
```powershell
npm run dev
```
This starts the Spring Boot backend and Vite frontend together. Open `http://127.0.0.1:5173`. Java 17+ and Maven must be installed, and frontend dependencies must be installed once with `cd Retail-billingSystem-main/client; npm install` from the workspace folder.

### Zero-Setup Development Run (`dev` profile with persistent H2)
```powershell
.\mvnw spring-boot:run "-Dspring-boot.run.profiles=dev,local"
```
### Sign up and roles
The login page has a **Sign up** link. On a fresh database, the first signup becomes the admin and opens **Team roles and access**. Admins can create cashier accounts directly from that page by entering the cashier's name, email, and password; the cashier can then sign in with those credentials. Later self signups wait for admin approval. Passwords must be 8 to 64 characters. No demo accounts or email setup are used.

This is currently a single-store app, not a multi-store system. The first signup is the store's administrator; later signups become pending users in that same app. Products, inventory, orders, categories, and store settings are shared globally, so another signup does not create a new store or a separate catalog.

Import `postman_collection.json` for the combined account, cashier, store, and Gemini requests. For an admin already created in the app, set the `userId` and `password` collection variables, send **Admin sign in**, then send **Admin creates cashier account** or a store/Gemini request.

Keep `JWT_SECRET_KEY` unique and at least 32 characters; startup rejects the development fallback outside `dev`, `local`, or `mysql-dev` profiles.

```powershell
.\mvnw spring-boot:run
```

### Backend (MySQL development profile)
Set `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, and `SPRING_DATASOURCE_PASSWORD` for your local MySQL server. Use the same Postman account flow:
```powershell
mvn spring-boot:run "-Dspring-boot.run.profiles=mysql-dev,local"
```

### Database backup and restore
Manage ÃƒÂ¢Ã¢â‚¬Â Ã¢â‚¬â„¢ Settings can download a Retail POS JSON backup and restore one. A restore replaces rows in the connected schema, so keep a current backup and restore only a matching backup for that database. The opt-in MySQL integration test runs against a uniquely named temporary schema and removes it after the test.

The MySQL schema uses Flyway migration `V2__inventory_lifecycle_and_purchase_orders.sql`; existing non-empty schemas are baselined at version 1. H2 development runs keep Flyway disabled. Hibernate `ddl-auto=update` remains enabled for compatibility with older installations while the existing core schema is brought under full migration control.

To verify MySQL backup/restore on your machine, run this only if the configured MySQL user can create and drop databases:
```powershell
mvn test "-Dmysql.backup.integration=true" -Dtest=DatabaseBackupMySqlIntegrationTest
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
