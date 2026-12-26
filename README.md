# CREW PERSONAL Android — technical starter

Android Studio / GitHub Actions source project. It is **not yet a production app** and does not yet synchronize the calendar.

## Included
- Opens the official Aeroflot crew login inside Android WebView.
- Credentials are entered directly on the official page.
- WebView cookies/storage stay on the Android device.
- Diagnostic button reports only localStorage/sessionStorage key names, never values.
- GitHub Actions workflow builds a debug APK automatically after the source is pushed to `main`.

## Not yet implemented
Calendar API synchronization is not enabled yet. Observed browser requests used a Bearer authorization header. We have not verified where the site stores the token or whether WebView exposes the same authenticated runtime. This starter intentionally does not extract or display token values. The next step is to test login in the Android app and inspect only storage key names, then implement same-origin API access without sending credentials to a third-party server.

## Build
Push this project to a GitHub repository. GitHub Actions builds `app-debug.apk`; download it from the workflow run's Artifacts section and install it on Android. No credentials are included.
