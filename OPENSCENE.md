# Nuvio OpenScene

This experimental desktop branch targets Nuvio Desktop 0.1.44-beta. It has been tested on Windows with the built-in player. The upstream Nuvio project maintains the original app.

## Try the panel

Build this branch following the desktop build instructions in the README. For a local video named `sample.mkv`, save this example beside it as `sample.mkv.openscene.json`. The first 30 seconds will show a sample cast member. A song appears independently between seconds 12 and 22.

```json
{
  "version": 1, "offset": 0, "duration": 30,
  "people": [{"name": "Alex Lee", "role": "Pilot"}],
  "scenes": [{"start": 0, "end": 30, "cast": [0]}],
  "songs": [{"start": 12, "end": 22, "title": "Example", "artist": "Sample Band"}]
}
```

Show the playback controls by moving the pointer or pausing. Each cast list spans the scene, including reaction shots. Seeking changes the visible scene. Times are seconds from the start, including the start and excluding the end. Cast indices start at zero.

## Streamed movies

Run a compatible local metadata service separately, then launch this branch with `OPENSCENE_API=1` in its environment. Select a movie and use the built-in player as usual. The client asks the service for a timeline once the movie ID and duration are known.

```http
GET /v1/movies/tt0137523/timeline?duration=8346.13 HTTP/1.1
Host: 127.0.0.1:8765
```

The path accepts an IMDb movie ID or numeric TMDB movie ID. Return HTTP 200 with a JSON timeline of at most 2 MiB, using the fields above plus the matching `imdb` or `tmdb` field and a `source_duration` equal to the full `duration`. The offset must be zero. Return 404 for missing data or 409 for an ambiguous edition. Runtime differences must be under three seconds for movies lasting at least one hour and under two seconds for shorter titles. Similar lengths alone cannot establish that two cuts align.

OpenScene sends only the ID and runtime to the loopback service. It follows no redirects. Playback continues if metadata is missing. The service, database, media and account credentials are separate from this repository.

For troubleshooting, set `OPENSCENE_DIAGNOSTICS=1` to write the latest lookup status and runtime in milliseconds to `player-status.txt` in the working directory. Leave it unset during normal use.

Run the integration's unit tests with `./gradlew :composeApp:desktopTest --tests '*OpenSceneTest'`.
