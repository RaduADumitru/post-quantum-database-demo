#!/bin/sh
# Independent, client-agnostic check of what each database negotiates, using OpenSSL 3.5's
# s_client (it prints the negotiated TLS 1.3 key exchange group, which JDBC cannot report).
#   1. A client offering only hybrid ML-KEM groups must connect and negotiate X25519MLKEM768.
#   2. A client offering only classical ECDHE groups must be rejected by the server.
set -u

PQ_GROUPS="X25519MLKEM768:SecP256r1MLKEM768:SecP384r1MLKEM1024"
CLASSICAL_GROUPS="X25519:P-256:P-384"
failures=0

# probe <label> <expect: pq|reject> <groups> <s_client args...>
probe() {
  label=$1; expect=$2; groups=$3; shift 3
  out=$(openssl s_client -tls1_3 -groups "$groups" "$@" < /dev/null 2>&1)
  # OpenSSL prints "<NULL>" when no group was agreed (handshake failed).
  group=$(printf '%s\n' "$out" | sed -n 's/^Negotiated TLS1.3 group: //p' | grep -v '^<NULL>$' | head -1)
  verify=$(printf '%s\n' "$out" | sed -n 's/^Verify return code: //p' | head -1)

  if [ "$expect" = pq ]; then
    case "$group" in
      *MLKEM*) echo "PASS  $label -> group=$group, cert verify: $verify" ;;
      *) echo "FAIL  $label -> expected an ML-KEM group, got '${group:-none}'"; printf '%s\n' "$out" | tail -5; failures=$((failures + 1)) ;;
    esac
  else
    if [ -n "$group" ]; then
      echo "FAIL  $label -> server accepted classical group $group"; failures=$((failures + 1))
    else
      reason=$(printf '%s\n' "$out" | grep -m1 -iE 'alert|error' || echo 'handshake failed')
      echo "PASS  $label -> rejected ($reason)"
    fi
  fi
}

echo "=== OpenSSL $(openssl version | cut -d' ' -f2) TLS probe ==="
probe "PostgreSQL, hybrid PQ groups  " pq     "$PQ_GROUPS"        -starttls postgres -connect postgres:5432 -CAfile /certs/postgres/ca.crt -verify_hostname postgres
probe "PostgreSQL, classical groups  " reject "$CLASSICAL_GROUPS" -starttls postgres -connect postgres:5432 -CAfile /certs/postgres/ca.crt
probe "Oracle,     hybrid PQ groups  " pq     "$PQ_GROUPS"        -connect oracle:2484 -CAfile /certs/oracle/server.crt -verify_hostname oracle
probe "Oracle,     classical groups  " reject "$CLASSICAL_GROUPS" -connect oracle:2484 -CAfile /certs/oracle/server.crt

if [ "$failures" -eq 0 ]; then echo "=== TLS probe: all checks passed ==="; else echo "=== TLS probe: $failures check(s) failed ==="; fi
exit "$failures"
