# Agent Notes

## Project Summary

This repository is a small Spring Boot proof of concept for downloading YouTube video and audio with `yt-dlp` and optional ffmpeg.

- Build tool: Maven.
- Framework: Spring Boot `2.7.18`.
- Source compatibility in `pom.xml`: Java `1.8`.
- Local IDE/test environment currently uses JDK 17.
- Main class: `com.example.youtobedl.YoutobeDlApplication`.
- Static UI entry point: `src/main/resources/static/index.html`.

The package name and artifact intentionally use the existing spelling `youtobedl` / `youtobe-dl`. Do not rename them casually because tests, paths, and Spring component scanning depend on the current layout.

## Repository Layout

- `pom.xml` defines the Spring Boot web, validation, and test dependencies.
- `src/main/java/com/example/youtobedl` contains the app code.
- `src/main/resources/application.yml` contains runtime configuration.
- `src/main/resources/static/index.html` is the browser UI.
- `src/test/java/com/example/youtobedl` contains controller and service tests.
- `tmp/yt_dlp_wrapper.py` and `tmp/yt-dlp-wrapper.cmd` are local helper scripts for forcing `yt_dlp` format `18`; treat them as local tooling.
- `tools/`, `downloads/`, `target/`, and `*.log` files are generated or machine-local artifacts and should not be edited unless the user explicitly asks.

## Run And Test

Use Maven from the repository root.

```powershell
mvn test
mvn spring-boot:run
```

The app serves the static page from `/` and the API under `/api/youtube`.

`src/main/resources/application.yml` currently sets:

```yaml
youtube:
  downloader:
    output-dir: downloads
    yt-dlp-command: yt-dlp
    ffmpeg-location:
    proxy: ${YOUTUBE_PROXY:${HTTPS_PROXY:${HTTP_PROXY:}}}
    timeout-seconds: 1200
server:
  port: 8081
```

If a different port is needed, pass a Spring Boot argument rather than changing the default permanently.

## Runtime Tooling

The service can use either configured commands from `application.yml` or bundled local tools.

- If `youtube.downloader.yt-dlp-command` is `yt-dlp` or `yt-dlp.exe` and `tools/yt-dlp.exe` exists, the service auto-detects the bundled executable.
- If `youtube.downloader.ffmpeg-location` is blank and `tools/ffmpeg/bin/ffmpeg.exe` exists, the service auto-detects that ffmpeg directory.
- With ffmpeg, video downloads use format selector `bv*+ba/b`, pass `--ffmpeg-location`, and merge to mp4 for bundle video.
- Without ffmpeg, video downloads use format selector `18/b`.
- Bundle audio prefers extracting `audio.mp3` from the downloaded video with ffmpeg; if that fails, it falls back to a separate `yt-dlp -x --audio-format mp3` command.
- `youtube.downloader.proxy` is passed to `yt-dlp --proxy` for video and audio downloads. It defaults from `YOUTUBE_PROXY`, then `HTTPS_PROXY`, then `HTTP_PROXY`.

Do not hard-code absolute local paths to `yt-dlp`, ffmpeg, or downloaded files in source code.

## API Behavior

`YoutubeDownloadController` exposes:

- `POST /api/youtube/download` with JSON `{ "url": "..." }`; returns `fileName` and `filePath` for a single downloaded file.
- `POST /api/youtube/bundle` with JSON `{ "url": "..." }`; returns `videoId`, plus `video` and `audio` asset objects.
- `GET /api/youtube/files/{videoId}/{assetType}` streams a generated bundle asset as an attachment.

Valid `assetType` values are `video` and `audio`.

Validation and error behavior:

- Blank URLs are rejected with HTTP 400 and message `url must not be blank`.
- Malformed URLs or unsupported schemes are rejected as invalid YouTube links.
- Non-YouTube hosts are rejected with `url must be a YouTube link`.
- Download failures throw `DownloadFailedException` and are returned as HTTP 500 JSON unless the response is already committed or the client disconnected.

## Download Semantics

`YoutubeDownloadService` is the core workflow.

- Only `http` and `https` YouTube URLs are accepted.
- Accepted hosts are `youtu.be`, `youtube.com`, and subdomains of `youtube.com`.
- `/watch` URLs are normalized to keep only the `v` parameter, which strips playlist and radio parameters.
- All `yt-dlp` commands include `--no-playlist`.
- Video IDs must match `[A-Za-z0-9_-]{6,}`.
- Single downloads write to the configured output directory using `%(title)s-%(id)s.%(ext)s`.
- Bundle downloads write under `downloads/requests/{videoId}` by default.
- Before a bundle run, matching old `video.*` and `audio.*` files for that `videoId` are deleted.
- Bundle video files are named with the `video.` prefix; audio files use the `audio.` prefix or `audio.mp3`.

Keep these output naming rules aligned with `resolveAssetPath`, controller tests, and the static UI.

## Removed Scope

The app no longer includes song-name search, candidate selection, lyrics/LRC generation, OpenAI image generation, sheet-image enhancement, local Whisper transcription, Photoshop automation, or `/api/song-jobs/*`.

Do not reintroduce those features unless the user explicitly asks for them again and tests are added for the new behavior.

## Frontend Notes

`src/main/resources/static/index.html` is a standalone Chinese UI.

- It posts to `/api/youtube/bundle`.
- It expects `video` and `audio` objects with `available`, `fileName`, `downloadUrl`, and `message`.
- Keep the page dependency-free unless there is a strong reason to introduce a build step.
- If the bundle response shape changes, update both the HTML and `YoutubeDownloadControllerTest`.

## Testing Guidelines

Tests should avoid real network downloads.

- Mock `CommandExecutor` for service behavior.
- Use temporary directories for generated files.
- Add service tests when changing URL normalization, command construction, ffmpeg detection, output paths, or bundle cleanup.
- Add controller tests when changing request validation, response JSON, status codes, or file streaming.

## Encoding And Comments

Maven resources are copied as UTF-8 and IntelliJ marks `src/main/java` as UTF-8. Some existing Java comments and log messages already appear as mojibake. When touching those areas:

- Do not add more mojibake.
- Prefer clear ASCII or valid UTF-8 text.
- Preserve behavior while cleaning nearby corrupted comments/log messages only when it is part of the requested change.

## Generated And Local Files

The root `.gitignore` excludes:

- `/target/`
- `/downloads/`
- `/downloads-api2/`
- `/downloads-hq/`
- `/downloads-test/`
- `/downloads-test2/`
- `/app*.log`
- `/http*.log`
- `/tools/`
- `/.tmp-pip/`
- `/.venv-whisper/`

Treat these as build output, downloaded media, local logs, or local binary tools. Do not use generated `target/classes` files as the source of truth; edit files under `src/` instead.
