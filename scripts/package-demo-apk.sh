#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."
sdk=${ANDROID_SDK_ROOT:-${ANDROID_HOME:?Set ANDROID_HOME or ANDROID_SDK_ROOT}}
zipalign="$sdk/build-tools/34.0.0/zipalign"
apksigner="$sdk/build-tools/34.0.0/apksigner"
case "$(uname -s)" in
  MINGW*|MSYS*) zipalign+=.exe; apksigner+=.bat ;;
esac

if [[ ${1:-} == --require-release-key ]]; then
  : "${ANDROID_SIGNING_KEYSTORE:?Configure ANDROID_SIGNING_KEYSTORE in GitHub Actions Secrets; refusing to publish with a temporary key}"
fi

mkdir -p release
work=$(mktemp -d release/.apk-signing.XXXXXX)
trap 'rm -f "$work/app.keystore" "$work/aligned.apk" "$work/supabase-demo.apk"; rmdir "$work"' EXIT
key="$work/app.keystore"
if [[ -n ${ANDROID_SIGNING_KEYSTORE:-} ]]; then
  : "${ANDROID_SIGNING_STORE_PASSWORD:?Missing signing store password}"
  : "${ANDROID_SIGNING_KEY_ALIAS:?Missing signing key alias}"
  : "${ANDROID_SIGNING_KEY_PASSWORD:?Missing signing key password}"
  umask 077
  printf '%s' "$ANDROID_SIGNING_KEYSTORE" | base64 --decode > "$key"
else
  ANDROID_SIGNING_KEY_ALIAS=demo
  ANDROID_SIGNING_STORE_PASSWORD="$(python -c 'import secrets; print(secrets.token_hex(24))')"
  ANDROID_SIGNING_KEY_PASSWORD=$ANDROID_SIGNING_STORE_PASSWORD
  export ANDROID_SIGNING_STORE_PASSWORD
  keytool -genkeypair -keystore "$key" -storetype PKCS12 \
    -storepass:env ANDROID_SIGNING_STORE_PASSWORD -alias demo \
    -dname 'CN=Dspread Demo Only' -keyalg RSA -keysize 2048 -validity 3650 -noprompt
fi
export ANDROID_SIGNING_STORE_PASSWORD ANDROID_SIGNING_KEY_PASSWORD

"$zipalign" -f -p 4 pos_android_app/build/outputs/apk/release/pos_android_app-release-unsigned.apk "$work/aligned.apk"
"$apksigner" sign --ks "$key" --ks-key-alias "$ANDROID_SIGNING_KEY_ALIAS" \
  --ks-pass env:ANDROID_SIGNING_STORE_PASSWORD --key-pass env:ANDROID_SIGNING_KEY_PASSWORD \
  --v4-signing-enabled false --out "$work/supabase-demo.apk" "$work/aligned.apk"
"$apksigner" verify --verbose --print-certs "$work/supabase-demo.apk"
python - "$work/supabase-demo.apk" <<'PY'
import re
import sys
import zipfile

credentials = re.compile(rb'eyJ[A-Za-z0-9_-]{15,}\.[A-Za-z0-9_-]{15,}\.[A-Za-z0-9_-]{15,}|sb_secret_[A-Za-z0-9_-]{12,}|-----BEGIN (?:RSA |EC )?PRIVATE KEY-----')
with zipfile.ZipFile(sys.argv[1]) as apk:
    for name in apk.namelist():
        if name.lower().endswith(('.keystore', '.jks', '.p12')) or (
            name.startswith('assets/') and (name.lower().endswith(('.asc', '.bin')) or
                'D60_ibox_emv_' in name or name.endswith('/NIGERIA_emv.xml'))
        ):
            raise SystemExit(f'Internal file found in APK: {name}')
        if not name.endswith('/') and credentials.search(apk.read(name)):
            raise SystemExit(f'Possible embedded credential found in APK: {name}')
PY
mkdir -p release
cp "$work/supabase-demo.apk" release/supabase-demo.apk
(cd release && sha256sum supabase-demo.apk > supabase-demo.apk.sha256)
