# External Audio Addon Late-Arrival Design

Date: 2026-08-25

Status: Approved with Media3 retry-exhaustion correction

## Goals

- Keep the existing Media3 `MergingMediaSource` external-audio proof of concept.
- Start video playback without waiting for audio addons while leaving the existing non-blocking subtitle behavior untouched.
- Discover the Nuvio-specific `audio` addon resource and query matching addons in parallel.
- Add valid external-audio tracks to a running ExoPlayer session without automatically selecting them.
- Preserve playback position, play/pause intent, audio selection, and subtitle state across the required source recomposition.
- Do not modify subtitle fetch, request lifecycle, late-arrival, sidecar, legacy reload, selection, callback, generation, or job-ownership code.
- Treat transient external-audio load errors as retryable and remove a track only when Media3 reaches an effectively terminal decision.
- Keep IDs independent from Media3 internal `Format.id` and `TrackGroup.id` prefix formats.

## Non-goals

- No MPV external-audio support.
- No sync, PAL, drift correction, FFmpeg, or audio server implementation.
- No Trakt, resume, HDR, Dolby Vision, embedded subtitle, or standard Stremio protocol redesign.
- No debrid URL, signed URL, or authorization data sent to audio addons.
- No changes of any kind to the existing addon subtitle pipeline or its request lifecycle.

## Selected Architecture

The player owns the background addon bridge.

Playback navigation continues to carry any already-resolved `ExternalAudioTrack` values, but the new addon bridge does not block navigation. After ExoPlayer has received and prepared the primary video media source, the controller starts audio-addon discovery in its own coroutine scope. Subtitle fetching continues through the existing post-prepare pipeline.

Audio queries begin immediately in the background, but a fast audio response is not applied before playback reaches its first playable transition. For normal ExoPlayer playback, pending audio results are flushed after the first rendered frame. For tunneled playback, the existing synthetic first-frame/READY transition is the equivalent gate. This prevents a fast addon response from introducing a source rebuild into the critical startup path.

## Audio Addon Discovery and Network Flow

The existing manifest parser already preserves unknown string resources as `AddonResource` values. The bridge therefore filters enabled installed addons whose manifest advertises `audio` and whose type/id-prefix constraints match the current request. Standard `stream` and `subtitles` detection remains unchanged.

The repository queries matching addons concurrently under a supervisor scope:

```text
GET {addonBaseUrl}/audio/{canonicalType}/{encodedVideoId}.json
```

- `tv` is canonicalized to `series`, matching existing stream/subtitle behavior.
- The current canonical player `videoId` is reused exactly, including existing series IDs such as `tt1234567:1:3`.
- Existing addon base-path and base-query handling is reused.
- Per-addon timeout is allowed, but it is a background query timeout and never a player-startup timeout.
- One addon failure does not cancel other requests.
- All addon failures or an empty result leave normal video playback untouched.
- Requests contain only the endpoint path identity (`type` and `videoId`). Selected stream URLs, debrid tokens, signed URLs, and playback headers are not forwarded.

The response shape is:

```json
{
  "audios": [
    {
      "id": "tr-dub-v1",
      "url": "https://audio.example/movie-tr.m4a",
      "label": "Türkçe Dublaj",
      "language": "tr",
      "headers": {}
    }
  ]
}
```

`id`, `url`, and `label` are required nonblank strings. `language` defaults to `null`, and `headers` defaults to an empty map. Entries are decoded and validated independently so one malformed entry cannot discard valid siblings. Response-provided headers are sanitized by the existing playback networking path and applied only to that audio URL.

## Stable Effective Track Identity

Each valid raw track ID is namespaced with the manifest addon ID. Both components are percent-encoded independently and then joined with `::`:

```text
percentEncode(addonId)::percentEncode(rawTrackId)
```

For ordinary safe identifiers this remains readable, for example:

```text
com.foo.audio::tr-dub
com.bar.audio::tr-dub
```

Separately encoding components prevents separator ambiguity. URL values, query tokens, labels, and other transient metadata are never used for identity. Duplicate raw IDs within one addon are deduplicated deterministically with the first valid response entry winning. Different addons returning the same raw ID remain distinct.

The resulting effective ID is stored in `ExternalAudioTrack.id` and continues through the existing stable metadata field used by selection and restoration. Matching must not depend on Media3 internal `Format.id` or `TrackGroup.id` child prefixes such as `0:` or `1:`.

## Audio Late-Arrival State and Guards

Audio requests are bound to a content identity containing:

- a monotonically increasing generation,
- canonical content type,
- current canonical `videoId`, and
- the active player lifecycle.

Starting a different episode/stream or releasing the player cancels the active audio-addon job and invalidates the audio generation. Every progressive audio emission and final audio result rechecks the generation and content identity before touching controller state. A stale audio response is ignored even if cancellation races with network completion.

