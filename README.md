# Ringo List

A simple Android watchlist for anime, TV shows, movies, manga and manhwa — styled after Microsoft To Do / FitNotes. Local-first (no account), with optional online cover/title lookup.

## Install

Download **`RingoList.apk`** from this repo (or from the Releases page) and sideload it. It's debug-signed, so Android may ask you to allow installs from your browser/files app.

## Features

- **Lists by status:** Want / Watching / Done / Dropped, plus filters by type (Anime, TV Show, Movie, Manga, Manhwa, Manhua, Comic) and a **▲ Recommended** filter (your "triangle" mark).
- **Progress tracking:** episode/chapter counter with −/+ steppers and a quick **+** button on each row; reaching the total marks it Done and stamps the finished date.
- **Ratings & notes:** optional 1–5 stars, a ★/▲ bulk tool in Settings (sets all unrated ▲ titles to 4★), free-text notes, finished-date field, rewatch counter.
- **Add titles two ways:** search online (tap a result to add straight to Want) or manual entry.
  - Anime → Jikan/MyAnimeList (no key), Manga/Manhwa → MangaDex (no key), TV/Movies → TMDB (free key in Settings → TMDB API key).
- **Bulk cover fetch** (Settings → Covers): fills missing covers, year, totals and synopses for the whole list, rate-limit friendly, runs in the background.
- **Pick for me:** random pick from Want when you can't decide.
- **Duplicate finder:** flags same-type titles that are probably entered twice, with one-tap Merge.
- **Backup:** JSON export/import, plus copy-the-list-as-text for sharing.
- **Seeded list:** first launch preloads 477 titles (194 Want / 252 Done / 31 Dropped, 108 ▲ Recommended). Clearing the list or importing a backup never resurrects it.

## Build from source

Needs JDK 17 and the Android SDK (platform 34).

```bash
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk
./gradlew assembleRelease   # or assembleDebug
# APK: app/build/outputs/apk/release/app-release.apk
```

Stack: Kotlin + Jetpack Compose (Material 3), DataStore + JSON storage (same pattern as the ASA alarm app), plain `HttpURLConnection` for APIs — no Retrofit/Room/Coil dependencies.

## Notes

- All data stays on the device unless you export a backup.
- The Gradle `local.properties` (SDK path) is git-ignored; create your own pointing at your SDK.
