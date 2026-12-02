# Releasing to Google Play

The **Release bundle (Google Play)** workflow builds a signed `.aab`.

## One-time setup

1. Create an upload key (keep the file and passwords out of the repository):

   ```bash
   keytool -genkeypair -v -keystore portfoliosense-upload.jks -alias upload \
     -keyalg RSA -keysize 4096 -validity 10000
   base64 -w0 portfoliosense-upload.jks > portfoliosense-upload.jks.b64   # macOS: base64 -i ... -o ...
   ```

2. Add four repository secrets (Settings > Secrets and variables > Actions):
   `ANDROID_KEYSTORE_BASE64` (contents of the `.b64` file), `ANDROID_KEYSTORE_PASSWORD`,
   `ANDROID_KEY_ALIAS` (`upload` above) and `ANDROID_KEY_PASSWORD`.

3. In Play Console keep **Play App Signing** on; this key is only the upload key.

## Each release

1. Actions > *Release bundle (Google Play)* > Run workflow, on `main`.
2. Download the `portfoliosense-release-aab-<versionCode>` artifact from the run page.
3. Upload it in Play Console (Testing > Closed testing > Create release).

`versionCode` is the workflow run number + 100, shown in the run summary together with the
upload certificate's SHA-256, so Play never sees a repeated code. Local builds use
`-PversionCode=N` (default in `app/build.gradle.kts`). Bump `versionName` there for user-visible releases.

If Play says the bundle is signed with the wrong key, compare the SHA-256 in the run summary with
the one Play Console shows under App integrity before changing anything.