Subtitle fetching and rendering are out of scope for implementation changes. No subtitle generation/content guard, job ownership, callback wrapper, repository change, or new subtitle test infrastructure will be added. The external-audio recomposition boundary must preserve the subtitle state/configuration it receives without changing how the subtitle system produces or manages that state.

## Runtime External-Audio Recomposition

Progressive addon emissions are accumulated in installed-addon order and response order. An emission that contains no new effective track ID does not rebuild the player.

All external-audio source changes, including late arrival and terminal-load fallback, pass through one serialized recomposition coordinator. Before recomposition the controller captures:

- current position,
- `playWhenReady`,
- the selected embedded or external audio identity,
- current media-item subtitle configurations, and
- current subtitle selection/OFF state already managed by the existing player state.

The existing `PlayerMediaSourceFactory` creates the replacement source from the unchanged video source plus the current valid external-audio list. The controller sets it at the captured position, prepares it, restores `playWhenReady`, and restores the previous audio selection through the stable external ID or existing embedded-track fallback identity. New addon audio is not auto-selected; it only becomes available in the audio menu.

The existing subtitle configuration and selection restoration mechanisms remain authoritative. A late audio arrival must not remove addon subtitles, embedded subtitles, sidecar subtitles, or the user’s subtitle OFF state.

## Media3 1.8.0 Terminal Failure Semantics

The vendored `app/libs/lib-exoplayer-release.aar` bytecode was inspected for `ProgressiveMediaPeriod` and `Loader.LoadTask`.

Observed behavior:

1. `ProgressiveMediaPeriod.onLoadError` asks the policy for `getRetryDelayMsFor`.
2. `C.TIME_UNSET` produces `Loader.DONT_RETRY_FATAL`.
3. A finite delay is passed through `configureRetry`:
   - retry configuration success produces a retry action;
   - deferred retry produces `Loader.DONT_RETRY`, which is not fatal.
4. The event listener receives `wasCanceled = !loadErrorAction.isRetry()`. Consequently, `wasCanceled=true` represents both immediate fatal and deferred-retry cases and cannot independently classify terminal failure.
5. `Loader.LoadTask.maybeThrowError(minRetryCount)` throws its current error only when `errorCount > minRetryCount` (strictly greater, not greater-or-equal).
6. `ProgressiveMediaPeriod.maybeThrowError` supplies `loadErrorHandlingPolicy.getMinimumLoadableRetryCount(dataType)` to the loader.

The external-audio policy wrapper therefore delegates every policy method and correlates the policy decision with the later media-source error event by load task ID:

- `retryDelay == C.TIME_UNSET`: immediate terminal candidate; report once when the corresponding event confirms the non-retry action.
- finite retry delay and `errorCount <= minimumRetryCount`: transient; retain the track.
- finite retry delay and `errorCount > minimumRetryCount`: retry-exhausted candidate. Report only when the event indicates a real retry action (`wasCanceled=false`), matching the loader state for which `maybeThrowError(minRetryCount)` can surface the fatal error.
- finite delay with `wasCanceled=true`: deferred retry; retain the track even if the error count is high.

The tracker reports at most once per external source. The existing player generation guard rejects duplicate, stale, and post-release terminal callbacks. The wrapper delegates fallback selection, retry delay, minimum retry count, and load-task conclusion behavior to preserve the current `PlayerLoadErrorHandlingPolicy` contract.

## Testing Strategy

Tests will be written before production changes for each behavior:

- Serialization: language present/omitted, headers omitted, invalid records fail closed.
- Audio response mapping: valid, empty, malformed, mixed valid/invalid.
- Identity: cross-addon collision safety and deterministic same-addon deduplication.
- Manifest discovery: `audio` selection without stream/subtitle regression.
- Repository concurrency/failure isolation: one failure preserves other results; all failures return empty.
- Audio late arrival: no pre-first-frame rebuild, new track appears after the playback gate, no automatic selection, and the existing subtitle state/configuration survives recomposition.
- Audio guards: stale content, stale generation, duplicate callback, and release are ignored.
- Media3 policy: transient retry retained, retry exhaustion terminal once, `TIME_UNSET` terminal once, deferred retry retained.
- Existing media-source regressions: video child zero, merge flags false, stable metadata identity, subtitle refresh restoration, and no-external fast path.
- No subtitle pipeline production code or subtitle request-lifecycle tests are added or modified; existing affected regression tests are only executed for verification.

## Planned Commit Boundaries

1. `docs: design late-arriving external audio addons`
2. `fix(player): harden external audio contract and retries`
3. `feat(addons): add background external audio resource bridge`
4. `test(addons): cover external audio addon bridge`
5. `docs: document external audio addon protocol`

Exact boundaries may be adjusted to keep every commit buildable and focused. Existing commits will not be rewritten or squashed.
