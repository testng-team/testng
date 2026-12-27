#!/usr/bin/env bash
# Rehearses the upload of a release against a portal on this machine, and checks what it receives.
#
#     scripts/test/release-gate-test.sh <SHA256SUMS of another build of the same commit>
#
# Needs a signing key in SIGNING_PGP_PRIVATE_KEY and SIGNING_PGP_PASSPHRASE. Use a throwaway one:
# nothing leaves the machine. The address of the portal is always the local one, and the credentials
# are invented here.
#
# The bundle that matches must arrive once, and be the one that was checked. A bundle that does not
# match must cause no request at all, also when it changed after a comparison that passed.
set -euo pipefail

reference=$(realpath "$1")
cd "$(dirname "$0")/../.."
work=$(mktemp -d)
portal=
trap '[ -z "$portal" ] || kill "$portal" 2>/dev/null || true; rm -rf "$work"' EXIT

cat > "$work/portal.py" <<'PY'
"""Answers the two requests of an upload. Logs each request, and keeps the last bundle."""
import http.server, pathlib, sys

work = pathlib.Path(sys.argv[1])

class Portal(http.server.BaseHTTPRequestHandler):
    def do_POST(self):
        body = self.rfile.read(int(self.headers["Content-Length"]))
        with open(work / "requests", "a") as log:
            log.write(self.path + "\n")
        if self.path.startswith("/api/v1/publisher/upload"):
            # One part: its headers end at the first empty line, and the boundary follows the bundle.
            boundary = b"\r\n--" + self.headers["Content-Type"].split("boundary=")[1].strip('"').encode()
            (work / "bundle.zip").write_bytes(body.split(b"\r\n\r\n", 1)[1].rsplit(boundary, 1)[0])
            answer = b"dry-run"
        else:
            answer = b'{"deploymentState": "VALIDATED"}'
        self.send_response(200)
        self.send_header("Content-Length", str(len(answer)))
        self.end_headers()
        self.wfile.write(answer)

    def log_message(self, *args):
        pass

server = http.server.HTTPServer(("127.0.0.1", 0), Portal)
(work / "port").write_text(str(server.server_port))
server.serve_forever()
PY
python3 "$work/portal.py" "$work" &
portal=$!
for _ in $(seq 50); do [ -s "$work/port" ] && break; sleep 0.1; done
url="http://127.0.0.1:$(cat "$work/port")/"

fail() { echo "FAILED: $1"; tail -n 40 "$work/log"; exit 1; }
uploads() { grep -c '/upload' "$work/requests" || true; }

# publish <expected checksums> [more Gradle arguments]
publish() {
  local expected=$1; shift
  : > "$work/requests"
  CENTRAL_PORTAL_USERNAME=nobody CENTRAL_PORTAL_PASSWORD=nothing \
    ./gradlew publishAggregationToCentralPortal --console=plain -Prelease=true \
    -PcentralPortal.publishingType=USER_MANAGED -PcentralPortal.baseUrl="$url" \
    -PcentralPortal.expectedChecksums="$expected" "$@" > "$work/log" 2>&1
}

refused() {
  grep -q 'The bundle differs from the expected checksums, so nothing was uploaded' "$work/log" \
    || fail "$1: the build failed for another reason"
  [ ! -s "$work/requests" ] || fail "$1: the portal received a request"
  echo "ok: $1"
}

publish "$reference" || fail "a bundle that matches: the build failed"
[ "$(uploads)" = 1 ] || fail "a bundle that matches: $(uploads) uploads instead of 1"
scripts/bundle-checksums.sh "$work/bundle.zip" | diff "$reference" - \
  || fail "a bundle that matches: the portal received another one"
signatures=$(unzip -Z1 "$work/bundle.zip" | grep -c '\.asc$' || true)
[ "$signatures" = "$(wc -l < "$reference")" ] || fail "a bundle that matches: $signatures signatures"
echo "ok: a bundle that matches arrives once, signed and unchanged"

# The first checksum of the list gets another first digit.
sed '1{s/^0/1/;t;s/^./0/}' "$reference" > "$work/tampered"
! publish "$work/tampered" || fail "a wrong checksum: the build passed"
refused "a wrong checksum stops the upload"

sed 1d "$reference" > "$work/shorter"
! publish "$work/shorter" || fail "an extra artifact: the build passed"
refused "an artifact that the other build does not have stops the upload"

# This property goes into the manifest of the jars, so Gradle builds the bundle again, after the
# comparison of the first case passed.
! publish "$reference" -Pproject.vendor.name=changed || fail "a late change: the build passed"
refused "a bundle that changes after a comparison that passed is not uploaded"
