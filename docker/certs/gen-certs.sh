#!/bin/sh
# Generates the PostgreSQL server certificate (signed by a demo CA) into the shared
# "certs" volume and prepares a writable directory for the Oracle wallet export.
# Runs once in the "certs-init" service, using the postgres:18-trixie image's OpenSSL 3.5.
set -eu

OUT=/certs
PG_DIR=$OUT/postgres
ORA_DIR=$OUT/oracle

mkdir -p "$PG_DIR" "$ORA_DIR"

if [ ! -f "$PG_DIR/server.crt" ]; then
  echo "[certs-init] generating demo CA and PostgreSQL server certificate"
  openssl req -x509 -new -nodes -newkey rsa:3072 -sha256 -days 3650 \
    -subj "/CN=PQ Demo CA" -keyout "$OUT/ca.key" -out "$PG_DIR/ca.crt"

  openssl req -new -nodes -newkey rsa:3072 -sha256 \
    -subj "/CN=postgres" -keyout "$PG_DIR/server.key" -out "$PG_DIR/server.csr"

  printf 'subjectAltName=DNS:postgres,DNS:localhost\nextendedKeyUsage=serverAuth\n' > "$PG_DIR/ext.cnf"
  openssl x509 -req -in "$PG_DIR/server.csr" -CA "$PG_DIR/ca.crt" -CAkey "$OUT/ca.key" \
    -CAcreateserial -days 3650 -sha256 -extfile "$PG_DIR/ext.cnf" -out "$PG_DIR/server.crt"
  rm -f "$PG_DIR/server.csr" "$PG_DIR/ext.cnf"
else
  echo "[certs-init] PostgreSQL certificate already present"
fi

# PostgreSQL refuses a private key readable by others; uid 999 = postgres in the Debian image.
chown 999:999 "$PG_DIR/server.key" "$PG_DIR/server.crt"
chmod 600 "$PG_DIR/server.key"
chmod 644 "$PG_DIR/server.crt" "$PG_DIR/ca.crt"

# The Oracle container (uid 54321) exports its self-signed wallet certificate here.
chown 54321:54321 "$ORA_DIR"
chmod 755 "$OUT" "$PG_DIR" "$ORA_DIR"

echo "[certs-init] done"
