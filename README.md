# MediCare

MediCare is a web app for booking medical appointments. Patients search for doctors by specialty and location and book a time slot. Doctors manage their offices, working hours and appointments.

It was built as the group project for ITBA's Web Application Projects course (Proyecto de Aplicaciones Web, PAW) in 2022.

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
# Host the app runs on. Used for cookies and for links in emails.
app.host=localhost
# Path where the API is served (on the host)
app.api.path=/api

# Database
db.host=localhost
db.port=5433
db.user=postgres
db.pass=postgres
db.db=paw

# SMTP account used to send notification emails (Gmail by default)
mail.user=you@example.com
mail.pass=your-app-password
```

In production, the secrets are read from environment variables instead: `DB_PASS`, `MAIL_USER` and `MAIL_PASS`.

**Important:** the JWT and refresh-token cookies use `app.host` as their path. Authentication only works if `app.host` doesn't include a port or path that differs from where Vue is served. For example, if Spring runs on `localhost:9090/medicare` and Vue on `localhost:8081/`, the browser won't set the cookie. The workaround is to set `app.host=localhost`. The app then works, but links in emails will point to the wrong URL.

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

This produces `webapp/target/webapp.war`. Deploy it to a servlet container such as Tomcat or Jetty.

## Demo accounts

These accounts were used on the course deployment:

| Role | Email | Password |
| --- | --- | --- |
| Patient | patienttest@medicarepaw.com.ar | 12345678 |
| Doctor | barteaga@medicarepaw.com.ar | Dolores1 |

## Known issues

- The build depends on `jersey` `3.0-SNAPSHOT` from `maven.java.net`, which is no longer online. Maven can only resolve it from a local cache. Moving to a released Jersey version would fix this.
- The project needs JDK 8. Newer JDKs fail during annotation processing because JAXB was removed from the JDK.

## License

[MIT](LICENSE)
