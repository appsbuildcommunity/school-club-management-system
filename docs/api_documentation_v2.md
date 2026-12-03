# Student Club Management System - API Documentation

## Type Definitions

### Enums

```typescript
enum UserRole {
  GUEST = 'GUEST',
  USER = 'USER',
  STUDENT = 'STUDENT',
  ADMIN = 'ADMIN',
}

enum ClubRole {
  MEMBER = 'MEMBER',
  ASSISTANT_MEMBER = 'ASSISTANT_MEMBER',
  CLUB_PRESIDENT = 'CLUB_PRESIDENT',
}

enum Visibility {
  PUBLIC = 'PUBLIC',
  STUDENTS_ONLY = 'STUDENTS_ONLY',
  MEMBERS_ONLY = 'MEMBERS_ONLY',
  HIDDEN = 'HIDDEN',
}

enum AttachmentType {
  IMAGE = 'IMAGE',
  PDF = 'PDF',
  VIDEO = 'VIDEO',
}

enum DemandStatus {
  PENDING = 'PENDING',
  APPROVED = 'APPROVED',
  REJECTED = 'REJECTED',
  CANCELLED = 'CANCELLED',
}

enum Category {
  MANAGE_POSTS = 'MANAGE_POSTS',
  MANAGE_EVENTS = 'MANAGE_EVENTS',
  MANAGE_MEMBERS = 'MANAGE_MEMBERS',
  MANAGE_CLUBS = 'MANAGE_CLUBS',
  MANAGE_USERS = 'MANAGE_USERS',
  VIEW_ENDPOINTS = 'VIEW_ENDPOINTS',
}
```

### Common Structures

```typescript
// User Reference
interface UserReference {
  id: string
  username: string
  firstName: string
  lastName: string
  email: string
  profilePicture: {
    url: string
  }
}

// Club Reference
interface ClubReference {
  id: string
  name: string
  description: string
  profilePicture: {
    url: string
  }
}

// Location
interface Location {
  id: number
  name: string
  internalLocation: boolean
}

// Attachment
interface Attachment {
  attachmentId: string
  type: AttachmentType
  url: string
}

// Comment
interface Comment {
  commentId: string
  content: string
  user: UserReference
  createdAt: string // ISO 8601 date
}

// Pagination
interface Pagination {
  currentPage: number
  totalPages: number
  totalItems: number
}

// Member
interface Member {
  username: string
  firstName: string
  lastName: string
  profilePictureUrl?: string // presigned S3 GET URL (expires after 15 minutes)
  role: ClubRole             // no roleDescription returned by the current API
}

// Club CRUD
interface ClubRequest {
  clubName: string            // required, max 100 chars (@NotBlank @Size(max=100))
  clubFullName?: string       // max 200 chars
  description?: string        // max 1000 chars
  presidentUsername?: string  // optional first president, valid on both create endpoints
}

interface PresidentRequest {
  presidentUsername: string   // required (@NotBlank)
}

interface ClubResponse {
  clubId: number
  clubName: string
  clubFullName?: string
  description?: string
  isCoordinationClub: boolean
  profilePictureUrl?: string // presigned S3 GET URL (expires after 15 minutes)
  memberCount: number
}

interface ClubDetailResponse extends ClubResponse {
  staff: Member[]            // CLUB_PRESIDENT + ASSISTANT_MEMBER only
}

// Endpoint (grantable API capability)
interface EndpointResponse {
  name: string          // unique identifier, e.g. "manage_profiles"
  description: string   // human-readable description
  category: Category    // MANAGE_POSTS | MANAGE_EVENTS | MANAGE_MEMBERS | MANAGE_CLUBS | MANAGE_USERS | VIEW_ENDPOINTS
  privileged: boolean   // true for admin-only endpoints (MANAGE_CLUBS, MANAGE_USERS, VIEW_ENDPOINTS) — grantable only in the coordination club
}

// Club Profile (role template grouping multiple endpoints)
interface ClubProfileRequest {
  name: string            // profile name
  endpoints: string[]     // list of endpoint names included in this profile
}

interface ClubProfileResponse {
  profileId: number
  name: string
  endpoints: string[]     // list of endpoint names included in this profile
}

// Privilege Assignment
interface AssignPrivilegesRequest {
  profileId?: number | null   // if set, grant all endpoints from this profile
  endpoints?: string[] | null // if profileId is null, grant these individual endpoints
}

// Member Privileges View
interface MemberPrivilegesResponse {
  membershipId: number
  privileges: MemberPrivilege[]
}

interface MemberPrivilege {
  endpointName: string      // e.g. "manage_profiles"
  grantedDate: string       // ISO 8601 date
  sources: SourceProfile[]  // which profiles this privilege came from (empty = individual grant)
}

interface SourceProfile {
  profileId: number
  name: string
}
```

---

## Authentication

Users sign in with Google or Facebook. The back end acts as an OAuth2 client, resolves the provider identity to a local `users` row, and issues its own HMAC-signed JWT access token plus an opaque rotating refresh token. Protected endpoints accept the access token as `Authorization: Bearer <token>`. The sign-in UI and the post-login route live in the frontend; the back end only performs the provider handshake.

### Provider discovery

**GET** `/api/auth/providers`

**Authorization:** None

Tells the frontend which sign-in buttons to render. A provider is `true` only when both its client id and client secret are configured.

**Response:** `200 OK`

```json
{
  "google": true,
  "facebook": false
}
```

### Sign-in flow

1. The frontend sends the browser to one of:
   - `GET /oauth2/authorization/google`
   - `GET /oauth2/authorization/facebook`
2. Complete the provider consent screen. The provider redirects to
   `GET /login/oauth2/code/{registrationId}`.
3. The back end creates or loads the local user and redirects to `APP_AUTH_REDIRECT_URI`, a frontend route, with the access and refresh tokens in the fragment:

   ```text
   http://localhost:5173/auth/callback#access_token=<jwt>&refresh_token=<refresh-token>&token_type=Bearer&expires_in=3600&onboarding_required=true
   ```

   `onboarding_required` is `true` until the user saves the onboarding form once, then `false`.

   On failure:

   ```text
   #error=<code>&error_description=<message>
   ```

4. The frontend callback route reads `access_token`, `refresh_token`, `onboarding_required` (or `error`) from `window.location.hash`, stores the tokens, and removes the fragment from the address bar.
5. If `onboarding_required` is `true`, the frontend loads `GET /api/users/me`, renders the prefilled onboarding form, and submits it to `PATCH /api/users/me`.

The fragment is never sent to a server. A one-time code exchange is the recommended follow-up.

### Access token

- Algorithm: `HS256`
- Default lifetime: `PT1H` (`app.jwt.access-ttl`)
- `sub`: local `users.user_id`
- `roles`: array containing the local role (`USER`, `STUDENT`, or `ADMIN`)
- `iss` / `aud`: `app.jwt.issuer` / `app.jwt.audience`

Roles are local database state. `ClubAccessService` resolves the current user by `sub`; controllers use `hasRole('ADMIN')` etc.

### Token lifecycle

