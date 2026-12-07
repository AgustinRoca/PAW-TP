#!/usr/bin/env bash
# End-to-end checks of the REST API: the built WAR on Tomcat 9 (JDK 8) against PostgreSQL.
# Usage: e2e.sh WAR POSTGRES_CONTAINER_ID
# Covers the flows that were broken: verification, sessions, booking, cancelling, workdays and ownership checks.
set -euo pipefail

WAR=$(realpath "$1")
PG=$2
CONTEXT=paw-2020a-9
BASE=http://localhost:8080/$CONTEXT/api
WORK=$(mktemp -d)
H=$WORK/headers
B=$WORK/body
FAILED=0

sql() { docker exec -i "$PG" psql -U paw -d paw -v ON_ERROR_STOP=1 -qtA -c "$1"; }

dump_logs() {
    echo "::group::Tomcat and app logs"
    docker logs tomcat 2>&1 | tail -n 100 || true
    docker exec tomcat sh -c 'tail -n 200 /usr/local/tomcat/logs/paw.*.log' || true
    echo "::endgroup::"
}
# On any failure, including an unexpected error that stops the script
trap 'status=$?; [ "$status" = 0 ] || dump_logs; exit "$status"' EXIT

# --- Deploy ---------------------------------------------------------------------------------------------------
sql "CREATE EXTENSION IF NOT EXISTS unaccent"

APP=$WORK/webapps/$CONTEXT
mkdir -p "$APP"
(cd "$APP" && unzip -q "$WAR")
cat > "$APP/WEB-INF/classes/application-local.properties" <<'EOF'
app.host=localhost:8080/paw-2020a-9
app.cookie.host=localhost
app.api.path=/paw-2020a-9/api
db.host=host.docker.internal
db.port=5432
db.user=paw
db.pass=paw
db.db=paw
# Nothing listens there: emails fail at once and are only logged
mail.host=localhost
mail.port=2525
mail.user=medicare@medicare.test
mail.pass=unused
EOF
openssl rand -base64 64 | tr -d '\n' > "$APP/WEB-INF/classes/token.key"

docker run -d --name tomcat -p 8080:8080 --add-host host.docker.internal:host-gateway \
    -v "$WORK/webapps:/usr/local/tomcat/webapps" tomcat:9-jdk8 > /dev/null

for i in $(seq 1 90); do
    code=$(curl -s -o /dev/null -w '%{http_code}' "$BASE/specialties" || true)
    [ "$code" = 200 ] && break
    sleep 2
done
[ "$code" = 200 ] || { echo "The API didn't start (last status: $code)"; exit 1; }
echo "API up after about $((i * 2)) s"

# Hibernate created the tables at startup; add the reference data a doctor's office needs
sql "INSERT INTO system_country (country_id, name) VALUES ('AR', 'Argentina')"
sql "INSERT INTO system_province (province_id, name, country_id) VALUES (nextval('system_province_province_id_seq'), 'Buenos Aires', 'AR')"
LOCALITY=$(sql "INSERT INTO system_locality (locality_id, name, province_id) VALUES (nextval('system_locality_locality_id_seq'), 'Palermo', (SELECT province_id FROM system_province WHERE country_id = 'AR')) RETURNING locality_id")
sql "INSERT INTO system_doctor_specialty (specialty_id, name) VALUES (nextval('system_doctor_specialty_specialty_id_seq'), 'Clinica')" > /dev/null

