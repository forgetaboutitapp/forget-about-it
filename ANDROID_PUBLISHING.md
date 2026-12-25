# Android and F-Droid publishing

The `Android publish` workflow runs on pushes to `main` and tags beginning with `v`. It runs JVM unit tests and publishes a signed APK to the F-Droid repo on both triggers. Only explicitly pushed `v*` tags create GitHub Releases; main beta builds do not create Git tags or GitHub Releases. Previous APKs remain in the F-Droid `repo/` folder and tagged APKs remain in GitHub Releases. The app's Android `versionCode` is the monotonically increasing Actions run number. Tag builds use the tag as `versionName`; `main` builds use the full commit SHA.

Local builds use application ID `com.github.forgetaboutitapp.forgetaboutit_local`; CI uses `com.github.forgetaboutitapp.forgetaboutit`.

## One-time setup

1. Create two long-lived Java keystores: one for signing the app APK and one for signing the F-Droid repository index. Back up both keystores securely. Replacing either key later breaks updates or repository trust.
2. In repository **Settings → Secrets and variables → Actions**, add these repository secrets:

   - `ANDROID_SIGNING_KEYSTORE`: base64-encoded app keystore (`base64 -w0 app-release.jks` on Linux).
   - `ANDROID_SIGNING_STORE_PASSWORD`
   - `ANDROID_SIGNING_KEY_ALIAS`
   - `ANDROID_SIGNING_KEY_PASSWORD`
   - `FDROID_REPO_KEYSTORE`: base64-encoded F-Droid index keystore.
   - `FDROID_REPO_STORE_PASSWORD`
   - `FDROID_REPO_KEY_ALIAS`
   - `FDROID_REPO_KEY_PASSWORD`

3. In **Settings → Pages**, set the source to the `fdroid-pages` branch, root directory. The repository address will be `https://forgetaboutitapp.github.io/forget-about-it/repo`.
4. Run a push to `main` or push a `v*` tag. Add that repository URL in the F-Droid client.

The workflow creates `fdroid-pages` on its first successful run and keeps previous APKs there. GitHub Pages must be enabled once in repository settings; the workflow cannot change that repository setting itself.