- Access tokens are short-lived (default `PT1H`, `JWT_ACCESS_TTL`). Refresh tokens are opaque, long-lived (`P30D`, `JWT_REFRESH_TTL`) and are only stored as a SHA-256 hash in `refresh_token`.
- After a successful social sign-in, the back end redirects to `APP_AUTH_REDIRECT_URI` with both tokens in the fragment:

  ```text
  http://localhost:5173/auth/callback#access_token=<jwt>&refresh_token=<refresh-token>&token_type=Bearer&expires_in=3600&onboarding_required=false
  ```

- Rotate a refresh token: `POST /api/auth/refresh`. The endpoint is public, revokes the old refresh token, issues a new one, and returns a new access token.

  **Request:**
  ```json
  {
    "refreshToken": "<refresh-token>"
  }
  ```

  **Response:** `200 OK`
  ```json
  {
    "accessToken": "<jwt>",
    "refreshToken": "<rotated-refresh-token>",
    "tokenType": "Bearer",
    "expiresIn": 3600
  }
  ```

  **Errors:** `400 Bad Request` when `refreshToken` is missing; `401 Unauthorized` when the token is invalid, expired, or already used.

- Revoke a refresh token on sign-out: `POST /api/auth/logout`. The endpoint is public, is idempotent, and returns `204 No Content`. Revoking a refresh token does **not** invalidate an already-issued access token; rely on the short access-token TTL. A missing `refreshToken` returns `400 Bad Request`; an unknown token still returns `204`.

  **Request:**
  ```json
  {
    "refreshToken": "<refresh-token>"
  }
  ```

- **Reuse detection:** if a refresh token that has already been revoked is used, the back end revokes every active refresh token for that user and returns `401 Unauthorized` with `code` `UNAUTHORIZED`. This helps contain token theft.

- `/api/auth/refresh` and `/api/auth/logout` remain public;`/api/auth/providers` remain public.

### Local account rules

- A provider identity is stored in `oauth_account`, keyed by `(provider, provider_subject)`.
- First sign-in provisions a local user with role `USER`, an email-derived username, provider-derived names, and `onboarding_completed = false`.
- The client saves the onboarding form through `PATCH /api/users/me`, which sets `onboarding_completed = true`. Later sign-ins return `onboarding_required = false`.
- Emails listed in `BOOTSTRAP_ADMIN_EMAILS` receive `ADMIN` on first sign-in.
- An existing local email is **not** auto-linked to a new provider. The service rejects it with `409 CONFLICT`; in the browser flow the frontend receives `#error=account_error&error_description=...`. The user must sign in with the original provider. Explicit account linking is a future authenticated action.
- Google is OIDC and its verified email flag is stored. Facebook is OAuth2-only and is treated as unverified.

### Configuration

| Variable | Purpose |
|----------|---------|
| `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET` | Google OAuth client |
| `FACEBOOK_CLIENT_ID`, `FACEBOOK_CLIENT_SECRET` | Facebook app |
| `FACEBOOK_GRAPH_VERSION` | Graph API version, default `v23.0` |
| `OAUTH2_REDIRECT_BASE_URL` | Public base URL for provider callbacks |
| `APP_AUTH_REDIRECT_URI` | Frontend callback route; tokens/error arrive in the fragment |
| `BOOTSTRAP_ADMIN_EMAILS` | Comma-separated first-login admins |
| `JWT_SECRET` | HMAC key, at least 32 bytes |
| `JWT_ACCESS_TTL` | ISO-8601 lifetime, default `PT1H` |
| `JWT_REFRESH_TTL` | ISO-8601 refresh-token lifetime, default `P30D` |
| `JWT_ISSUER` | Access-token `iss` claim, default `club-management-system` |
| `JWT_AUDIENCE` | Access-token `aud` claim, default `club-management-system-api` |

Provider console redirect URIs:

- `http://localhost:8080/login/oauth2/code/google`
- `http://localhost:8080/login/oauth2/code/facebook`

### Development

- No sign-in pages are served by the back end. The frontend owns the sign-in UI and callback route.
- Point `APP_AUTH_REDIRECT_URI` at the frontend callback (default `http://localhost:5173/auth/callback`).
- The OAuth2 login chain and JWT resource server are always enabled; no Spring profile is required.
- `/api/auth/providers`, `/api/auth/refresh`, and `/api/auth/logout` remain public.

See `docs/oauth_setup.md` for provider console steps.

### Current User

**GET** `/api/users/me`

**Authorization:** Bearer token

