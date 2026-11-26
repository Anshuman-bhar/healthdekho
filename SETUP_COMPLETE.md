# ✅ HealthDekho Capstone Project - Setup Complete

**Setup Date:** November 24, 2026, 11:30 AM IST

## 🎉 All Services Running Successfully!

### Service Status

| Service | Port | Status | Technology |
|---------|------|--------|-----------|
| **Database** | 5432 | ✅ Running | PostgreSQL 17.10 |
| **Backend** | 8080 | ✅ Running | Spring Boot 3.5.7, Java 21 |
| **Frontend** | 5173 | ✅ Running | React + Vite 7.3.8 |

---

## 🌐 Access Your Application

**Frontend URL:** `http://localhost:5173/`

### Demo Credentials

You can sign in with any of these demo accounts:

- **Email:** `aarav.sharma@example.com`
- **Email:** `meera.iyer@example.com`
- **Email:** `rohan.verma@example.com`
- **Password:** `DemoHealth123!` (for all accounts)

---

## 🛠 Backend Endpoints

**API Base URL:** `http://localhost:8080/api/v1`

The backend provides REST endpoints for:
- User authentication & JWT tokens
- Customer profiles & policies
- Insurance product recommendations (with AI integration)
- Premium payment management
- Policy search & filtering

---

## 📊 Database Connection

**Connection Details:**
- **Host:** localhost
- **Port:** 5432
- **Database:** healthdekho
- **User:** healthdekho
- **Password:** `${DB_PASSWORD}` (from `.env` file)

**Connection String:**
```
jdbc:postgresql://localhost:5432/healthdekho
```

**Database Migrations:** Flyway automatically applied 4 migrations on startup

---

## 📁 Project Structure

```
Capstone Project/
├── backend/              # Spring Boot application (port 8080)
│   ├── src/
│   │   ├── main/java/com/healthdekho/
│   │   │   ├── HealthDekhoApplication.java
│   │   │   ├── SecurityConfiguration.java
│   │   │   ├── controller/
│   │   │   ├── service/
│   │   │   ├── repository/
│   │   │   ├── entity/
│   │   │   └── dto/
│   │   ├── resources/
│   │   │   ├── application.yml
│   │   │   ├── application-demo.yml
│   │   │   └── db/migration/  (Flyway scripts)
│   ├── pom.xml           # Maven dependencies
│   └── mvnw.cmd          # Maven wrapper
│
├── frontend/             # React application (port 5173)
│   ├── src/
│   │   ├── components/
│   │   ├── pages/
│   │   ├── App.tsx
│   │   └── main.tsx
│   ├── package.json
│   ├── vite.config.ts
│   └── tsconfig.json
│
├── tests/                # Acceptance tests
│   └── demo-acceptance.mjs
│
├── compose.yaml          # Docker Compose (for PostgreSQL)
├── .env                  # Environment variables (auto-generated)
└── README.md             # Project documentation
```

---

## 🔧 Environment Variables

The following variables were configured in `.env`:

```
DB_PASSWORD=<set in .env; never commit>
JWT_KEY=<set in .env; never commit>

SPRING_PROFILES_ACTIVE=demo
```

For AI recommendations also set (non-secret) before starting the backend; AWS credentials come from your AWS profile or environment, not from this project:

```
AWS_REGION=ap-south-1
BEDROCK_MODEL_ID=apac.amazon.nova-lite-v1:0
```

**Important:** Keep these variables consistent across restarts, especially `DB_PASSWORD` for existing database volumes. A backend started before the Bedrock change must be restarted (rebuild with `.\mvnw.cmd clean package`) to pick it up.

---

## 📋 Key Features (FR-1 through FR-5)

| ID | Feature | Status |
|----|---------|--------|
| **FR-1** | User Authentication & Dashboard | ✅ Working |
| **FR-2** | AI Recommendations | ✅ Verified live with Amazon Bedrock (`AWS_REGION` + `BEDROCK_MODEL_ID` required; restart backend after setting) |
| **FR-3** | Policy Registration | ✅ Working |
| **FR-4** | Premium Payment Processing | ✅ Working |
| **FR-5** | Policy Search & Filtering | ✅ Working |

