#!/bin/bash
# Runs on every container start (gvenzl /container-entrypoint-startdb.d hook), as the
# "oracle" user, after the database is open. Idempotent.
#
# Enables TCPS on port 2484 with TLS 1.3 only and *hybrid* post-quantum key exchange
# (ML-KEM + ECDHE, e.g. X25519MLKEM768) via TLS_KEY_EXCHANGE_GROUPS, a parameter
# added in Oracle AI Database 26ai (23.26.x). Plaintext TCP is switched off.
set -euo pipefail

WALLET_DIR=/opt/oracle/pq-wallet
WALLET_PWD="${ORACLE_WALLET_PASSWORD:?ORACLE_WALLET_PASSWORD must be set}"
SERVER_DN="CN=oracle"
NET_ADMIN="$ORACLE_HOME/network/admin"
CERT_EXPORT=/certs/oracle/server.crt
TLS_PORT=2484

echo "[pq-tls] configuring Oracle Net for post-quantum TLS"

# 1. Server wallet with a self-signed certificate (auto-login so the listener and
#    server processes can open it without a password).
if [ ! -f "$WALLET_DIR/cwallet.sso" ]; then
  mkdir -p "$WALLET_DIR"
  orapki wallet create -wallet "$WALLET_DIR" -pwd "$WALLET_PWD" -auto_login > /dev/null
  orapki wallet add -wallet "$WALLET_DIR" -pwd "$WALLET_PWD" -dn "$SERVER_DN" \
    -keysize 4096 -self_signed -validity 3650 -sign_alg sha256 \
    -addext_san DNS:oracle,DNS:localhost > /dev/null
  echo "[pq-tls] wallet created in $WALLET_DIR"
fi

# 2. Publish the certificate so the client can trust it (shared "certs" volume).
rm -f "$CERT_EXPORT"
orapki wallet export -wallet "$WALLET_DIR" -pwd "$WALLET_PWD" -dn "$SERVER_DN" -cert "$CERT_EXPORT" > /dev/null
chmod 644 "$CERT_EXPORT"

# 3. TLS settings shared by the listener and the database server processes.
read -r -d '' TLS_SETTINGS << EOF || true
WALLET_LOCATION = (SOURCE = (METHOD = FILE)(METHOD_DATA = (DIRECTORY = $WALLET_DIR)))
SSL_CLIENT_AUTHENTICATION = FALSE
# TLS 1.3 only: ML-KEM groups are only defined for TLS 1.3.
TLS_VERSION = TLSv1.3
# Post-quantum: accept only hybrid ML-KEM + ECDHE key exchange groups.
# (Other values: ml-kem = pure ML-KEM, ec = classical ECDHE, weak = legacy curves.)
TLS_KEY_EXCHANGE_GROUPS = hybrid
# AES-256 keeps a 128-bit security margin against Grover's algorithm.
TLS_CIPHER_SUITES = (TLS_AES_256_GCM_SHA384)
EOF

cat > "$NET_ADMIN/sqlnet.ora" << EOF
NAMES.DIRECTORY_PATH = (EZCONNECT, TNSNAMES)
# See https://github.com/gvenzl/oci-oracle-xe/issues/43
DISABLE_OOB = ON
BREAK_POLL_SKIP = 1000

$TLS_SETTINGS
EOF

# IPC stays for local service registration; TCPS is the only network endpoint.
cat > "$NET_ADMIN/listener.ora" << EOF
LISTENER =
  (DESCRIPTION_LIST =
    (DESCRIPTION = (ADDRESS = (PROTOCOL = IPC)(KEY = EXTPROC_FOR_FREE)))
    (DESCRIPTION = (ADDRESS = (PROTOCOL = TCPS)(HOST = 0.0.0.0)(PORT = $TLS_PORT)))
  )

DEFAULT_SERVICE_LISTENER = FREE

$TLS_SETTINGS
EOF

# 4. Restart the listener with the new configuration and re-register the services
#    over IPC (the plain TCP 1521 endpoint no longer exists).
lsnrctl stop > /dev/null 2>&1 || true
lsnrctl start > /dev/null

sqlplus -s / as sysdba << 'EOF'
WHENEVER SQLERROR EXIT FAILURE
ALTER SYSTEM SET LOCAL_LISTENER = '(ADDRESS=(PROTOCOL=IPC)(KEY=EXTPROC_FOR_FREE))' SCOPE = BOTH;
ALTER SYSTEM REGISTER;
EXIT
EOF

# Give LREG a moment, then show the endpoints and services for the logs.
for _ in $(seq 1 30); do
  if lsnrctl status | grep -qi 'freepdb1'; then break; fi
  sleep 1
done
lsnrctl status | grep -E 'DESCRIPTION|Service "' || true

echo "[pq-tls] Oracle listening with TCPS on port $TLS_PORT (TLS 1.3, hybrid ML-KEM key exchange)"
