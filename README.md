# Reverb

**A Persian (RTL) marketplace for second-hand goods, built with Spring Boot, PostgreSQL and vanilla JavaScript.**

Sellers publish listings with category-specific attributes, an admin moderates them, and buyers search, message sellers and leave ratings. Reverb is a classifieds marketplace: there is no payment, checkout or shipping.

`Java 21` · `Spring Boot 4.1.0` · `Spring Security` · `Spring Data JPA` · `PostgreSQL` · `Cloudinary` · `HTML/CSS/JS`

> **Status:** learning project in active development. The backend covers more than the UI currently connects to. See [Known limitations](#known-limitations).

---

## Features

| Feature | Backend | Web UI |
|---|---|---|
| Register, log in, log out (session-based) | ✅ | ✅ |
| Search by keyword, category, city and price, with pagination | ✅ | ⚠️ Keyword and category only; changing the sort breaks |
| Public listing details | ✅ | ✅ |
| Create and edit listings, upload images | ✅ | ✅ |
| Buyer–seller messaging (HTTP, not real-time) | ✅ | ⚠️ Seller replies can reach the wrong buyer |
| Seller ratings and reviews | ✅ | ✅ (signed-in users) |
| My listings dashboard | ✅ | ❌ Does not read the paginated response |
| Favorites | ✅ | ❌ Calls the wrong URLs |
| Moderation and user administration | ✅ | ❌ Admin pages call missing endpoints |
| Delete a listing | ❌ Returns success, deletes nothing | — |

---

## Architecture

A single Spring Boot application (not microservices) with a layered design. The frontend is static HTML served by Spring.

```mermaid
flowchart LR
    B["Browser<br/>HTML + Fetch API"] --> S["Spring Security<br/>session + CSRF"]
    S --> C[Controllers]
    C --> V[Services]
    V --> R[JPA Repositories]
    R --> D[(PostgreSQL)]
    V --> CL[Cloudinary]
```

- **Controllers** map HTTP requests and read the logged-in user.
- **Services** hold the business rules: ownership, moderation states, attribute validation and rating averages. (The category list is the exception and reads its repository directly.)
- **Repositories** use Spring Data JPA, plus JPQL for search and conversation lookup.
- **DTOs** shape most read responses. Listing create/update and message sending accept model objects directly.
- **GlobalExceptionHandler** turns exceptions into `ProblemDetail` responses. The upload endpoint uses its own `ErrorResponse`.

### Project structure

```text
backend/
  pom.xml
  src/main/java/org/example/secondhandweb/
    config/  controller/  service/  Repository/
    model/   dto/  mapper/  exception/  myEnum/
  src/main/resources/application.properties
  src/test/java/
frontend/
  *.html   admin/   css/   js/
Dockerfile
```

| Page | Purpose |
|---|---|
| `index.html` | Browse, search, sort |
| `ad-detail.html` | Details, owner editing, reviews |
| `create-ad.html` | New listing with dynamic attribute fields |
| `login.html`, `register.html` | Accounts |
| `my-ads.html`, `favorites.html` | Personal dashboards |
| `inbox.html` | Messaging (`chat.html` is an older, unlinked page) |
| `admin/pending-ads.html`, `admin/users.html` | Admin panel |

`js/api.js` wraps the REST calls and CSRF header, `js/auth.js` manages UI login state and `js/common.js` holds shared components. `js/script.js` (an old Supabase prototype) and `js/util.js` are not loaded by any page.

---

## Authentication and security

```mermaid
sequenceDiagram
    participant B as Browser
    participant A as Spring Boot
    participant DB as PostgreSQL
    B->>A: GET a page
    A-->>B: XSRF-TOKEN cookie
    B->>A: POST /api/users/login + X-XSRF-TOKEN
    A->>DB: Load user, verify BCrypt hash
    A-->>B: Session cookie + user DTO
    B->>A: Later requests with session cookie
```

- **Sessions, not JWT.** The session ID is changed on login to prevent session fixation. `localStorage` only caches user info for the UI.
- **Roles:** `USER` and `ADMIN`. Routes under `/api/advertisements/admin/**` and `/api/users/admin/**` require `ADMIN`.
- **CSRF** stays enabled, using `CookieCsrfTokenRepository` and `SpaCsrfTokenRequestHandler`. JavaScript echoes the cookie in the `X-XSRF-TOKEN` header.
- **Ownership** is checked before a listing is edited or marked sold.
- **Uploads** require login and an `image/*` content type (as declared by the client). Limits are 5 MB per file and 25 MB per request. The 8-photo cap is enforced only in the UI.
- **CORS** is configured for localhost ports 3000, 8080 and 5500, but is not wired into the security filter chain. Serve the UI from the same origin as the API.

This project has not had a security audit.

---

## Database design

Domain records reference each other by **string ID**, with no `@ManyToOne` / `@OneToMany` mappings. In the diagram, dashed lines are logical references without foreign keys; solid lines are JPA element collections.

```mermaid
erDiagram
    users ||..o{ advertisements : owns
    categories ||..o{ advertisements : classifies
    categories ||..o{ attribute_rules : defines
    categories |o..o{ categories : "parent of"
    advertisements ||..o{ conversations : about
    users ||..o{ conversations : "buys or sells"
    users ||..o{ reviews : "writes or receives"
    advertisements ||..o{ reviews : about
    users ||--o{ user_favorites : has
    advertisements ||--o{ ad_images : has
    advertisements ||--o{ ad_attributes : has
    conversations ||--o{ conversation_messages : contains
```

| Table | Key columns |
|---|---|
| `users` | UUID `id`, unique `username` and `email`, BCrypt `password`, `phone_num`, `full_name`, `role`, `enabled`, `average_rating`, `total_ratings_count` |
| `advertisements` | `id`, `title`, `description`, `price`, `city`, `category_id`, `owner_id`, `status`, `rejection_reason`, `created_at` |
| `categories` | `category_id`, `name`, `parent_category_id` |
| `attribute_rules` | `attribute_id`, `category_id`, `attribute_name`, `required` |
| `conversations` | `id` (`buyerId_adId`), `advertisement_id`, `seller_id`, `buyer_id`, last-message fields |
| `conversation_messages` | `sender_id`, `content`, `sent_at`, `msg_order` (embedded, not an entity) |
| `reviews` | `id` (`reviewerId_adId`), `reviewer_id`, `seller_id`, `advertisement_id`, `score`, `comment`, `created_at` |

Phone uniqueness is checked in the service, not by a database constraint.

---

## Core business rules

### Listing lifecycle

```mermaid
stateDiagram-v2
    [*] --> PENDING_REVIEW : create
    PENDING_REVIEW --> ACTIVE : admin approves
    PENDING_REVIEW --> REJECTED : admin rejects with reason
    ACTIVE --> SOLD : owner marks sold
    ACTIVE --> PENDING_REVIEW : owner edits
    REJECTED --> PENDING_REVIEW : owner edits
    SOLD --> PENDING_REVIEW : owner edits
```

- Only `ACTIVE` listings appear in search. Other statuses are visible to the owner and admins.
- Approval currently has no status check, so an admin can also activate a rejected or sold listing.
- `DELETED` exists in the enum but is never assigned.

### Category-specific attributes

A car needs mileage; a phone needs storage capacity. `attribute_rules` defines these per category. If a category has no rules of its own, its parent's rules apply. The UI builds the form from them, and the service rejects a new listing that is missing a required value.

### Messaging

The buyer starts a conversation about a listing. Its ID is derived from buyer and listing, so there is one thread per pair. Only the two participants can read it. Messages are saved over ordinary HTTP; there are no WebSockets.

### Reviews

Score must be 1–5, self-reviews are blocked and each buyer can review a listing once. The reviewer must have a conversation about that listing. A completed sale is **not** required. The seller's average is updated and rounded to two decimals.

---

## API reference

**Access:** 🌐 public · 🔒 signed in · 🛡️ admin. Every `POST`, `PUT`, `PATCH` and `DELETE` needs the CSRF header.

### Users — `/api/users`

| Method | Path | Access | Notes |
|---|---|---|---|
| POST | `/register` | 🌐 | `username`, `password`, `email`, `phoneNum`, `fullName` |
| POST | `/login` | 🌐 | `username`, `password` → user DTO |
| POST | `/logout` | 🔒 | Ends the session |
| GET | `/me` | 🔒 | Current user |
| GET | `/me/favorites` | 🔒 | List of listings |
| POST / DELETE | `/me/favorites/{adId}` | 🔒 | Add / remove |
| GET | `/admin/all-users` | 🛡️ | Accounts with role `USER` |
| PATCH | `/admin/block/{userId}`, `/admin/unblock/{userId}` | 🛡️ | Toggle `enabled` |

Registration requires a password of 8+ characters, a valid email, a full name and an 11-digit phone number starting with `09`.

### Listings — `/api/advertisements`

| Method | Path | Access | Notes |
|---|---|---|---|
| GET | `/search` | 🌐 | `keyword`, `categoryId`, `city`, `minPrice`, `maxPrice`, `page`, `size`, `sort` |
| GET | `/{id}` | 🌐 | Detail DTO with seller rating and attributes |
| GET | `/own` | 🔒 | Paginated |
| POST | `/create` | 🔒 | See example |
| PUT | `/own/{advertisementId}` | 🔒 owner | Body `id` must match the path; returns to review |
| PATCH | `/own/{adId}/sold` | 🔒 owner | Must be `ACTIVE` |
| DELETE | `/own/{adId}` | 🔒 owner | **Not implemented** |
| GET | `/admin/pending` | 🛡️ | Paginated |
| POST | `/admin/{id}/approve` | 🛡️ | |
| POST | `/admin/{id}/reject?reason=` | 🛡️ | Reason required |
| DELETE | `/admin/{id}` | 🛡️ | **Not implemented** |

Pages are zero-based with a maximum size of 100. Sort by entity fields, for example `sort=createdAt,desc` or `sort=price,asc`.

```http
POST /api/advertisements/create
Content-Type: application/json
X-XSRF-TOKEN: <token>

{
  "title": "Used phone",
  "description": "Works well",
  "price": 5000000,
  "city": "تهران",
  "categoryId": "PHONES",
  "specificAttributes": { "Condition": "خوب" },
  "imageUrls": ["<url returned by /api/upload>"]
}
```

### Categories, chat, uploads, reviews

| Method | Path | Access | Notes |
|---|---|---|---|
| GET | `/api/categories` | 🌐 | All categories |
| GET | `/api/categories/{id}/attributes` | 🔒 | Attribute rules |
| POST | `/api/chats/send?advertisementId=` | 🔒 | `{ "content": "..." }` |
| GET | `/api/chats/conversations` | 🔒 | Inbox previews, newest first |
| GET | `/api/chats/conversations/{id}/messages` | 🔒 participant | History |
| POST | `/api/upload` | 🔒 | Multipart field `file` → `{ "url": "..." }`, stored in `reverb_ads` |
| POST | `/api/ratings/submit/{advertisementId}` | 🔒 | `{ "score": 5, "comment": "..." }` |
| GET | `/api/ratings/user/{sellerId}/reviews` | 🔒 | Seller's reviews |

A seller replying through the API selects the buyer by putting the buyer's ID in `senderId`. The server then records the seller as the real sender.

**Errors:** `400` invalid input · `401` failed login · `403` not signed in, not allowed, blocked or bad CSRF token · `404` missing record · `409` duplicate · `500` unexpected. Unknown routes, malformed JSON and missing parameters currently also return `500`.

---

## Getting started

### Prerequisites

- JDK 21
- PostgreSQL on `localhost:5432`
- A Cloudinary account

Maven is not required; the wrapper is included in `backend/`.

### 1. Create the database

```sql
CREATE DATABASE secondhand_db;
```

Hibernate creates the tables on first start (`ddl-auto=update`).

### 2. Configure

Environment variables override `application.properties`. In Windows CMD, from the repository root:

```bat
cd backend
set SPRING_DATASOURCE_USERNAME=your_db_user
set SPRING_DATASOURCE_PASSWORD=your_db_password
set CLOUDINARY_CLOUDNAME=your_cloud_name
set CLOUDINARY_APIKEY=your_api_key
set CLOUDINARY_APISECRET=your_api_secret
set SPRING_WEB_RESOURCES_STATICLOCATIONS=file:../frontend/,classpath:/static/
```

The last line replaces a machine-specific path in the properties file. Set `SPRING_DATASOURCE_URL` if your database is elsewhere.

### 3. Run

```bat
mvnw.cmd spring-boot:run
```

On macOS or Linux, use `export` instead of `set` and run `sh mvnw spring-boot:run`. Then open <http://localhost:8080>.

### 4. Add categories and an admin

A fresh database has no categories, so listings cannot be created until you add some. The UI shows **subcategories** only.

```sql
INSERT INTO categories (category_id, name, parent_category_id) VALUES
  ('ELECTRONICS', 'کالای دیجیتال', NULL),
  ('PHONES', 'موبایل', 'ELECTRONICS');

INSERT INTO attribute_rules (attribute_id, category_id, attribute_name, required) VALUES
  ('electronics-condition', 'ELECTRONICS', 'Condition', true);

-- After registering your account:
UPDATE users SET role = 'ADMIN' WHERE username = 'your_username';
```

Log in again after changing the role.

### Docker

The included `Dockerfile` **does not work yet**: it uses Java 17 while the project requires 21, the final image does not include `frontend/`, and the default database address points to the container itself.

---

## Testing

```bat
mvnw.cmd test
```

- `AdvertisementServiceTest`: 63 unit tests (JUnit 5, Mockito, AssertJ) covering creation, editing, ownership, approval, rejection, search, pagination and owner listings.
- `SecondHandWebApplicationTests`: an application context smoke test, which needs the database and configuration above.

Controllers, security rules, chat, reviews, users and the frontend have no automated tests.

---

## Troubleshooting case study: making listings public

**Goal:** visitors should browse and open listings without an account. Instead they got `403 Forbidden`.

| Step | Finding | Fix |
|---|---|---|
| 1. Search failed | The controller demanded a session user | Removed that requirement |
| 2. Details failed | Same check, but owners and admins still need to be recognized | Added `getOptionalUser()`, which may return `null` |
| 3. Still `403` | The **HTML page** `/ad-detail.html` was protected, separately from the API | Permitted the page and the public API routes in `SecurityConfig` |
| 4. Now `500` | Logs showed a `NullPointerException` on `user.getUsername()` | Made DTO construction null-safe |

```java
new AdvertisementDetailDTO(
        advertisement,
        user != null ? user.getUsername() : null,
        seller.getAverageRating());
```

Visibility is still enforced in the service:

```java
boolean isOwner = user != null && advertisement.getOwnerId().equals(user.getId());
boolean isAdmin = user != null && "ADMIN".equals(user.getRole());

if (advertisement.getStatus() != AdStatus.ACTIVE && !isOwner && !isAdmin) {
    throw new IllegalArgumentException("این آگهی در حال حاضر فعال نیست.");
}
```

**Lessons**

- A public feature crosses every layer: page rules, API rules, controller, service and DTO.
- Once a user is optional, every use of it must handle `null`.
- A status code changing from `403` to `500` is progress: the request got further. The server log says where it stopped.
- Permit routes precisely. The current `/api/advertisements/*` rule also matches `/own` and `/create`, which are protected only by the controller's session check.

---

## Known limitations

**Security and data integrity**

- Controllers use a `User` object cached in the session. Saving it (for example, through favorites) can overwrite newer account data, including blocked status and ratings.
- Blocking a user does not end their session, and not every operation checks `enabled`.
- A seller's reply from the inbox sends no buyer ID, so with several buyers on one listing it can go to the wrong one.
- Secrets belong in environment variables, not in `application.properties`. SQL and security `DEBUG` logging should be off in production.

**Broken or incomplete**

- Listing deletion is not implemented.
- `my-ads.html` expects an array but receives a page object. Two of its statistics are hard-coded.
- Favorites call `/api/users/{id}/favorites` instead of `/api/users/me/favorites`.
- Admin pages call `/api/admin/...` routes that do not exist.
- The sort menu sends `newest`, `price-low` and `price-high`, which are not entity fields.
- Price is labelled in dollars on the create form but shown in toman elsewhere.
- The registration page accepts 6-character passwords; the server requires 8.
- Editing validates the old attribute values instead of the new ones.

## Roadmap

1. Load the current user from the database in every controller.
2. Fix the frontend's routes, pagination handling and sort values.
3. Send the buyer ID with seller replies.
4. Implement deletion (or soft delete using `DELETED`).
5. Seed categories automatically and repair the Dockerfile.
6. Add controller and security tests.

---

Built by [fatemeabbasi2007](https://github.com/fatemeabbasi2007) with AI-assisted coding, as a way to learn full-stack development.