---

## 🧪 Testing

### Run Backend Tests
```powershell
cd backend
.\mvnw.cmd test
```

### Run Frontend Tests & Build
```powershell
cd frontend
npm test
npm run build
```

### Run End-to-End Acceptance Tests
```powershell
# First, ensure TEST_API_URL and DEMO_PASSWORD are set
$env:TEST_API_URL = "http://localhost:8080/api/v1"
$env:DEMO_PASSWORD = "DemoHealth123!"
node tests\demo-acceptance.mjs
```

---

## 📝 Backend Architecture

**Technology Stack:**
- **Framework:** Spring Boot 3.5.7
- **Language:** Java 21
- **Database:** PostgreSQL 17.10
- **ORM:** Hibernate + Spring Data JPA
- **Authentication:** JWT (Bearer tokens)
- **Migration:** Flyway DB
- **Build:** Maven 3.9+

**Key Components:**
- REST controllers for API endpoints
- Transactional services for business logic
- Record DTOs for data transfer
- PostgreSQL schema with Flyway migrations

**Database Schema:**
```
customer
  ├── customer_policy  (1:N with insurance_product)
  │   ├── premium_installment
  │   │   └── premium_payment
  │   └── ai_recommendation_request
  │       └── ai_recommendation_item
  └── ai_recommendation_request
      └── ai_recommendation_item (N:N with insurance_product)
```

---

## 🎨 Frontend Architecture

**Technology Stack:**
- **Framework:** React 19 with TypeScript
- **Build Tool:** Vite 7.3.8
- **UI:** React components
- **HTTP Client:** Axios (via proxy to backend)
- **State Management:** React Hooks

**Key Features:**
- Authentication flow with JWT
- Dashboard with policy overview
- Product catalog & recommendation engine
- Payment processing interface
- Policy search functionality

**Development Proxy:**
Requests to `/api/*` are proxied to `http://localhost:8080` via Vite's development server.

---

## 🚀 Next Steps

1. **Open Frontend:** Navigate to `http://localhost:5173/`
2. **Sign In:** Use any demo account credentials above
3. **Explore Features:**
   - View dashboard and existing policies
   - Browse insurance products
   - Request AI recommendations
   - Register new policies
   - Make premium payments
   - Search policies

---

## 🔐 Security Notes

- ✅ Passwords stored in `.env` (not in source code)
- ✅ JWT tokens for authentication
- ✅ HTTPS required for production (with `FRONTEND_ORIGIN` configuration)
- ⚠️ **IMPORTANT:** Do NOT use the `demo` profile in production
- ⚠️ **IMPORTANT:** Credentials are public demo identities, not production data

---

## 📞 Troubleshooting

### Backend won't start
1. Check if port 8080 is free: `Test-NetConnection localhost -Port 8080`
2. Verify PostgreSQL is running: `Test-NetConnection localhost -Port 5432`
3. Check database password matches in `.env`

### Frontend build errors
1. Clear node_modules: `Remove-Item node_modules -Recurse -Force`
2. Reinstall: `npm ci`
3. Clear cache: `npm cache clean --force`

### Database connection failed
1. Verify PostgreSQL service is running
2. Check password in `.env` file
3. Confirm database user exists: `healthdekho` role

### Port already in use
```powershell
# Find process using the port
netstat -ano | Select-String ":8080"

# Kill the process (replace XXXX with PID)
taskkill /PID XXXX /F
```

---

## 📚 Documentation

- **README.md** - Project overview and requirements
- **compose.yaml** - Docker Compose configuration
- **Backend:** See `backend/pom.xml` for dependencies
- **Frontend:** See `frontend/package.json` for dependencies

---

**Setup Completed Successfully! 🎉**

Your HealthDekho insurance portal is ready for development and testing.