# --- Helpers ------------------------------------------------------------------------------------------------------
# call METHOD PATH [CONTENT_TYPE BODY]: uses $COOKIE, sets $STATUS; the body is in $B and the headers in $H
call() {
    local args=(-s -X "$1" -D "$H" -o "$B" -w '%{http_code}' -H 'Accept: */*')
    [ -n "${COOKIE:-}" ] && args+=(-H "Cookie: $COOKIE")
    [ $# -ge 4 ] && args+=(-H "Content-Type: $3" --data-binary "$4")
    STATUS=$(curl "${args[@]}" "$BASE$2")
}

check() {  # check DESCRIPTION EXPECTED ACTUAL
    if [ "$2" = "$3" ]; then
        echo "ok   $1"
    else
        echo "FAIL $1: expected $2, got $3"
        head -c 600 "$B" 2>/dev/null; echo
        FAILED=1
    fi
}

cookie() { grep -i "^set-cookie: $1=" "$H" | tail -n 1 | sed -E 's/^[^=]*=//; s/;.*//' | tr -d '\r' || true; }
session() { echo "X-Jwt=$(cookie X-Jwt)"; }
refresh_token() { cookie X-Refresh-Token; }

verification_token() {
    sql "SELECT t.token FROM users u JOIN verification_token t ON t.verification_token_id = u.verification_token_id WHERE u.email = '$1'"
}

PASSWORD=password123
TOMORROW_Y=$(date -u -d tomorrow +%Y); TOMORROW_M=$((10#$(date -u -d tomorrow +%m))); TOMORROW_D=$((10#$(date -u -d tomorrow +%d)))
TOMORROW_DAY=$(LC_ALL=C date -u -d tomorrow +%A | tr '[:lower:]' '[:upper:]')
RANGE="from_year=$TOMORROW_Y&from_month=$TOMORROW_M&from_day=$TOMORROW_D&to_year=$TOMORROW_Y&to_month=$TOMORROW_M&to_day=$TOMORROW_D"
DATE_JSON() { echo "{\"year\":$TOMORROW_Y,\"month\":$TOMORROW_M,\"day\":$TOMORROW_D,\"hour\":$1,\"minute\":$2}"; }

# sign_up_doctor EMAIL: signs up, verifies and refreshes; sets $DOCTOR_ID, $DOCTOR_USER_ID and $DOCTOR_COOKIE
sign_up_doctor() {
    COOKIE=
    call POST /users application/vnd.user.doctor.create.v1+json \
        "{\"email\":\"$1\",\"firstName\":\"Doc\",\"surname\":\"Tor\",\"password\":\"$PASSWORD\",\"phone\":\"1122334455\",\"registrationNumber\":1234,\"localityId\":$LOCALITY,\"street\":\"Calle 123\"}"
    check "doctor sign-up with a street" 201 "$STATUS"
    DOCTOR_ID=$(jq -r '.doctors[0].id' "$B")
    DOCTOR_USER_ID=$(jq -r '.user.id' "$B")
    check "the doctor's phone is the phone" 1122334455 "$(jq -r '.doctors[0].phone' "$B")"
    check "the doctor's email is the email" "$1" "$(jq -r '.doctors[0].email' "$B")"
    local refresh
    refresh=$(refresh_token)
    COOKIE=
    call POST "/verify/$(verification_token "$1")"
    check "a doctor verifies" 204 "$STATUS"
    # The access token still says unverified: a refresh brings the doctor role
    COOKIE="X-Refresh-Token=$refresh"
    call POST /auth/refresh
    check "refresh after verifying" 200 "$STATUS"
    DOCTOR_COOKIE=$(session)
}

slots() {
    call GET "/doctors/$1/appointmentTimeSlots?$RANGE"
    jq -r '[.[].timeslots[] | "\(.hour):\(.minute)"] | join(" ")' "$B"
}

# --- Patient: sign-up and verification ---------------------------------------------------------------------------
PATIENT_EMAIL=patient@medicare.test
COOKIE=
call POST /users application/vnd.user.patient.create.v1+json \
    "{\"email\":\"$PATIENT_EMAIL\",\"firstName\":\"Pat\",\"surname\":\"Ient\",\"password\":\"$PASSWORD\"}"
check "patient sign-up" 201 "$STATUS"
PATIENT_ID=$(jq -r '.user.id' "$B")
PATIENT_COOKIE=$(session)
PATIENT_REFRESH=$(refresh_token)

COOKIE=
call POST /login application/vnd.login.post.v1+json "{\"username\":\"$PATIENT_EMAIL\",\"password\":\"wrong-password\"}"
check "a wrong password is a 401" 401 "$STATUS"

TOKEN=$(verification_token "$PATIENT_EMAIL")
COOKIE=
call POST "/verify/$TOKEN"
check "verifying without being logged in" 204 "$STATUS"
check "the patient is verified" t "$(sql "SELECT verified FROM users WHERE email = '$PATIENT_EMAIL'")"
check "the used token is deleted" 0 "$(sql "SELECT count(*) FROM verification_token WHERE token = '$TOKEN'")"
call POST "/verify/$TOKEN"
check "a used token is a 404" 404 "$STATUS"

# --- Doctor: workdays -------------------------------------------------------------------------------------------
sign_up_doctor doctor1@medicare.test
DOCTOR1_ID=$DOCTOR_ID
DOCTOR1_USER_ID=$DOCTOR_USER_ID
DOCTOR1_COOKIE=$DOCTOR_COOKIE

workday() { echo "[{\"day\":\"$TOMORROW_DAY\",\"start\":{\"hour\":$1,\"minute\":$2},\"end\":{\"hour\":$3,\"minute\":$4}}]"; }
COOKIE=$DOCTOR1_COOKIE
call POST /workdays application/vnd.workday.list.create.v1+json "$(workday 9 0 10 0)"
check "a workday tomorrow from 9 to 10" 201 "$STATUS"
WORKDAY_ID=$(jq -r '.[0].id' "$B")
call POST /workdays application/vnd.workday.list.create.v1+json "$(workday 9 0 10 0)"
check "the same workday again is rejected" 422 "$STATUS"
call POST /workdays application/vnd.workday.list.create.v1+json "$(workday 8 0 11 0)"
check "a workday containing it is rejected" 422 "$STATUS"
call POST /workdays application/vnd.workday.list.create.v1+json "$(workday 10 30 10 0)"
check "a workday ending before it starts is rejected" 422 "$STATUS"

# --- Booking and cancelling ---------------------------------------------------------------------------------------
COOKIE=
call GET "/doctors/$DOCTOR1_ID/appointmentTimeSlots?$RANGE"
check "time slots without a session are a 401" 401 "$STATUS"

COOKIE=$PATIENT_COOKIE
check "four slots" "9:0 9:15 9:30 9:45" "$(slots "$DOCTOR1_ID")"

book() {  # book HOUR MINUTE [MOTIVE_FIELD], where an empty MOTIVE_FIELD leaves the motive out
    local motive=${3-'"motive":"Checkup",'}
    call POST /appointments application/vnd.appointment.create.v1+json \
        "{\"date_from\":$(DATE_JSON "$1" "$2"),$motive\"message\":\"\",\"doctorId\":$DOCTOR1_ID}"
}
book 9 0
check "booking 9:00" 201 "$STATUS"
APPOINTMENT_ID=$(jq -r '.id' "$B")
check "the booked slot is gone" "9:15 9:30 9:45" "$(slots "$DOCTOR1_ID")"
book 9 0
check "booking 9:00 twice is rejected" 422 "$STATUS"
book 9 15 ""
check "booking without a motive" 201 "$STATUS"

call DELETE "/appointments/$APPOINTMENT_ID"
check "cancelling 9:00" 204 "$STATUS"
check "the cancelled slot is free again" "9:0 9:30 9:45" "$(slots "$DOCTOR1_ID")"
book 9 0
check "booking 9:00 again after cancelling" 201 "$STATUS"

# --- Another doctor can't edit this one --------------------------------------------------------------------------
sign_up_doctor doctor2@medicare.test
DOCTOR2_ID=$DOCTOR_ID
DOCTOR2_USER_ID=$DOCTOR_USER_ID
DOCTOR2_COOKIE=$DOCTOR_COOKIE
DOCTOR_UPDATE='{"phone":"999","email":"changed@medicare.test","specialtyIds":[]}'
COOKIE=$DOCTOR2_COOKIE
call PUT "/doctors/$DOCTOR1_ID" application/vnd.doctor.update.v1+json "$DOCTOR_UPDATE"
check "a doctor can't edit another doctor" 403 "$STATUS"
check "the other doctor is unchanged" 1122334455 "$(sql "SELECT phone FROM doctor WHERE doctor_id = $DOCTOR1_ID")"
call PUT "/doctors/$DOCTOR2_ID" application/vnd.doctor.update.v1+json "$DOCTOR_UPDATE"
check "a doctor edits themself" 200 "$STATUS"

# --- Deleting a workday cancels its appointments -------------------------------------------------------------------
COOKIE=$DOCTOR1_COOKIE
call DELETE "/workdays/$WORKDAY_ID"
check "deleting the workday" 204 "$STATUS"
check "its appointments are cancelled" 0 "$(sql "SELECT count(*) FROM appointment WHERE status <> 'CANCELLED'")"

# --- Profile pictures ------------------------------------------------------------------------------------------------
COOKIE=
call GET "/users/$DOCTOR2_USER_ID/picture"
check "the default picture" 200 "$STATUS"
printf '\x89PNG\r\n\x1a\nnot really a png' > "$WORK/picture.png"
upload() {
    curl -s -o /dev/null -w '%{http_code}' -H 'Accept: */*' -H "Cookie: $PATIENT_COOKIE" \
        -F "picture=@$WORK/picture.png;type=image/png" "$BASE/users/$PATIENT_ID/picture"
}
check "uploading a picture" 201 "$(upload)"
check "replacing it" 201 "$(upload)"
check "one picture left" 1 "$(sql "SELECT count(*) FROM picture")"

# --- Profile -------------------------------------------------------------------------------------------------------
COOKIE=$PATIENT_COOKIE
call PUT "/users/$DOCTOR1_USER_ID" application/vnd.user.update.v1+json '{"firstName":"Mallory"}'
check "a user can't edit another user" 403 "$STATUS"
call PUT "/users/$PATIENT_ID" application/vnd.user.update.v1+json '{"email":"patient2@medicare.test"}'
check "changing the email" 200 "$STATUS"
check "the new email needs verifying" f "$(sql "SELECT verified FROM users WHERE users_id = $PATIENT_ID")"
check "with a new token" 1 "$(sql "SELECT count(*) FROM users WHERE users_id = $PATIENT_ID AND verification_token_id IS NOT NULL")"

# --- Logout ----------------------------------------------------------------------------------------------------------
# With only the refresh token, as after the access token expires
COOKIE="X-Refresh-Token=$PATIENT_REFRESH"
call POST /auth/logout
check "logging out without an access token" 204 "$STATUS"
call POST /auth/refresh
check "the refresh token no longer works" 404 "$STATUS"

[ "$FAILED" = 0 ] || exit 1
echo "All end-to-end checks passed"
