#!/data/data/com.termux/files/usr/bin/bash
# Makes the release password for Focaryn's password lock (the older, make-it-in-Termux way).
#
#   ./make-release.sh 30d
#
# What it does:
#   1. makes a random 40-character password (never printed, never written to disk in plain text)
#   2. prints a HASH of it. You paste that hash into the Focaryn app (Lock sheet, Drand time-lock, 'Use a hash from make-release.sh').
#   3. time-locks the password with tle (drand tlock) for the duration you give, and saves
#      only the encrypted file. Nobody can open it before then, including you.
#
# Run it right before you start the lock in the app, with the same duration.
# Needs: tle, python3  (pkg install python)
set -eu

DUR="${1:?usage: make-release.sh <duration, e.g. 30d>}"
command -v tle >/dev/null 2>&1 || { echo "tle not found"; exit 1; }
command -v python3 >/dev/null 2>&1 || { echo "python3 not found (pkg install python)"; exit 1; }

OUT="$HOME/selflock-release"
mkdir -p "$OUT"
STAMP="$(date +%Y%m%d-%H%M%S)"
FILE="$OUT/release-$STAMP.tlock"

RES="$(python3 -I - <<'PY'
import hashlib, os, secrets, string
alpha = string.ascii_letters + string.digits
pw = "".join(secrets.choice(alpha) for _ in range(40))
salt = os.urandom(16)
iters = 200000
h = hashlib.pbkdf2_hmac("sha256", pw.encode(), salt, iters, 32)
print(pw)
print("pbkdf2$%d$%s$%s" % (iters, salt.hex(), h.hex()))
PY
)"
PW="$(printf '%s\n' "$RES" | sed -n 1p)"
HASH="$(printf '%s\n' "$RES" | sed -n 2p)"
unset RES

# printf is a shell builtin, so the password is not visible in the process list.
printf '%s' "$PW" | tle -D "$DUR" -o "$FILE"
unset PW

[ -s "$FILE" ] || { echo "encryption failed, nothing saved"; rm -f "$FILE"; exit 1; }

# Sanity check: opening it now must FAIL. If it works, the time-lock is not working.
if tle -d "$FILE" >/dev/null 2>&1; then
  echo "WARNING: the file opened immediately. Do NOT use this lock."
  rm -f "$FILE"
  exit 1
fi

printf '%s\n' "$HASH" > "$OUT/release-$STAMP.hash.txt"

echo
echo "Time-locked password : $FILE"
echo "Opens after          : $DUR from now"
echo
echo "Paste this hash into Focaryn (password lock, hash box):"
echo
echo "$HASH"
echo
echo "When the time comes:  tle -d $FILE"
echo "Then type that password into Focaryn > the item > Reveal and release."
echo "Back up the .tlock file somewhere safe: lose it and only a factory reset helps."
