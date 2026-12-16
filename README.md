# DaySync v3.0 — Orange & White Android Timetable, Live GPS Map & Focus Shield

Offline-first Android application built with Kotlin, AndroidX WebView, Leaflet (CartoDB Voyager / OpenStreetMap), Open-Meteo Weather API, and Nominatim Geocoding (zero paid API keys, zero cloud lock-in).

## Key Features
- **Orange & White Modern UI**: Zero black backgrounds across the web interface, full-screen alarm activity, focus shield screen, and custom launcher icon.
- **Email & Mobile Login + Custom Profile**: Local OTP login flow, profile avatar upload, daily step goal, and starter schedule selector.
- **Custom Timetable Engine**: Add, edit, and delete daily schedule blocks with automatic syncing to native Android exact alarms, the system Clock app, and Calendar.
- **Dynamic Study Focus Shield**: Reads your custom Study slots from local storage to enable Android Do Not Disturb and block distracting social apps.
- **Live GPS Walk Map & Weather**: Native `LocationManager` GPS stream rendered on Leaflet street maps with free Open-Meteo temperature and Nominatim location names.
- **Daily Hardware Step Counter**: Uses Android `Sensor.TYPE_STEP_COUNTER` with automatic midnight reset.

## CI/CD Build (GitHub Actions)
Push to `main` to trigger `.github/workflows/build-apk.yml` and download `DaySync-Android-APK` from the **Artifacts** section.