Returns the local profile of the authenticated user (looked up by the token's `sub` claim, which is the local `user_id`), plus the user's role and onboarding state.

**Response:** `200 OK`

```json
{
  "userId": 1,
  "username": "string",
  "email": "string",
  "firstName": "string",
  "lastName": "string",
  "profilePictureUrl": "string | null",
  "roles": ["USER"],
  "onboardingCompleted": false
}
```

---

### Get User Profile

**GET** `/api/users/{userId}`

**Authorization:** Bearer token

Returns the local profile of the user with the given `userId`.

**Response:** `200 OK`

```json
{
  "userId": 1,
  "username": "string",
  "email": "string",
  "firstName": "string",
  "lastName": "string",
  "profilePictureUrl": "string | null",
  "roles": ["USER"]
}
```

**Errors:**

- `401 UNAUTHORIZED`: missing or expired access token
- `404 NOT_FOUND`: no user with that `userId`

Onboarding state is only exposed by `GET /api/users/me`; this endpoint does not return `onboardingCompleted`.

---

### Update Current User Profile

**PATCH** `/api/users/me`

**Authorization:** Bearer token

Saves the onboarding/profile form for the authenticated user. This is the endpoint the frontend calls after social sign-in when `onboarding_required=true`. It can also be reused later for profile edits.

The username is trimmed and normalized to lowercase. The first and last names are trimmed. Once saved, `onboardingCompleted` becomes `true`, so the onboarding form is skipped on later sign-ins.

**Request Body:**

```json
{
  "username": "string",
  "firstName": "string",
  "lastName": "string"
}
```

- `username`: required, 3–50 characters, letters/numbers/`.`/`_`/`-`, unique
- `firstName`: required, maximum 50 characters
- `lastName`: optional, maximum 50 characters

**Response:** `200 OK`

```json
{
  "userId": 1,
  "username": "string",
  "email": "string",
  "firstName": "string",
  "lastName": "string",
  "profilePictureUrl": "string | null",
  "roles": ["USER"],
  "onboardingCompleted": true
}
```

**Errors:**

- `400 BAD_REQUEST`: missing/invalid field
- `409 CONFLICT`: username is already taken
- `401 UNAUTHORIZED`: missing or expired access token

---

### Update User Role

**PATCH** `/api/users/{userId}/role`

**Authorization:** `ADMIN` or the `change_user_role` grantable endpoint (privileged — coordination club only; its president always has it)

Switches a user's local role between `USER` and `STUDENT` (idempotent: no-op if the user already has the target role).

**Request Body:**

```json
{
  "role": "STUDENT"
}
```

`role` must be `USER` or `STUDENT` (case-insensitive). `ADMIN` is only granted during bootstrapping through `BOOTSTRAP_ADMIN_EMAILS` on the user's first sign-in.

**Behavior:**

- Registered as the `change_user_role` grantable endpoint (category `MANAGE_USERS`, `privileged = true`), so it can only be granted inside the **coordination club**. `ADMIN` and the coordination club president always pass, as does any coordination-club member holding the grant.
- The change is persisted to the local `users.role` column.
- Access checks that read the local user record reflect the change immediately. Existing sessions that carry a `roles` claim may retain the previous role until the token is refreshed.

**Responses:**

- `200 OK` — role updated
- `400 Bad Request` — `role` is not `USER`/`STUDENT`
- `401 Unauthorized` — missing/invalid token
- `403 Forbidden` — caller is neither `ADMIN` nor holds the `change_user_role` privileged endpoint
- `404 Not Found` — no user with that `userId`

---

### Profile Picture Upload URL

**GET** `/api/users/me/profile-picture/upload-url?name=<filename>`

**Authorization:** Bearer token

Returns a presigned S3 `PUT` URL (and the object `key`) so the app can upload the authenticated user's profile picture directly.

**Response:** `200 OK`

```json
{
  "uploadUrl": "string",
  "key": "string"
}
```

---

## Club Endpoints

Club CRUD and president management. All mutation endpoints below register as grantable endpoints in the `MANAGE_CLUBS` category with `privileged = true`, so — per the privilege model — they can only ever be granted inside the **coordination club** (the "clubs responsible" concept). `ADMIN` bypasses all checks.

### List All Clubs

**GET** `/api/clubs`

**Authorization:** Bearer token (any authenticated user)

**Response:** `200 OK`

```json
[
  {
    "clubId": 1,
    "clubName": "coordination",
    "clubFullName": "School Coordination",
    "description": "Clubs coordination hub",
    "isCoordinationClub": true,
    "profilePictureUrl": null,
    "memberCount": 3
  },
  {
    "clubId": 2,
    "clubName": "chess-club",
    "clubFullName": "Chess Lovers",
    "description": "Weekly chess meetings",
    "isCoordinationClub": false,
    "profilePictureUrl": "https://s3.../clubs/2/picture",
    "memberCount": 25
  }
]
```

**Response Codes:**

- `200 OK` — list returned
- `401 Unauthorized` — missing/invalid token

---

### Get Club Details

**GET** `/api/clubs/{clubName}`

**Authorization:** Bearer token (any authenticated user)

Returns full club info. `staff` contains only the leadership (`CLUB_PRESIDENT` + `ASSISTANT_MEMBER` roles), while `memberCount` covers all members.

**Response:** `200 OK`

```json
{
  "clubId": 2,
  "clubName": "chess-club",
  "clubFullName": "Chess Lovers",
  "description": "Weekly chess meetings",
  "isCoordinationClub": false,
  "profilePictureUrl": "https://s3.../clubs/2/picture",
  "memberCount": 25,
  "staff": [
    {
      "username": "alice",
      "firstName": "Alice",
      "lastName": "Smith",
      "profilePictureUrl": "https://s3.../users/alice/picture",
      "role": "CLUB_PRESIDENT"
    },
    {
      "username": "bob",
      "firstName": "Bob",
      "lastName": "Jones",
      "profilePictureUrl": null,
      "role": "ASSISTANT_MEMBER"
    }
  ]
}
```

**Response Codes:**

- `200 OK` — club found
- `401 Unauthorized` — missing/invalid token
- `404 Not Found` — no club with that name

---

### Create Coordination Club

**POST** `/api/clubs/coordination`

**Authorization:** `ADMIN` only (`hasRole('ADMIN')`) — not a grantable endpoint

Bootstraps the single coordination club (`isCoordinationClub = true`). This is a one-time setup call; it fails with `409` if the coordination club already exists. Like **Create Club**, it may assign an optional first president via `presidentUsername` — useful since only `ADMIN` can change the coordination president later.

**Request Body:** (`ClubRequest`)

```json
{
  "clubName": "coordination",
  "clubFullName": "School Coordination",
  "description": "Clubs coordination hub"
}
```

**Response:** `201 Created` (a `ClubResponse` body)

**Response Codes:**

- `201 Created` — coordination club created
- `400 Bad Request` — validation failed (blank/oversized fields)
- `401 Unauthorized` — missing/invalid token
- `403 Forbidden` — caller is not an `ADMIN`
- `404 Not Found` — `presidentUsername` does not match any user
- `409 Conflict` — coordination club already exists, or another club already uses the name

---

### Create Club

**POST** `/api/clubs`

**Authorization:** `ADMIN` or `create_club` grantable endpoint (privileged)

Creates a regular club. If `presidentUsername` is provided, that user must exist and becomes the club's first member with the `CLUB_PRESIDENT` role.

**Request Body:** (`ClubRequest`)

```json
{
  "clubName": "chess-club",
  "clubFullName": "Chess Lovers",
  "description": "Weekly chess meetings",
  "presidentUsername": "alice"
}
```

**Response:** `201 Created` (a `ClubResponse` body)

**Response Codes:**

- `201 Created` — club created
- `400 Bad Request` — validation failed (blank/oversized fields)
- `401 Unauthorized` — missing/invalid token
- `403 Forbidden` — caller holds neither `ADMIN` nor the `create_club` privileged endpoint
- `404 Not Found` — `presidentUsername` does not match any user
- `409 Conflict` — a club with the same `clubName` already exists

---

### Update Club

**PUT** `/api/clubs/{clubId}`

**Authorization:** `ADMIN` or `update_club` grantable endpoint (privileged)

Updates the club's name, full name and description. The coordination club can be updated like any other club, but its name must stay unique.

**Request Body:** (`ClubRequest`; `presidentUsername` ignored here)

```json
{
  "clubName": "chess-club-new",
  "clubFullName": "Chess Lovers Renamed",
  "description": "New description"
}
```

**Response:** `200 OK` (the updated `ClubResponse`)

**Response Codes:**

- `200 OK` — club updated
- `400 Bad Request` — validation failed
- `401 Unauthorized` — missing/invalid token
- `403 Forbidden` — caller holds neither `ADMIN` nor the `update_club` privileged endpoint
- `404 Not Found` — club not found
- `409 Conflict` — another club already uses the new `clubName`

---

### Delete Club

**DELETE** `/api/clubs/{clubId}`

**Authorization:** `ADMIN` or `delete_club` grantable endpoint (privileged)

Hard-deletes the club. All dependent rows (memberships, join requests, posts, events, profiles, membership history) are removed by database-level `ON DELETE CASCADE` constraints. **The coordination club cannot be deleted** (`409`).

**Response:** `204 No Content`

**Response Codes:**

- `204 No Content` — club deleted
- `401 Unauthorized` — missing/invalid token
- `403 Forbidden` — caller holds neither `ADMIN` nor the `delete_club` privileged endpoint
- `404 Not Found` — club not found
- `409 Conflict` — the target is the coordination club

---

### Change Club President

**PUT** `/api/clubs/{clubId}/president`

**Authorization:** `ADMIN` or `change_club_president` grantable endpoint (privileged)

Hands the presidency to any user:

- The target user does **not** need to be a member already — if they aren't, a new membership with the `CLUB_PRESIDENT` role is created for them.
- If the target is already president of this club **or of any other club** → `409`.
- Targeting the **coordination club** requires `ADMIN` (`403` for anyone else) — only the realm ADMIN can swap the person who controls all privileged endpoint grants.
- The outgoing president is demoted to `MEMBER`. Nothing is written to the membership-history table.

**Request Body:** (`PresidentRequest`)

```json
{
  "presidentUsername": "bob"
}
```

**Response:** `200 OK` (empty body)

**Response Codes:**

- `200 OK` — president changed
- `400 Bad Request` — blank `presidentUsername`
- `401 Unauthorized` — missing/invalid token
- `403 Forbidden` — caller holds neither `ADMIN` nor the `change_club_president` privileged endpoint
- `404 Not Found` — club not found, or no user with that username
- `409 Conflict` — the user is already the president of this club or of another club

---

### Get Club Members

**GET** `/api/clubs/{clubId}/members`

**Authorization:** CLUB_PRESIDENT, ASSISTANT_MEMBER, MEMBER
**Query Parameters:**

- `page` (number, optional): Default 1
- `limit` (number, optional): Default 20, max 100

**Response:** `200 OK`

```json
{
  "members": [
    {
      "username": "string",
      "firstName": "string",
      "lastName": "string",
      "profilePicture": {
        "url": "string"
      },
      "email": "string",
      "membership": {
        "id": "number",
        "clubRole": ClubRole,
        "description": "string",
        "joinedDate": "string" // ISO 8601 date
      }
    }
  ],
  "pagination": Pagination
}
```

---

### Get Join Requests

**GET** `/api/clubs/{clubId}/join-requests`

**Authorization:** CLUB_PRESIDENT, ASSISTANT_MEMBER (with MANAGE_MEMBERS privilege)

**Query Parameters:**

- `page` (number, optional): Default 1
- `limit` (number, optional): Default 20, max 100
- `status` (DemandStatus, optional): Filter by status

**Response:** `200 OK`

```json
{
  "joinRequests": [
    {
      "id": "string",
      "user": UserReference,
      "joinRequestStatus": DemandStatus,
      "joinRequestDate": "string" // ISO 8601 date
    }
  ],
  "pagination": Pagination
}
```

---

### Update Join Request Status

**PUT** `/api/clubs/{clubId}/join-requests/{requestId}`

**Authorization:** CLUB_PRESIDENT, ASSISTANT_MEMBER (with MANAGE_MEMBERS privilege)

**Query Parameters:**

- `status` (DemandStatus, optional): New status

**Response:** `200 OK`

---

### Remove Club Member

**DELETE** `/api/clubs/{clubId}/members/{membershipId}`

**Authorization:** CLUB_PRESIDENT, ASSISTANT_MEMBER (with MANAGE_MEMBERS privilege)

**Response:** `204 No Content`

---

### Update Member Role

**PUT** `/api/clubs/{clubId}/members/{membershipId}`

**Authorization:** CLUB_PRESIDENT, ASSISTANT_MEMBER (with MANAGE_MEMBERS privilege)

**Query Parameters:**

- `role` (ClubRole, optional): New role

**Response:** `200 OK`

---

### Assign Assistant Member Privileges

**PUT** `/api/clubs/{clubId}/members/{membershipId}/assistant`

**Authorization:** CLUB_PRESIDENT

**Request Body:**

```json
{
  "privileges": [Privilege]
}
```

**Response:** `200 OK`

---

### Get Membership History

**GET** `/api/clubs/{clubId}/history`

**Authorization:** CLUB_PRESIDENT, ASSISTANT_MEMBER (with MANAGE_MEMBERS privilege)

**Query Parameters:**

- `page` (number, optional): Default 1
- `limit` (number, optional): Default 20, max 100
- `user_id` (string, optional): Filter by user

**Response:** `200 OK`

```json
{
  "history": [
    {
      "historyId": "string",
      "userId": "string",
      "username": "string",
      "clubRole": ClubRole,
      "roleDescription": "string",
      "joinedDate": "string", // ISO 8601 date
      "leftDate": "string" // ISO 8601 date
    }
  ],
  "pagination": Pagination
}
```

---

### Request to Join Club

**POST** `/api/clubs/{clubId}/join-request`

**Authorization:** STUDENT

**Response:** `201 Created`

---

### Get My Club Memberships

**GET** `/api/users/me/clubs`

**Authorization:** Bearer token (own memberships only)

Returns every club the authenticated user currently belongs to, ordered by club name. The `profilePictureUrl` is a presigned S3 `GET` URL (expires after 15 minutes).

**Response:** `200 OK`

```json
{
  "memberships": [
    {
      "membershipId": 5,
      "clubName": "string",
      "clubFullName": "string",
      "description": "string | null",
      "isCoordinationClub": false,
      "profilePictureUrl": "string | null",
      "clubRole": "MEMBER",
      "joinedDate": "2026-10-01T12:00:00.000+00:00"
    }
  ]
}
```

`joinedDate` is the membership's `started_at`. A user with no memberships gets `200 OK` with an empty `memberships` array.

**Response Codes:**

- `200 OK` — memberships returned (possibly empty)
- `401 Unauthorized` — missing/invalid token
- `404 Not Found` — no local user exists for the token's `sub`

---

## Post Endpoints

### List All Posts

**GET** `/api/posts`

**Authorization:** Public, GUEST, USER, STUDENT, CLUB_PRESIDENT, CLUBS_RESPONSIBLE

**Query Parameters:**

- `page` (number, optional): Default 1
- `limit` (number, optional): Default 20, max 100
- `club_name` (string, optional): Filter by club

**Response:** `200 OK`

```json
{
  "posts": [
    {
      "postId": "string",
      "title": "string",
      "content": "string",
      "club": ClubReference,
      "createdAt": "string", // ISO 8601 date
      "visibility": Visibility,
      "attachments": [Attachment]
    }
  ],
  "pagination": Pagination
}
```

---

### Get Post Details

**GET** `/api/posts/{postId}`

**Authorization:** Public, GUEST, USER, STUDENT, CLUB_PRESIDENT, CLUBS_RESPONSIBLE

**Response:** `200 OK`

```json
{
  "postId": "string",
  "title": "string",
  "content": "string",
  "club": ClubReference,
  "createdAt": "string", // ISO 8601 date
  "visibility": Visibility,
  "attachments": [Attachment],
  "comments": [Comment]
}
```

---

### Get Post Comments

**GET** `/api/posts/{postId}/comments`

**Authorization:** Public, GUEST, USER, STUDENT, CLUB_PRESIDENT, CLUBS_RESPONSIBLE

**Response:** `200 OK`

```json
{
  "comments": [Comment]
}
```

---

### Create Post

**POST** `/api/clubs/{clubId}/posts`

**Authorization:** CLUB_PRESIDENT, ASSISTANT_MEMBER (with MANAGE_POSTS privilege)

**Request Body:**

```json
{
  "title": "string",
  "content": "string",
  "visibility": Visibility,
  "attachments": [
    {
      "file": "binary" // File upload format depends on implementation
    }
  ]
}
```

**Response:** `201 Created`

```json
{
  "id": "string",
  "title": "string",
  "content": "string",
  "visibility": Visibility,
  "attachments": [Attachment],
  "createdAt": "string" // ISO 8601 date
}
```

---

### Update Post

**PUT** `/api/clubs/{clubId}/posts/{postId}`

**Authorization:** CLUB_PRESIDENT, ASSISTANT_MEMBER (with MANAGE_POSTS privilege)

**Request Body:** Same as Create Post

**Response:** `200 OK`

---

### Delete Post

**DELETE** `/api/clubs/{clubId}/posts/{postId}`

**Authorization:** CLUB_PRESIDENT, ASSISTANT_MEMBER (with MANAGE_POSTS privilege)

**Response:** `204 No Content`

---

### Hide Post

**PUT** `/api/posts/{postId}/hide`

**Authorization:** CLUBS_RESPONSIBLE

**Request Body:**

```json
{
  "reason": "string"
}
```

**Response:** `200 OK`

---

### Add Comment to Post

**POST** `/api/posts/{postId}/comments`

**Authorization:** USER, STUDENT, CLUB_PRESIDENT, CLUBS_RESPONSIBLE

**Request Body:**

```json
{
  "content": "string"
}
```

**Response:** `201 Created`

```json
{
  "commentId": "string",
  "content": "string",
  "userId": "string",
  "createdAt": "string" // ISO 8601 date
}
```

---

## Event Endpoints

### List All Events

**GET** `/api/events`

**Authorization:** Public, GUEST, USER, STUDENT, CLUB_PRESIDENT, CLUBS_RESPONSIBLE

**Query Parameters:**

- `page` (number, optional): Default 1
- `limit` (number, optional): Default 20, max 100
- `club_name` (string, optional): Filter by club
- `start_date` (string, optional): Filter events from date (ISO 8601)
- `end_date` (string, optional): Filter events until date (ISO 8601)

**Response:** `200 OK`

```json
{
  "events": [
    {
      "eventId": "string",
      "title": "string",
      "description": "string",
      "club": ClubReference,
      "visibility": Visibility,
      "startDate": "string", // ISO 8601 date
      "endDate": "string", // ISO 8601 date
      "location": Location,
      "attachments": [Attachment]
    }
  ],
  "pagination": Pagination
}
```

---

### Get Event Details

**GET** `/api/events/{eventId}`

**Authorization:** Public, GUEST, USER, STUDENT, CLUB_PRESIDENT, CLUBS_RESPONSIBLE

**Response:** `200 OK`

```json
{
  "eventId": "string",
  "title": "string",
  "description": "string",
  "club": ClubReference,
  "visibility": Visibility,
  "startDate": "string", // ISO 8601 date
  "endDate": "string", // ISO 8601 date
  "location": Location,
  "attachments": [Attachment],
  "comments": [Comment]
}
```

---

### Get Event Comments

**GET** `/api/events/{eventId}/comments`

**Authorization:** Public, GUEST, USER, STUDENT, CLUB_PRESIDENT, CLUBS_RESPONSIBLE

**Response:** `200 OK`

```json
{
  "comments": [Comment]
}
```

---

### Create Event

**POST** `/api/clubs/{clubId}/events`

**Authorization:** CLUB_PRESIDENT, ASSISTANT_MEMBER (with MANAGE_EVENTS privilege)

**Request Body:**

```json
{
  "title": "string",
  "description": "string",
  "visibility": Visibility,
  "startDate": "string", // ISO 8601 date
  "endDate": "string", // ISO 8601 date
  "attachments": [
    {
      "file": "binary" // File upload format depends on implementation
    }
  ],
  "reservations": [
    {
      "id": "number",
      "startDate": "string", // ISO 8601 date
      "endDate": "string" // ISO 8601 date
    }
  ]
}
```

**Response:** `201 Created`

```json
{
  "id": "number",
  "title": "string",
  "description": "string",
  "visibility": Visibility,
  "startDate": "string", // ISO 8601 date
  "endDate": "string", // ISO 8601 date
  "attachments": [Attachment],
  "reservations": [
    {
      "id": "number",
      "startDate": "string", // ISO 8601 date
      "endDate": "string", // ISO 8601 date
      "status": DemandStatus
    }
  ]
}
```

---

### Update Event

**PUT** `/api/clubs/{clubId}/events/{eventId}`

**Authorization:** CLUB_PRESIDENT, ASSISTANT_MEMBER (with MANAGE_EVENTS privilege)

**Request Body:** Same as Create Event

**Response:** `200 OK`

---

### Delete Event

**DELETE** `/api/clubs/{clubId}/events/{eventId}`

**Authorization:** CLUB_PRESIDENT, ASSISTANT_MEMBER (with MANAGE_EVENTS privilege)

**Response:** `204 No Content`

---

### Accept Reservation Alternative

**PUT** `/api/clubs/{clubId}/events/{eventId}/reservations/{reservationId}`

**Authorization:** CLUB_PRESIDENT, ASSISTANT_MEMBER (with MANAGE_EVENTS privilege)

**Request Body:**

```json
{
  "alternativeId": "number"
}
```

**Response:** `204 No Content`

---

### Hide Event

**PUT** `/api/events/{eventId}/hide`

**Authorization:** CLUBS_RESPONSIBLE

**Request Body:**

```json
{
  "reason": "string"
}
```

**Response:** `200 OK`

---

### Add Comment to Event

**POST** `/api/events/{eventId}/comments`

**Authorization:** USER, STUDENT, CLUB_PRESIDENT, CLUBS_RESPONSIBLE

**Request Body:**

```json
{
  "content": "string"
}
```

**Response:** `201 Created`

```json
{
  "commentId": "string",
  "content": "string",
  "userId": "string",
  "createdAt": "string" // ISO 8601 date
}
```

---

### Book Event

**POST** `/api/events/{eventId}/book`

**Authorization:** USER

**Response:** `201 Created`

---

### Cancel Event Booking

**DELETE** `/api/events/{eventId}/book/me`

**Authorization:** USER

**Response:** `204 No Content`

---

### Get My Event Bookings

**GET** `/api/me/bookings`

**Authorization:** USER

**Response:** `200 OK`

```json
{
  "bookings": [
    {
      "bookingId": "string",
      "eventId": "string",
      "eventTitle": "string",
      "startDate": "string", // ISO 8601 date
      "bookedAt": "string" // ISO 8601 date
    }
  ]
}
```

### Get Event Bookings

**GET** `/api/event/{eventId}/bookings`

**Authorization:** CLUB_PRESIDENT, ASSISTANT_MEMBER (with MANAGE_EVENTS privilege)

**Response:** `200 OK`

```json
{
  "bookings": [
    {
      "user": UserReference,
      "bookingId": "string",
      "bookedAt": "string" // ISO 8601 date
    }
  ]
}
```

---

## Reservation Endpoints

### List All Reservations

**GET** `/api/reservations`

**Authorization:** CLUBS_RESPONSIBLE

**Query Parameters:**

- `location` (string, optional): Filter by location
- `start_date` (string, optional): Filter from date (ISO 8601)
- `end_date` (string, optional): Filter until date (ISO 8601)
- `status` (DemandStatus, optional): Filter by status
- `club_name` (string, optional): Filter by club
- `event_id` (string, optional): Filter by event
- `page` (number, optional): Default 1
- `limit` (number, optional): Default 20, max 100

**Response:** `200 OK`

```json
{
  "reservations": [
    {
      "id": "number",
      "startDate": "string", // ISO 8601 date
      "endDate": "string", // ISO 8601 date
      "clubName": "string",
      "location": Location,
      "status": DemandStatus
    }
  ],
  "pagination": Pagination
}
```

---

### Update Reservation Status

**PUT** `/api/reservations/{reservationId}`

**Authorization:** CLUBS_RESPONSIBLE

**Query Parameters:**

- `status` (DemandStatus, optional): New status

**Request Body:**

```json
{
  "alternatives": [
    {
      "id": "number"
    }
  ] // optional
}
```

**Response:** `200 OK`

---

## Storage Endpoints

File uploads follow a **two-step presigned URL flow**:

1. **Request a presigned PUT URL** — call the appropriate endpoint below to get a short-lived upload URL and an S3 object key.
2. **Upload directly to S3** — `PUT` the file to the returned `uploadUrl` with the matching `Content-Type` header. No auth header is needed for this request; the presigned URL is self-authenticating.
3. **Confirm the upload** — call the verify endpoint with the returned `key` so the backend can validate the upload and persist the reference.

---

### Get Presigned URL — User Profile Picture

**GET** `/api/storage/upload/users/{userId}/profile-picture`

**Authorization:** CLUBS_RESPONSIBLE, or the authenticated user matching `userId`

**Query Parameters:**

- `filename` (string, required): Original filename including extension (e.g. `avatar.png`)

**Response:** `200 OK`

```json
{
  "uploadUrl": "string",
  "key": "users/{userId}/{uuid}.{ext}"
}
```

**S3 key pattern:** `users/{userId}/{uuid}.{ext}`

---

### Get Presigned URL — Club Profile Picture

**GET** `/api/storage/upload/clubs/{clubId}/profile-picture`

**Authorization:** CLUB_PRESIDENT, CLUBS_RESPONSIBLE

**Query Parameters:**

- `filename` (string, required): Original filename including extension (e.g. `logo.jpg`)

**Response:** `200 OK`

```json
{
  "uploadUrl": "string", // Presigned S3 PUT URL (expires in 5 minutes)
  "key": "clubs/{clubId}/{uuid}.{ext}"
}
```

**S3 key pattern:** `clubs/{clubId}/{uuid}.{ext}`

---

### Get Presigned URL — Event Attachment

**GET** `/api/storage/upload/clubs/{clubId}/events/{eventId}/attachments`

**Authorization:** CLUB_PRESIDENT, ASSISTANT_MEMBER (with MANAGE_EVENTS privilege)

**Query Parameters:**

- `filename` (string, required): Original filename including extension (e.g. `schedule.pdf`)

**Response:** `200 OK`

```json
{
  "uploadUrl": "string", // Presigned S3 PUT URL (expires in 5 minutes)
  "key": "string"
}
```

---

### Get Presigned URL — Post Attachment

**GET** `/api/storage/upload/clubs/{clubId}/posts/{postId}/attachments`

**Authorization:** CLUB_PRESIDENT, ASSISTANT_MEMBER (with MANAGE_POSTS privilege)

**Query Parameters:**

- `filename` (string, required): Original filename including extension (e.g. `flyer.png`)

**Response:** `200 OK`

```json
{
  "uploadUrl": "string", // Presigned S3 PUT URL (expires in 5 minutes)
  "key": "string"
}
```

---

### Confirm Upload

**POST** `/api/storage/verify`

Must be called after the file has been successfully PUT to S3. The backend checks that the object exists, then associates it with the correct entity (user, club, event, or post) based on the key pattern. If the associated entity is not found, the orphaned S3 object is automatically deleted.

**Authorization:** Authenticated (same role requirements as the corresponding upload endpoint)

**Query Parameters:**

- `key` (string, required): The S3 object key returned by the presigned URL endpoint

**Response:** `200 OK` — upload confirmed and record saved

**Response:** `404 Not Found` — object not found in S3 (upload may not have completed)

---

### Get Presigned Download URL

**GET** `/api/storage/download`

Returns a short-lived presigned GET URL for any stored S3 object. Use the `key` values returned from entity responses (e.g. `profilePicture.url` contains the key, or use the `url` field on `Attachment`).

**Authorization:** Authenticated; access is subject to the visibility rules of the resource the object belongs to

**Query Parameters:**

- `key` (string, required): The full S3 object key

**Response:** `200 OK`

```json
{
  "url": "string"
}
```

### Get Presigned URL — Update User Profile Picture

**GET** `/api/storage/update/users/{userId}/profile-picture/{profilePictureId}`

**Authorization:** CLUBS_RESPONSIBLE, or the authenticated user matching `userId`

**Query Parameters:**

- `filename` (string, required): New filename including extension (e.g. `avatar.png`)

**Response:** `200 OK`

```json
{
  "uploadUrl": "string",
  "oldKey": "string",
  "newKey": "string"
}
```

`newKey` follows the upload key pattern: `users/{userId}/{uuid}.{ext}`

---

### Get Presigned URL — Update Club Profile Picture

**GET** `/api/storage/update/clubs/{clubId}/profile-picture/{profilePictureId}`

**Authorization:** CLUB_PRESIDENT, CLUBS_RESPONSIBLE

**Query Parameters:**

- `filename` (string, required): New filename including extension (e.g. `logo.jpg`)

**Response:** `200 OK`

```json
{
  "uploadUrl": "string",
  "oldKey": "string",
  "newKey": "string"
}
```

`newKey` follows the upload key pattern: `clubs/{clubId}/{uuid}.{ext}`

---

### Get Presigned URL — Update Event Attachment

**GET** `/api/storage/update/clubs/{clubId}/events/{eventId}/attachments/{attachmentId}`

**Authorization:** CLUB_PRESIDENT, ASSISTANT_MEMBER (with MANAGE_EVENTS privilege)

**Query Parameters:**

- `filename` (string, required): New filename including extension

**Response:** `200 OK`

```json
{
  "uploadUrl": "string",
  "oldKey": "string",
  "newKey": "string"
}
```

---

### Get Presigned URL — Update Post Attachment

**GET** `/api/storage/update/clubs/{clubId}/posts/{postId}/attachments/{attachmentId}`

**Authorization:** CLUB_PRESIDENT, ASSISTANT_MEMBER (with MANAGE_POSTS privilege)

**Query Parameters:**

- `filename` (string, required): New filename including extension

**Response:** `200 OK`

```json
{
  "uploadUrl": "string",
  "oldKey": "string",
  "newKey": "string"
}
```

---

### Confirm Update

**POST** `/api/storage/verify/update`

Must be called after the new file has been successfully PUT to S3. The backend verifies the new object exists, updates the S3 key in the DB, and deletes the old object from S3. If the new object is not found, nothing is changed.

**Authorization:** Authenticated (same role requirements as the corresponding update endpoint)

**Query Parameters:**

- `oldKey` (string, required): The old S3 object key returned by the update presigned URL endpoint
- `newKey` (string, required): The new S3 object key returned by the update presigned URL endpoint

**Response:** `200 OK` — update confirmed, record updated, old object deleted

**Response:** `404 Not Found` — new object not found in S3 (upload may not have completed)

---

### Delete Attachment

**DELETE** `/api/storage/attachments/{attachmentId}`

**Authorization:** CLUB_PRESIDENT, ASSISTANT_MEMBER (with MANAGE_POSTS or MANAGE_EVENTS privilege)

**Response:** `204 No Content`

---

### Delete User Profile Picture

**DELETE** `/api/storage/users/profile-picture/{profilePictureId}`

**Authorization:** CLUBS_RESPONSIBLE, or the authenticated user owning the profile picture

**Response:** `204 No Content`

---

### Delete Club Profile Picture

**DELETE** `/api/storage/clubs/profile-picture/{profilePictureId}`

**Authorization:** CLUB_PRESIDENT, CLUBS_RESPONSIBLE

## **Response:** `204 No Content`

---

## Endpoint Registry

The privilege system is driven by a dynamic registry of grantable API endpoints. Each endpoint that can be assigned to club members is registered at startup via the `@Grantable` annotation. This section exposes that registry.

### List Grantable Endpoints

**GET** `/api/grantable-endpoints`

**Authorization:** Bearer token (any authenticated user)

Returns all **non-privileged** grantable endpoints.

**Response:** `200 OK`

```json
[
  {
    "name": "manage_profiles",
    "description": "Manage role profiles for a club",
    "category": "MANAGE_MEMBERS",
    "privileged": false
  },
  {
    "name": "assign_profile",
    "description": "Assign a profile or individual privileges to a member",
    "category": "MANAGE_MEMBERS",
    "privileged": false
  }
]
```

**Response Codes:**

- `200 OK` — list returned
- `401 Unauthorized` — missing/invalid token

### List Privileged Grantable Endpoints

**GET** `/api/grantable-endpoints/privileged`

**Authorization:** `ADMIN` or the `view_privileged_endpoints` grantable endpoint (privileged — coordination club only)

Returns the **privileged** grantable endpoints (`privileged: true`).

**Response:** `200 OK`

```json
[
  {
    "name": "create_club",
    "description": "Create a new club",
    "category": "MANAGE_CLUBS",
    "privileged": true
  },
  {
    "name": "update_club",
    "description": "Update a club's information",
    "category": "MANAGE_CLUBS",
    "privileged": true
  },
  {
    "name": "delete_club",
    "description": "Delete a club",
    "category": "MANAGE_CLUBS",
    "privileged": true
  },
  {
    "name": "change_club_president",
    "description": "Change the president of a club",
    "category": "MANAGE_CLUBS",
    "privileged": true
  },
  {
    "name": "change_user_role",
    "description": "Change a user's role between USER and STUDENT",
    "category": "MANAGE_USERS",
    "privileged": true
  },
  {
    "name": "view_privileged_endpoints",
    "description": "View privileged grantable endpoints in the registry",
    "category": "VIEW_ENDPOINTS",
    "privileged": true
  }
]
```

**Response Codes:**

- `200 OK` — list returned
- `401 Unauthorized` — missing/invalid token
- `403 Forbidden` — caller holds neither `ADMIN` nor the `view_privileged_endpoints` privileged endpoint

---

## Privilege Management

These endpoints manage **club profiles** (role templates that group multiple grantable endpoints) and the **assignment/revocation** of those privileges to individual club members.

**Base path:** `/api/clubs/{clubId}`

### Permission Model

- **Profile CRUD** (`manage_profiles`): Requires `ADMIN` role or the `manage_profiles` grantable endpoint on the club.
- **Privilege Assignment** (`assign_profile`): Requires `ADMIN` role or the `assign_profile` grantable endpoint.
- **Privilege Unassignment** (`unassign_profile`): Requires `ADMIN` role or the `unassign_profile` grantable endpoint.
- **Privilege Revocation** (`revoke_privilege`): Requires `ADMIN` role or the `revoke_privilege` grantable endpoint.
- **List Profiles** and **View Member Privileges**: Requires `ADMIN` role, any `MANAGE_MEMBERS` category privilege, or membership ownership (for viewing your own privileges).

---

### Create Profile

**POST** `/api/clubs/{clubId}/profiles`

**Authorization:** `ADMIN` or `manage_profiles` endpoint

Creates a new role profile (template) for the club.

**Request Body:**

```json
{
  "name": "Content Manager",
  "endpoints": ["manage_profiles", "assign_profile"]
}
```

All endpoint names in the `endpoints` list must exist in the endpoint registry. Duplicates are silently skipped.

**Response:** `201 Created`

```json
{
  "profileId": 1,
  "name": "Content Manager",
  "endpoints": ["manage_profiles", "assign_profile"]
}
```

**Response Codes:**

- `201 Created` — profile created
- `400 Bad Request` — blank name or invalid endpoint names
- `401 Unauthorized` — missing/invalid token
- `403 Forbidden` — insufficient permissions
- `404 Not Found` — club not found

---

### Update Profile

**PUT** `/api/clubs/{clubId}/profiles/{profileId}`

**Authorization:** `ADMIN` or `manage_profiles` endpoint

Updates a profile's name and/or endpoint list. Changes take effect immediately — members holding this profile see the updated set of endpoints on next access check.

**Request Body:**

```json
{
  "name": "Senior Content Manager",
  "endpoints": ["manage_profiles", "assign_profile", "revoke_privilege"]
}
```

**Response:** `200 OK`

```json
{
  "profileId": 1,
  "name": "Senior Content Manager",
  "endpoints": ["manage_profiles", "assign_profile", "revoke_privilege"]
}
```

**Response Codes:**

- `200 OK` — profile updated
- `400 Bad Request` — blank name or invalid endpoint names
- `401 Unauthorized` — missing/invalid token
- `403 Forbidden` — insufficient permissions
- `404 Not Found` — profile or club not found

---

### Delete Profile

**DELETE** `/api/clubs/{clubId}/profiles/{profileId}`

**Authorization:** `ADMIN` or `manage_profiles` endpoint

Deletes a profile. Members who held this profile keep their grants — the profile join record (`club_membership_profile`) is removed, but individually granted endpoints are unaffected.

**Response:** `204 No Content`

**Response Codes:**

- `204 No Content` — profile deleted
- `401 Unauthorized` — missing/invalid token
- `403 Forbidden` — insufficient permissions
- `404 Not Found` — profile or club not found

---

### List Club Profiles

**GET** `/api/clubs/{clubId}/profiles`

**Authorization:** `ADMIN` or any club member

Returns all role profiles for the club.

**Response:** `200 OK`

```json
[
  {
    "profileId": 1,
    "name": "Content Manager",
    "endpoints": ["manage_profiles", "assign_profile"]
  },
  {
    "profileId": 2,
    "name": "Event Organizer",
    "endpoints": ["manage_events"]
  }
]
```

**Response Codes:**

- `200 OK` — list returned
- `401 Unauthorized` — missing/invalid token
- `404 Not Found` — club not found

---

### Assign Privileges to Member

**POST** `/api/clubs/{clubId}/members/{membershipId}/privileges`

**Authorization:** `ADMIN` or `assign_profile` endpoint

Grants privileges to a club member. This endpoint has two mutually exclusive modes:

**Mode 1 — Profile-based assignment** (`profileId` is set):

```json
{
  "profileId": 1,
  "endpoints": null
}
```

Grants all endpoints from the specified profile to the member. A `ClubMembershipProfile` join record is created. If `sync=true` is later used on the profile, changes propagate automatically. All endpoint names in the profile's template must be valid (400 if any unknown endpoint is found).

**Mode 2 — Individual assignment** (`profileId` is null):

```json
{
  "profileId": null,
  "endpoints": ["manage_profiles", "assign_profile"]
}
```

Grants the specified individual endpoints with no profile link. These grants persist even if profiles are updated or deleted.

**Role check:** Only `ASSISTANT_MEMBER` role can receive privileges. Returns `400` if the target member is `CLUB_PRESIDENT` or `MEMBER`.

**Duplicate handling:** If the member already holds a privilege from the same source (same profile for profile-based, or already individually granted), the duplicate is silently skipped.

**Response:** `201 Created` (empty body)

**Response Codes:**

- `201 Created` — privileges assigned
- `400 Bad Request` — invalid role, blank/invalid endpoint names, or profile endpoints not in registry
- `401 Unauthorized` — missing/invalid token
- `403 Forbidden` — insufficient permissions
- `404 Not Found` — club or membership not found

---

### Unassign Profile from Member

**DELETE** `/api/clubs/{clubId}/members/{membershipId}/profiles/{profileId}`

**Authorization:** `ADMIN` or `unassign_profile` endpoint

Removes a profile assignment from a member. All endpoint grants that came from this profile are revoked. Grants that have another source (e.g., an individual grant or a different profile) are preserved.

**Response:** `200 OK` (empty body)

**Response Codes:**

- `200 OK` — profile unassigned
- `401 Unauthorized` — missing/invalid token
- `403 Forbidden` — insufficient permissions
- `404 Not Found` — membership or profile assignment not found

---

### Revoke Individual Privilege from Member

**DELETE** `/api/clubs/{clubId}/members/{membershipId}/privileges/{endpointName}`

**Authorization:** `ADMIN` or `revoke_privilege` endpoint

Revokes a specific individual (null-profile) privilege from a member. If the privilege was granted via a profile, use the unassign-profile endpoint instead.

**Response:** `200 OK` (empty body)

**Response Codes:**

- `200 OK` — privilege revoked
- `401 Unauthorized` — missing/invalid token
- `403 Forbidden` — insufficient permissions
- `404 Not Found` — membership or privilege not found

---

### View Member Privileges

**GET** `/api/clubs/{clubId}/members/{membershipId}/privileges`

**Authorization:** `ADMIN`, any privilege-management endpoint (`manage_profiles`, `assign_profile`, `unassign_profile`, `revoke_privilege`), or the member themselves (membership owner)

Returns all privileges currently held by a member, grouped by endpoint, including which profiles contributed each grant.

**Response:** `200 OK`

```json
{
  "membershipId": 5,
  "privileges": [
    {
      "endpointName": "manage_profiles",
      "grantedDate": "2026-03-15T10:30:00Z",
      "sources": [
        {
          "profileId": 1,
          "name": "Content Manager"
        }
      ]
    },
    {
      "endpointName": "assign_profile",
      "grantedDate": "2026-03-15T10:30:00Z",
      "sources": [
        {
          "profileId": 1,
          "name": "Content Manager"
        }
      ]
    },
    {
      "endpointName": "revoke_privilege",
      "grantedDate": "2026-04-01T14:00:00Z",
      "sources": []
    }
  ]
}
```

- Privileges with a non-empty `sources` list were granted via profile assignment.
- Privileges with an empty `sources` list were granted individually (no profile link).

**Response Codes:**

- `200 OK` — privileges returned
- `401 Unauthorized` — missing/invalid token
- `403 Forbidden` — insufficient permissions (not admin, no MANAGE_MEMBERS privilege, and not the membership owner)
- `404 Not Found` — membership not found

---

## Common Response Codes

- `200 OK` - Successful GET/PUT request
- `201 Created` - Successful POST request
- `204 No Content` - Successful DELETE request
- `400 Bad Request` - Invalid request data
- `401 Unauthorized` - Missing or invalid authentication
- `403 Forbidden` - Insufficient permissions
- `404 Not Found` - Resource not found
- `409 Conflict` - Duplicate resource or constraint violation
- `500 Internal Server Error` - Server error

## Error Response Format

All error responses share a flat shape produced by the global exception handler:

```json
{
  "code": "CONFLICT",
  "message": "Club name already taken: chess-club"
}
```

| `code` | HTTP status | Triggered by |
|--------|-------------|--------------|
| `NOT_FOUND` | 404 | `NotFoundException`, JPA `EntityNotFoundException` |
| `CONFLICT` | 409 | `ConflictException` (duplicate name, protected coordination club, ...) |
| `FORBIDDEN` | 403 | Spring Security `AccessDeniedException` |
| `UNAUTHORIZED` | 401 | `UnauthorizedException`, or a missing/invalid access token (Spring Security entry point) |
| `BAD_REQUEST` | 400 | `ApplicationException`, bean-validation failures, malformed JSON, bad path/param types |
| `INTERNAL_ERROR` | 500 | anything unexpected (message is generic) |

---

## Notes

1. **Timestamps**: All timestamps are in ISO 8601 format (UTC)
2. **Pagination**: Default page size is 20, max is 100
3. **Role Hierarchy**:
   - CLUBS_RESPONSIBLE cannot be CLUB_PRESIDENT or ASSISTANT_MEMBER
   - CLUB_PRESIDENT can have multiple clubs
4. **Visibility Levels**: PUBLIC < STUDENTS_ONLY < MEMBERS_ONLY
5. **Assistant Privileges**: Customizable per club
6. **Public Endpoints**: Also accessible at `/api/public/*` routes (e.g., `/api/public/posts`)
7. **File Uploads**: All file uploads use a presigned S3 URL flow — request a PUT URL via `/api/storage/upload/*`, upload directly to S3, then confirm via `POST /api/storage/verify`. See the **Storage Endpoints** section for full details.
8. **Presigned URL Expiry**: PUT upload URLs expire after **5 minutes**; GET download URLs expire after **15 minutes**. This applies to every `profilePictureUrl` returned by the club CRUD endpoints.
9. **Coordination Club Bootstrap**: The coordination club is created exactly once by an `ADMIN` via `POST /api/clubs/coordination`. It can be renamed/described like any other club but is never deletable, and it is the only club where privileged (`MANAGE_CLUBS`, `VIEW_ENDPOINTS`) endpoints can be granted. Only `ADMIN` can change its president.
