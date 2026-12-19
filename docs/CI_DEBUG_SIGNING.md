# Stable CI debug signing key

The Debug APK uses the debugConfig signing configuration in app/build.gradle.kts:
- Keystore file: repository root debug.keystore
- Store password: android
- Alias: androiddebugkey
- Key password: android

The workflow accepts an optional GitHub Actions repository secret named
MIZAN_DEBUG_KEYSTORE_BASE64. When configured, this keystore is restored before
the build. This makes subsequent Debug APKs signed with the same certificate,
which is required for Android to install an update over the previous APK.

## Create the key once

Run the following commands in a trusted environment with Java's keytool and
GNU base64 available:

```bash
keytool -genkeypair -noprompt \
  -keystore debug.keystore \
  -storepass android \
  -alias androiddebugkey \
  -keypass android \
  -keyalg RSA \
  -keysize 2048 \
  -validity 10000 \
  -dname "CN=Mizan Debug,O=Mizan,C=YE"

base64 -w0 debug.keystore
```

Copy the single-line Base64 output. In GitHub, open the repository's
Settings -> Secrets and variables -> Actions -> New repository secret.
Set the secret name to MIZAN_DEBUG_KEYSTORE_BASE64 and paste the output as
the value.

Do not commit debug.keystore, a Base64 copy of it, or any private-key
material to the repository. Keep a protected backup of the original keystore:
if it is lost, newly generated APKs will have a different signing certificate
and Android will not accept them as updates over installs signed by the old key.

If the secret is not configured, the workflow intentionally retains its
existing fallback behavior and generates a temporary debug key so tests and
APK assembly can still complete. Those fallback builds are not guaranteed to
be update-compatible with previous CI artifacts.
