# MediCare

MediCare is a web app for booking medical appointments. Patients search for doctors by specialty and location and book a time slot. Doctors manage their offices, working hours and appointments.

It was built as the group project for ITBA's Web Application Projects course (Proyecto de Aplicaciones Web, PAW) in 2020, and uploaded here in 2022.

**Status:** finished coursework, not maintained.

## Stack

- **Backend:** Java 8, Spring 4.2, Spring Security 4, a Jersey (JAX-RS) REST API, and JWT and refresh-token auth
- **Database:** PostgreSQL
- **Frontend:** Vue 2 with TypeScript, Vuex and Vue Router
- **Build:** a Maven multi-module project. The Vue app is built by `frontend-maven-plugin` and packaged into the WAR.

## Project layout

| Module | Contents |
| --- | --- |
| `models` | Domain entities: users, patients, doctors, offices, appointments, workdays |
| `interfaces` | DAO and service interfaces |
| `persistence` | DAO implementations and their tests (HSQLDB) |
| `services` | Business logic and email notifications |
| `webapp` | REST API, security config, and the Vue app in `src/main/vueapp` |

## Running locally

### 1. Configuration

The app loads `application-local.properties` first and falls back to `application-prod.properties`. Local files are git-ignored, so you can keep your own settings without touching production values.

Create `webapp/src/main/resources/application-local.properties`:

```properties
# Host and path the app is served at, without http://. Used for links in emails.
app.host=localhost:8081
# Domain of the session cookies
app.cookie.host=localhost
# Path of the API as the browser sees it. The session cookies are limited to it.
app.api.path=/api

# Database
db.host=localhost
db.port=5433
db.user=postgres
db.pass=postgres
db.db=paw

# SMTP account used to send notification emails
mail.user=you@example.com
mail.pass=your-app-password
# SMTP server (optional): Gmail by default
# mail.host=smtp.gmail.com
# mail.port=587
```

In production, the secrets are read from environment variables instead: `DB_PASS`, `MAIL_USER` and `MAIL_PASS`.

**Important:** any setting missing from the local file comes from the production one, so set all of the above. The session cookies are set for the domain `app.cookie.host` and the path `app.api.path`, which therefore has to match where the browser calls the API. With the Vue dev server (below), that's its proxy path, `VUE_APP_API_PATH`, even if Spring itself runs under another path such as `localhost:9090/medicare`.

### 2. JWT signing key

The key isn't committed. Generate one:

```bash
openssl rand -base64 64 > webapp/src/main/resources/token.key
```

### 3. Vue

Create `webapp/src/main/vueapp/.env.local`:

```dotenv
# Server that every non-.html request (including API calls) is proxied to
LOCAL_PROXY_SERVER = 'http://localhost:9090/'

# Path of the API on the proxy server
VUE_APP_API_PATH = '/api'

# Where the .html files are served (on the Vue dev server, not the proxy)
VUE_APP_ROOT_PATH = '/'
```

### 4. Build

```bash
mvn clean package
```

This needs JDK 8, and the first build downloads Node 10 for the Vue app. It produces `webapp/target/webapp.war`. Deploy it to a servlet container such as Tomcat (`web.xml` uses Tomcat's default servlet). The Vue app in the WAR expects the course's context path, `/paw-2020a-9`, which `webapp/src/main/vueapp/.env` sets.

## Demo accounts

These accounts were used on the course deployment:

| Role | Email | Password |
| --- | --- | --- |
| Patient | patienttest@medicarepaw.com.ar | 12345678 |
| Doctor | barteaga@medicarepaw.com.ar | Dolores1 |

## Known issues

- The project needs JDK 8. Newer JDKs fail during annotation processing because JAXB was removed from the JDK.
- The course version used a Jersey `3.0-SNAPSHOT` from `maven.java.net`, which is no longer online. It now uses the released Jersey 2.30.1.

## Continuous integration

GitHub Actions builds the project on JDK 8 with `mvn verify`: the DAO tests (on HSQLDB), the service tests, and the Vue build packaged into the WAR. A second job deploys that WAR on Tomcat 9 with PostgreSQL and runs [`.github/e2e.sh`](.github/e2e.sh). It goes through the REST API: sign-up, email verification, sessions, workdays, booking, cancelling and the ownership checks. No emails are sent in CI, and the Vue app is built but not tested.

## Third-party assets

In `webapp/src/main/vueapp/src/assets`:

- `userMd.svg` and `hospitalUser.svg` are [Font Awesome Free](https://fontawesome.com/license/free) icons, under the CC BY 4.0 license.
- `eye.svg`, `noeye.svg` and `editPencil.svg` appear to be [Material Icons](https://github.com/google/material-design-icons) (Apache 2.0). The navbar also loads Material's `account_circle` icon from Google's servers.
- `logos/` has the brand logos of the share buttons (Facebook, LinkedIn, Pinterest, Twitter and WhatsApp), which belong to those companies.

## License

[MIT](LICENSE)
