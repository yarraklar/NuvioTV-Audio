# External Audio Addon Late-Arrival Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a Nuvio-specific background `audio` addon bridge and safely expose late-arriving external audio in a running ExoPlayer session without delaying video startup or changing the subtitle pipeline.

**Architecture:** A focused repository discovers enabled `audio` resources, queries addons concurrently, maps each response independently, and progressively emits an installed-addon-ordered list with addon-namespaced stable IDs. The player owns an audio-only generation/content session, holds early results until the existing first-playable gate, and serializes the existing Media3 source-recomposition path so position, play state, audio selection, and existing subtitle configuration survive. A per-external-source policy wrapper correlates Media3 1.8.0 policy decisions with load events so transient and deferred retries are retained while non-retriable and exhausted retries fall back once.

**Tech Stack:** Kotlin, Android, Hilt, Retrofit, Moshi, kotlinx.serialization, coroutines, Media3 1.8.0, JUnit 4, MockK, Gradle.

**Spec:** `docs/superpowers/specs/2026-08-25-external-audio-addon-late-arrival-design.md`

## Global Constraints

- Continue on `feature/external-audio-poc`; do not rewrite, squash, or amend the existing feature history.
- Keep the existing video-first `MergingMediaSource(false, false, ...)` architecture.
- Do not depend on Media3 internal `Format.id` or `TrackGroup.id` `0:`/`1:` prefixes; use `ExternalAudioTrack.id` metadata identity.
- Do not modify subtitle fetch, request lifecycle, late-arrival, sidecar, legacy reload, selection, callback, generation, job-ownership, or subtitle test infrastructure.
- Do not modify MPV external-audio behavior, Trakt/resume/seek, HDR/Dolby Vision, or sync/PAL/drift logic.
- Never send the selected stream URL, debrid URL/token, authorization header, or playback headers to an audio addon.
- Apply response `headers` only to that response track’s audio URL through existing header sanitization.
- Do not log full external-audio URLs, addon configuration query strings, signed URLs, or authorization values.
- Every production behavior change follows RED → verify expected failure → minimal GREEN → verify pass → refactor while green.
- Preserve unrelated user changes and avoid formatting-only edits.

## File Structure

New focused files:

- `app/src/main/java/com/nuvio/tv/data/remote/dto/ExternalAudioResponseDto.kt`: tolerant wire response container.
- `app/src/main/java/com/nuvio/tv/data/mapper/ExternalAudioMapper.kt`: per-entry validation and stable addon namespace mapping.
- `app/src/main/java/com/nuvio/tv/domain/repository/ExternalAudioRepository.kt`: player-facing background query contract.
- `app/src/main/java/com/nuvio/tv/data/repository/ExternalAudioRepositoryImpl.kt`: manifest filtering, URL construction, concurrent requests, failure isolation, and progressive accumulation.
- `app/src/main/java/com/nuvio/tv/ui/screens/player/ExternalAudioAddonSession.kt`: audio-only generation/content/gate state independent of Android player objects.
- `app/src/test/java/com/nuvio/tv/data/mapper/ExternalAudioMapperTest.kt`: response validation, optional fields, collision, and deduplication.
- `app/src/test/java/com/nuvio/tv/data/mapper/AddonMapperAudioResourceTest.kt`: manifest boundary characterization for `audio`, `stream`, and `subtitles`.
- `app/src/test/java/com/nuvio/tv/data/repository/ExternalAudioRepositoryImplTest.kt`: discovery, canonical endpoint, concurrency, progressive results, and network isolation.
- `app/src/test/java/com/nuvio/tv/ui/screens/player/ExternalAudioAddonSessionTest.kt`: startup gate, stale identity/generation, duplicate emission, and release behavior.

Existing files modified:

- `app/src/main/java/com/nuvio/tv/domain/model/ExternalAudioTrack.kt`: make `language` genuinely optional.
- `app/src/main/java/com/nuvio/tv/data/remote/api/AddonApi.kt`: add only the dynamic audio endpoint method.
- `app/src/main/java/com/nuvio/tv/core/di/RepositoryModule.kt`: bind the new repository interface.
- `app/src/main/java/com/nuvio/tv/ui/screens/player/ExternalAudioMediaSource.kt`: replace first-error reporting with correlated Media3 terminal classification.
- `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerMediaSourceFactory.kt`: install one external policy/reporter pair per external source.
- `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerRuntimeController.kt`: inject repository and own only audio-addon jobs/session/recomposition serialization state.
- `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerRuntimeControllerExternalAudio.kt`: unify terminal fallback and late-arrival recomposition.
- `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerRuntimeControllerInitialization.kt`: reset/start the audio query and open the late-arrival gate at existing Exo first-playable events.
- `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerRuntimeControllerLifecycle.kt`: cancel/invalidate audio-only addon state at release.
- `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerViewModel.kt`: pass the injected repository to the controller.
- `app/src/test/java/com/nuvio/tv/domain/model/ExternalAudioTrackJsonTest.kt`: serialization hardening coverage.
- `app/src/test/java/com/nuvio/tv/ui/screens/player/ExternalAudioFailurePolicyTest.kt`: Media3 decision matrix and one-shot/generation coverage.
- `docs/CUSTOM_EXTERNAL_MEDIA_GUIDE.md`: final implementation, protocol, tests, commits, and conflict map.

Explicitly untouched subtitle implementation files include `SubtitleRepositoryImpl.kt`, `SubtitleRepository.kt`, `PlayerRuntimeControllerObservers.kt`, `PlayerSidecarSubtitles.kt`, and all subtitle selection/reload helpers.

---

### Task 1: Make the External-Audio Serialization Contract Genuinely Optional

**Files:**
- Modify: `app/src/test/java/com/nuvio/tv/domain/model/ExternalAudioTrackJsonTest.kt`
- Modify: `app/src/main/java/com/nuvio/tv/domain/model/ExternalAudioTrack.kt`

**Interfaces:**
- Produces: `ExternalAudioTrack.language: String? = null`.
- Preserves: `decodeExternalAudioTracks(String?): List<ExternalAudioTrack>` fail-closed filtering and ID deduplication.

- [ ] **Step 1: Write failing serialization tests**

Add literal JSON fixtures that assert: language present decodes to `"tr"`; language omitted decodes with `null`; headers omitted becomes `emptyMap()`; and blank `id`, `url`, or `label` entries are filtered while a valid sibling remains.

```kotlin
@Test
fun `language may be omitted from navigation JSON`() {
    val decoded = decodeExternalAudioTracks(
        """[{"id":"tr-dub","url":"https://audio.example/tr.m4a","label":"Türkçe Dublaj"}]"""
    )

    assertEquals(1, decoded.size)
    assertNull(decoded.single().language)
    assertTrue(decoded.single().headers.isEmpty())
}

@Test
fun `invalid required fields are filtered without discarding valid siblings`() {
    val decoded = decodeExternalAudioTracks(
        """[
          {"id":"","url":"https://audio.example/a.m4a","label":"A"},
          {"id":"bad-url","url":"","label":"B"},
          {"id":"bad-label","url":"https://audio.example/c.m4a","label":""},
          {"id":"ok","url":"https://audio.example/ok.m4a","label":"Valid","language":"tr"}
        ]"""
    )

    assertEquals(listOf("ok"), decoded.map(ExternalAudioTrack::id))
    assertEquals("tr", decoded.single().language)
}
```

The production mutation caught by the omitted-language test is removal of the nullable default, which makes the entire navigation list fail closed.

- [ ] **Step 2: Run the focused test and verify RED**

Run:

```powershell
.\gradlew.bat :app:testFullDebugUnitTest --tests "com.nuvio.tv.domain.model.ExternalAudioTrackJsonTest"
```

Expected: the omitted-language test fails because deserialization returns an empty list.

- [ ] **Step 3: Add the minimal contract default**

```kotlin
@Serializable
data class ExternalAudioTrack(
    val id: String,
    val url: String,
    val label: String,
    val language: String? = null,
    val headers: Map<String, String> = emptyMap()
)
```

- [ ] **Step 4: Re-run and verify GREEN**

Run the Task 1 command again. Expected: all `ExternalAudioTrackJsonTest` tests pass.

- [ ] **Step 5: Commit the contract hardening**

```powershell
git add app/src/main/java/com/nuvio/tv/domain/model/ExternalAudioTrack.kt app/src/test/java/com/nuvio/tv/domain/model/ExternalAudioTrackJsonTest.kt
git commit -m "fix(player): make external audio language optional"
```

---

### Task 2: Match External-Source Fallback to Media3 1.8.0 Terminal Decisions

**Files:**
- Modify: `app/src/test/java/com/nuvio/tv/ui/screens/player/ExternalAudioFailurePolicyTest.kt`
- Modify: `app/src/main/java/com/nuvio/tv/ui/screens/player/ExternalAudioMediaSource.kt`
- Modify: `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerMediaSourceFactory.kt`

**Interfaces:**
- Produces: `ExternalAudioLoadErrorHandlingPolicy(delegate, reporter) : LoadErrorHandlingPolicy`.
- Produces: `ExternalAudioLoadErrorReporter.recordPolicyDecision(loadTaskId, retryDelayMs, errorCount, minimumRetryCount)`.
- Produces: `ExternalAudioLoadErrorReporter.onLoadError(loadTaskId, error, wasCanceled)`.
- Consumes: the existing `PlayerLoadErrorHandlingPolicy` as an opaque delegate.

- [ ] **Step 1: Replace the first-error test with a failing decision matrix**

Cover these literal cases with distinct task IDs:

```kotlin
@Test
fun `retryable error below loader threshold does not trigger fallback`() {
    val errors = mutableListOf<IOException>()
    val reporter = ExternalAudioLoadErrorReporter(errors::add)
    reporter.recordPolicyDecision(1L, retryDelayMs = 750L, errorCount = 2, minimumRetryCount = 6)

    reporter.onLoadError(1L, IOException("timeout"), wasCanceled = false)

    assertTrue(errors.isEmpty())
}

@Test
fun `retry exhaustion triggers fallback exactly once`() {
    val errors = mutableListOf<IOException>()
    val reporter = ExternalAudioLoadErrorReporter(errors::add)
    reporter.recordPolicyDecision(2L, retryDelayMs = 3_000L, errorCount = 7, minimumRetryCount = 6)

    reporter.onLoadError(2L, IOException("exhausted"), wasCanceled = false)
    reporter.onLoadError(2L, IOException("duplicate"), wasCanceled = false)

    assertEquals(listOf("exhausted"), errors.map(IOException::getMessage))
}

@Test
fun `deferred retry is retained even above loader threshold`() {
    val errors = mutableListOf<IOException>()
    val reporter = ExternalAudioLoadErrorReporter(errors::add)
    reporter.recordPolicyDecision(3L, retryDelayMs = 3_000L, errorCount = 7, minimumRetryCount = 6)

    reporter.onLoadError(3L, IOException("deferred"), wasCanceled = true)

    assertTrue(errors.isEmpty())
}

@Test
fun `non retryable policy result triggers fallback once`() {
    val errors = mutableListOf<IOException>()
    val reporter = ExternalAudioLoadErrorReporter(errors::add)
    reporter.recordPolicyDecision(4L, C.TIME_UNSET, errorCount = 1, minimumRetryCount = 6)

    reporter.onLoadError(4L, IOException("404"), wasCanceled = true)

    assertEquals(listOf("404"), errors.map(IOException::getMessage))
}
```

Keep and adapt the existing generation test so a replaced composition and a post-release callback remain ignored.

- [ ] **Step 2: Run the focused policy test and verify RED**

```powershell
.\gradlew.bat :app:testFullDebugUnitTest --tests "com.nuvio.tv.ui.screens.player.ExternalAudioFailurePolicyTest"
```

Expected: compilation fails because the reporter does not yet expose policy-decision/task-ID methods.

- [ ] **Step 3: Implement the reporter state machine minimally**

Use a thread-safe task decision map plus the existing one-shot atomic guard:

```kotlin
private enum class ExternalAudioLoadDecision { TRANSIENT, NON_RETRIABLE, RETRIES_EXHAUSTED }

internal class ExternalAudioLoadErrorReporter(
    private val onTerminalError: (IOException) -> Unit
) {
    private val decisions = ConcurrentHashMap<Long, ExternalAudioLoadDecision>()
    private val reported = AtomicBoolean(false)

    fun recordPolicyDecision(
        loadTaskId: Long,
        retryDelayMs: Long,
        errorCount: Int,
        minimumRetryCount: Int
    ) {
        decisions[loadTaskId] = when {
            retryDelayMs == C.TIME_UNSET -> ExternalAudioLoadDecision.NON_RETRIABLE
            errorCount > minimumRetryCount -> ExternalAudioLoadDecision.RETRIES_EXHAUSTED
            else -> ExternalAudioLoadDecision.TRANSIENT
        }
    }

    fun onLoadError(loadTaskId: Long, error: IOException, wasCanceled: Boolean) {
        val decision = decisions.remove(loadTaskId) ?: return
        val terminal = when (decision) {
            ExternalAudioLoadDecision.NON_RETRIABLE -> wasCanceled
            ExternalAudioLoadDecision.RETRIES_EXHAUSTED -> !wasCanceled
            ExternalAudioLoadDecision.TRANSIENT -> false
        }
        if (terminal && reported.compareAndSet(false, true)) onTerminalError(error)
    }
}
```

- [ ] **Step 4: Add the delegating policy wrapper**

The wrapper returns every delegate value unchanged and records the values Media3 later uses:

```kotlin
internal class ExternalAudioLoadErrorHandlingPolicy(
    private val delegate: LoadErrorHandlingPolicy,
    private val reporter: ExternalAudioLoadErrorReporter
) : LoadErrorHandlingPolicy {
    override fun getRetryDelayMsFor(info: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val retryDelayMs = delegate.getRetryDelayMsFor(info)
        reporter.recordPolicyDecision(
            loadTaskId = info.loadEventInfo.loadTaskId,
            retryDelayMs = retryDelayMs,
            errorCount = info.errorCount,
            minimumRetryCount = delegate.getMinimumLoadableRetryCount(info.mediaLoadData.dataType)
        )
        return retryDelayMs
    }

    override fun getMinimumLoadableRetryCount(dataType: Int): Int =
        delegate.getMinimumLoadableRetryCount(dataType)

    override fun getFallbackSelectionFor(
        fallbackOptions: LoadErrorHandlingPolicy.FallbackOptions,
        loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo
    ): LoadErrorHandlingPolicy.FallbackSelection? =
        delegate.getFallbackSelectionFor(fallbackOptions, loadErrorInfo)

    override fun onLoadTaskConcluded(loadTaskId: Long) =
        delegate.onLoadTaskConcluded(loadTaskId)
}
```

In `buildExternalAudioMediaSource`, create one reporter and wrapper per track, install the wrapper on `ProgressiveMediaSource.Factory`, and forward `loadEventInfo.loadTaskId` to the reporter. Do not treat `wasCanceled` alone as terminal.

- [ ] **Step 5: Run policy and composition regressions**

```powershell
.\gradlew.bat :app:testFullDebugUnitTest --tests "com.nuvio.tv.ui.screens.player.ExternalAudioFailurePolicyTest" --tests "com.nuvio.tv.ui.screens.player.ExternalAudioCompositionTest" --tests "com.nuvio.tv.ui.screens.player.ExternalAudioFormatMetadataTest"
```

Expected: all selected tests pass.

- [ ] **Step 6: Commit terminal-failure hardening**

```powershell
git add app/src/main/java/com/nuvio/tv/ui/screens/player/ExternalAudioMediaSource.kt app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerMediaSourceFactory.kt app/src/test/java/com/nuvio/tv/ui/screens/player/ExternalAudioFailurePolicyTest.kt
git commit -m "fix(player): align external audio fallback with Media3 retries"
```

---

### Task 3: Decode Addon Audio Responses and Namespace Stable IDs

**Files:**
- Create: `app/src/test/java/com/nuvio/tv/data/mapper/ExternalAudioMapperTest.kt`
- Create: `app/src/test/java/com/nuvio/tv/data/mapper/AddonMapperAudioResourceTest.kt`
- Create: `app/src/main/java/com/nuvio/tv/data/remote/dto/ExternalAudioResponseDto.kt`
- Create: `app/src/main/java/com/nuvio/tv/data/mapper/ExternalAudioMapper.kt`

**Interfaces:**
- Produces: `ExternalAudioResponseDto(audios: List<Any> = emptyList())`.
- Produces: `ExternalAudioResponseDto.toExternalAudioTracks(addonId: String): List<ExternalAudioTrack>`.
- Produces: `namespaceExternalAudioTrackId(addonId: String, rawTrackId: String): String`.

- [ ] **Step 1: Write failing mapper tests**

Construct response maps directly so each record is independently observable. Assert:

```kotlin
@Test
fun `valid response maps optional fields and stable addon namespace`() {
    val response = ExternalAudioResponseDto(
        audios = listOf(
            mapOf(
                "id" to "tr-dub",
                "url" to "https://audio.example/tr.m4a",
                "label" to "Türkçe Dublaj",
                "language" to "tr",
                "headers" to mapOf("X-Audio-Key" to "audio-only")
            )
        )
    )

    assertEquals(
        listOf(
            ExternalAudioTrack(
                id = "com.foo.audio::tr-dub",
                url = "https://audio.example/tr.m4a",
                label = "Türkçe Dublaj",
                language = "tr",
                headers = mapOf("X-Audio-Key" to "audio-only")
            )
        ),
        response.toExternalAudioTracks("com.foo.audio")
    )
}
```

Add separate tests for an empty response, malformed non-map entries, one invalid plus one valid entry, omitted language/headers, two addon IDs sharing `tr-dub`, separator-containing IDs, and duplicate raw IDs within one addon where the first valid entry wins.

The mutation caught by collision tests is using raw track ID or URL as `ExternalAudioTrack.id`.

- [ ] **Step 2: Run mapper tests and verify RED**

```powershell
.\gradlew.bat :app:testFullDebugUnitTest --tests "com.nuvio.tv.data.mapper.ExternalAudioMapperTest"
```

Expected: compilation fails because the DTO and mapper do not exist.

- [ ] **Step 3: Add tolerant DTO and minimal per-entry mapper**

```kotlin
@JsonClass(generateAdapter = true)
data class ExternalAudioResponseDto(
    @Json(name = "audios") val audios: List<Any> = emptyList()
)
```

The mapper must require nonblank strings for `id`, `url`, and `label`; accept only `http`/`https` URLs; accept omitted/null `language`; require a present `headers` value to be a string-to-string map; percent-encode addon and raw IDs independently with `URLEncoder.encode(value, UTF_8).replace("+", "%20")`; and call `distinctBy(ExternalAudioTrack::id)` after mapping valid entries.

- [ ] **Step 4: Run mapper tests and verify GREEN**

Run the Task 3 focused mapper command. Expected: all mapper tests pass.

- [ ] **Step 5: Add manifest boundary characterization without production mapper changes**

Create one `AddonManifestDto` containing `resources = listOf("audio", "stream", "subtitles")`, map it with `toDomain`, and assert the literal resource name list remains all three names. Add a second manifest without `audio` and assert no audio resource is created. These tests characterize the existing unknown-resource behavior; they are not expected to require a production change.

```kotlin
assertEquals(
    listOf("audio", "stream", "subtitles"),
    manifest.toDomain("https://addon.example").resources.map(AddonResource::name)
)
```

- [ ] **Step 6: Run both mapper test classes**

```powershell
.\gradlew.bat :app:testFullDebugUnitTest --tests "com.nuvio.tv.data.mapper.ExternalAudioMapperTest" --tests "com.nuvio.tv.data.mapper.AddonMapperAudioResourceTest"
```

Expected: both classes pass and `AddonMapper.kt` remains unchanged.

- [ ] **Step 7: Commit response mapping**

```powershell
git add app/src/main/java/com/nuvio/tv/data/remote/dto/ExternalAudioResponseDto.kt app/src/main/java/com/nuvio/tv/data/mapper/ExternalAudioMapper.kt app/src/test/java/com/nuvio/tv/data/mapper/ExternalAudioMapperTest.kt app/src/test/java/com/nuvio/tv/data/mapper/AddonMapperAudioResourceTest.kt
git commit -m "feat(addons): map external audio addon responses"
```

---

### Task 4: Query Enabled Audio Addons Concurrently Without Blocking Playback

**Files:**
- Create: `app/src/test/java/com/nuvio/tv/data/repository/ExternalAudioRepositoryImplTest.kt`
- Create: `app/src/main/java/com/nuvio/tv/domain/repository/ExternalAudioRepository.kt`
- Create: `app/src/main/java/com/nuvio/tv/data/repository/ExternalAudioRepositoryImpl.kt`
- Modify: `app/src/main/java/com/nuvio/tv/data/remote/api/AddonApi.kt`
- Modify: `app/src/main/java/com/nuvio/tv/core/di/RepositoryModule.kt`

**Interfaces:**
- Produces:

```kotlin
interface ExternalAudioRepository {
    suspend fun getExternalAudioTracks(
        type: String,
        videoId: String,
        onTracksEmitted: ((List<ExternalAudioTrack>) -> Unit)? = null
    ): List<ExternalAudioTrack>
}
```

- Produces: `AddonApi.getExternalAudios(@Url audioUrl: String): Response<ExternalAudioResponseDto>`.
- Consumes: `ExternalAudioResponseDto.toExternalAudioTracks(addon.id)`.

- [ ] **Step 1: Write failing discovery and endpoint tests**

Use `flowOf(addons)` for a mocked `AddonRepository`, a relaxed `Context` whose error strings are literal, and MockK coroutine responses. Cover:

- an enabled addon advertising `audio` is queried;
- an addon without `audio` is never queried;
- disabled addons are skipped;
- type and id-prefix constraints are respected with `tv` canonicalized to `series`;
- `https://addon.example/config?token=addon-token` produces `https://addon.example/config/audio/series/tt1234567%3A1%3A3.json?token=addon-token`;
- the API receives no stream URL or playback header argument.

Capture the API URL and assert it against the hand-derived literal above.

- [ ] **Step 2: Write failing concurrency and isolation tests**

Use two addons with `CompletableDeferred<Unit>` gates. Start `getExternalAudioTracks` with `async`, run the scheduler until both API calls have entered, then complete the gates. Assert both calls started before either was released. Also cover:

- addon A throws while addon B succeeds → B’s track is returned;
- every addon throws → an empty list is returned;
- B completes before A → the final list is still ordered A then B;
- progressive callback after B alone contains B, while the final callback/result is ordered A then B;
- the same raw ID from A and B remains two effective IDs.

The tests assert returned real tracks and emitted snapshots, not MockK call counts except where “must not query” is itself the boundary contract.

- [ ] **Step 3: Run repository tests and verify RED**

```powershell
.\gradlew.bat :app:testFullDebugUnitTest --tests "com.nuvio.tv.data.repository.ExternalAudioRepositoryImplTest"
```

Expected: compilation fails because the repository contract/API method do not exist.

- [ ] **Step 4: Implement the repository minimally**

Implementation requirements:

```kotlin
class ExternalAudioRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: AddonApi,
    private val addonRepository: AddonRepository
) : ExternalAudioRepository {
    override suspend fun getExternalAudioTracks(
        type: String,
        videoId: String,
        onTracksEmitted: ((List<ExternalAudioTrack>) -> Unit)?
    ): List<ExternalAudioTrack> = withContext(Dispatchers.IO) {
        val requestType = if (type.equals("tv", true)) "series" else type.lowercase()
        val addons = addonRepository.getInstalledAddons().first().enabledAddons()
            .filter { it.supportsAudioResource(requestType, videoId) }
        val results = arrayOfNulls<List<ExternalAudioTrack>>(addons.size)
        val lock = Any()

        supervisorScope {
            addons.mapIndexed { index, addon ->
                async {
                    val tracks = withTimeoutOrNull(20_000L) {
                        fetchAddonTracks(addon, requestType, videoId)
                    }.orEmpty()
                    val snapshot = synchronized(lock) {
                        results[index] = tracks
                        results.filterNotNull().flatten()
                    }
                    if (tracks.isNotEmpty() && onTracksEmitted != null) {
                        withContext(Dispatchers.Main.immediate) { onTracksEmitted(snapshot) }
                    }
                }
            }.awaitAll()
        }
        results.filterNotNull().flatten()
    }
}
```

Catch per-addon exceptions except `CancellationException`, use `safeApiCall` for Retrofit responses, preserve addon base queries, encode only path segments, and log only addon ID/type/video ID/count or safe host—not full URLs or response headers.

- [ ] **Step 5: Bind the repository and run tests GREEN**

Add the Hilt binding:

```kotlin
@Binds
@Singleton
abstract fun bindExternalAudioRepository(
    impl: ExternalAudioRepositoryImpl
): ExternalAudioRepository
```

Run the Task 4 repository command plus both Task 3 mapper classes. Expected: all pass.

- [ ] **Step 6: Commit the repository bridge**

```powershell
git add app/src/main/java/com/nuvio/tv/domain/repository/ExternalAudioRepository.kt app/src/main/java/com/nuvio/tv/data/repository/ExternalAudioRepositoryImpl.kt app/src/main/java/com/nuvio/tv/data/remote/api/AddonApi.kt app/src/main/java/com/nuvio/tv/core/di/RepositoryModule.kt app/src/test/java/com/nuvio/tv/data/repository/ExternalAudioRepositoryImplTest.kt
git commit -m "feat(addons): query external audio resources in background"
```

---

### Task 5: Build an Audio-Only Late-Arrival Session Guard

**Files:**
- Create: `app/src/test/java/com/nuvio/tv/ui/screens/player/ExternalAudioAddonSessionTest.kt`
- Create: `app/src/main/java/com/nuvio/tv/ui/screens/player/ExternalAudioAddonSession.kt`

**Interfaces:**
- Produces: `ExternalAudioContentIdentity(type: String, videoId: String)`.
- Produces: opaque `ExternalAudioAddonSession.Token`.
- Produces: `start`, `accept`, `openPlaybackGate`, and `invalidate` synchronized operations.

- [ ] **Step 1: Write failing session tests**

Test the real session state with literal tracks:

```kotlin
@Test
fun `audio arriving before first playable gate is held then flushed`() {
    val session = ExternalAudioAddonSession()
    val identity = ExternalAudioContentIdentity("movie", "tt15239678")
    val token = session.start(identity)

    assertNull(session.accept(token, identity, listOf(track("late"))))
    assertEquals(listOf("late"), session.openPlaybackGate(identity)!!.map(ExternalAudioTrack::id))
}

@Test
fun `stale content and released sessions ignore late audio`() {
    val session = ExternalAudioAddonSession()
    val oldIdentity = ExternalAudioContentIdentity("series", "tt1234567:1:2")
    val oldToken = session.start(oldIdentity)
    session.start(ExternalAudioContentIdentity("series", "tt1234567:1:3"))

    assertNull(session.accept(oldToken, oldIdentity, listOf(track("stale"))))
    session.invalidate()
    assertNull(session.openPlaybackGate(ExternalAudioContentIdentity("series", "tt1234567:1:3")))
}
```

Add tests for audio accepted immediately after the gate, duplicate cumulative emission producing no second changed snapshot, and a token invalidated by release.

- [ ] **Step 2: Run the session test and verify RED**

```powershell
.\gradlew.bat :app:testFullDebugUnitTest --tests "com.nuvio.tv.ui.screens.player.ExternalAudioAddonSessionTest"
```

Expected: compilation fails because the session type does not exist.

- [ ] **Step 3: Implement the synchronized session state**

The minimal implementation stores generation, active identity, gate state, last accepted list, last delivered list, and pending list. `accept` returns `null` for stale/duplicate/pre-gate input and returns the changed list only when the gate is open. `openPlaybackGate` returns the pending list once. `invalidate` increments generation and clears identity/pending state.

```kotlin
internal data class ExternalAudioContentIdentity(val type: String, val videoId: String)

internal class ExternalAudioAddonSession {
    internal data class Token(val generation: Long, val identity: ExternalAudioContentIdentity)

    private var generation = 0L
    private var activeIdentity: ExternalAudioContentIdentity? = null
    private var gateOpen = false
    private var pending = emptyList<ExternalAudioTrack>()
    private var delivered = emptyList<ExternalAudioTrack>()

    @Synchronized
    fun start(identity: ExternalAudioContentIdentity): Token {
        generation += 1
        activeIdentity = identity
        gateOpen = false
        pending = emptyList()
        delivered = emptyList()
        return Token(generation, identity)
    }
}
```

Complete `accept`, `openPlaybackGate`, and `invalidate` only to satisfy the tests; compare full track lists so an unchanged cumulative callback cannot request a rebuild.

- [ ] **Step 4: Run the session test and verify GREEN**

Run the Task 5 focused command. Expected: all session guard tests pass.

- [ ] **Step 5: Commit the session primitive**

```powershell
git add app/src/main/java/com/nuvio/tv/ui/screens/player/ExternalAudioAddonSession.kt app/src/test/java/com/nuvio/tv/ui/screens/player/ExternalAudioAddonSessionTest.kt
git commit -m "feat(player): guard late external audio arrivals"
```

---

### Task 6: Integrate Background Audio Queries and Serialized Runtime Recomposition

**Files:**
- Modify: `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerViewModel.kt`
- Modify: `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerRuntimeController.kt`
- Modify: `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerRuntimeControllerExternalAudio.kt`
- Modify: `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerRuntimeControllerInitialization.kt`
- Modify: `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerRuntimeControllerLifecycle.kt`
- Modify: `app/src/test/java/com/nuvio/tv/ui/screens/player/ExternalAudioAddonSessionTest.kt`
- Verify unchanged: `app/src/test/java/com/nuvio/tv/ui/screens/player/PendingAudioSelectionMatcherTest.kt`

**Interfaces:**
- Consumes: `ExternalAudioRepository.getExternalAudioTracks` and `ExternalAudioAddonSession`.
- Produces: `prepareExternalAudioAddonSession`, `startExternalAudioAddonQuery`, `markExternalAudioPlaybackReady`, and one serialized `recomposeExternalAudioSources` path.
- Preserves: existing `captureCurrentAudioSelectionForSubtitleRefresh` / `maybeRestorePendingAudioSelectionAfterSubtitleRefresh` stable-ID behavior.

- [ ] **Step 1: Extend session tests with recomposition-list behavior before controller wiring**

Add pure helper assertions for merging route-provided and addon-provided tracks, filtering failed IDs, and not reporting a changed list for a duplicate cumulative emission. Add an assertion that the route list wins on an ID collision and addon order remains stable. This test fails until `mergeExternalAudioTracks(base, addon, failedIds)` is added beside the session type.

```kotlin
assertEquals(
    listOf("route", "addon-a", "addon-b"),
    mergeExternalAudioTracks(
        baseTracks = listOf(track("route")),
        addonTracks = listOf(track("addon-a"), track("addon-b")),
        failedTrackIds = setOf("failed")
    ).map(ExternalAudioTrack::id)
)
```

- [ ] **Step 2: Run the session test and verify RED, then add the minimal merge helper**

Run the Task 5 command. Expected: compilation fails for the missing helper. Implement ordered concatenation, `distinctBy(id)`, and failed-ID filtering; re-run until GREEN.

- [ ] **Step 3: Inject and own audio-only lifecycle state**

Add `ExternalAudioRepository` to `PlayerViewModel` and `PlayerRuntimeController`. Add only these controller fields:

```kotlin
internal val externalAudioAddonSession = ExternalAudioAddonSession()
internal var externalAudioAddonToken: ExternalAudioAddonSession.Token? = null
internal var externalAudioAddonJob: Job? = null
internal val externalAudioRecompositionMutex = Mutex()
internal val navigationExternalAudioTracks = navigationArgs.externalAudioTracks
internal val navigationExternalAudioIdentity = navigationArgs.videoId
    ?.takeIf(String::isNotBlank)
    ?.let { ExternalAudioContentIdentity(canonicalExternalAudioType(navigationArgs.contentType), it) }
```

`prepareExternalAudioAddonSession` canonicalizes `tv` to `series`, requires a nonblank `currentVideoId`, clears failures for the new content identity, starts a token, and retains navigation tracks only when the current identity matches the initial route identity. It does not start network work.

- [ ] **Step 4: Start the query only after the primary Exo source is prepared**

In the Exo branch of `PlayerRuntimeControllerInitialization.kt`:

1. call `prepareExternalAudioAddonSession()` before the initial source is created;
2. keep initial `setMediaSource`/`prepare()` unchanged;
3. after listeners are installed, call `startExternalAudioAddonQuery()` without awaiting it;
4. call `markExternalAudioPlaybackReady()` from the existing real first-frame callback and the existing tunneled synthetic-first-frame branch.

Do not add the audio query to the MPV branch. Do not edit the adjacent subtitle fetch condition or any subtitle callback.

- [ ] **Step 5: Implement guarded progressive application**

`startExternalAudioAddonQuery` launches one controller-scope job and passes only token identity type/video ID to the repository. Each emission calls `session.accept(token, currentIdentity, tracks)`. For a non-null changed output, merge `navigationExternalAudioTracks` only when `currentIdentity == navigationExternalAudioIdentity`, filter `failedExternalAudioTrackIds`, assign the result to `currentExternalAudioTracks`, and schedule recomposition. Stale, duplicate, or pre-gate output does nothing. `markExternalAudioPlaybackReady` flushes a pending list through the same merge-and-recompose path.

No stream URL, `currentHeaders`, video hash, filename, debrid metadata, or addon authorization data is passed to the repository.

- [ ] **Step 6: Unify late arrival and terminal fallback under one mutex**

Refactor `handleExternalAudioLoadError` to mark the failed ID once and schedule the same suspending recomposition used by late arrivals. Inside `externalAudioRecompositionMutex.withLock`:

```kotlin
val player = _exoPlayer ?: return@withLock
pendingAudioSelectionAfterSubtitleRefresh = captureCurrentAudioSelectionForSubtitleRefresh(player)
val positionMs = player.currentPosition.coerceAtLeast(0L)
val playWhenReady = player.playWhenReady
val subtitleConfigurations = player.currentMediaItem
    ?.localConfiguration
    ?.subtitleConfigurations
    .orEmpty()
val mediaSource = mediaSourceFactory.createMediaSource(
    context = context,
    url = currentStreamUrl,
    headers = currentHeaders,
    subtitleConfigurations = subtitleConfigurations,
    filename = currentFilename,
    responseHeaders = currentStreamResponseHeaders,
    mimeTypeOverride = currentStreamMimeType,
    audioDelayUsProvider = audioDelayUs::get,
    mediaMetadata = buildMediaSessionMetadata(),
    externalAudioTracks = activeExternalAudioTracks(),
    onExternalAudioLoadError = nextExternalAudioLoadErrorHandler()
)
player.setMediaSource(mediaSource, positionMs)
player.prepare()
player.playWhenReady = playWhenReady
```

Keep the same ExoPlayer instance so track-selector text parameters, subtitle OFF state, and sidecar subtitle state remain owned by the unchanged subtitle system. Do not auto-select any newly added external audio; the captured prior audio selection is restored by the existing track callback.

- [ ] **Step 7: Invalidate audio-only work on release**

At the beginning of `releasePlayer(flushPlaybackState)` cancel and null `externalAudioAddonJob`, invalidate `externalAudioAddonSession`, clear the stored token, and retain the existing external load-error generation invalidation. Do not cancel or change subtitle jobs beyond existing release behavior.

- [ ] **Step 8: Run late-arrival and existing state regressions**

```powershell
.\gradlew.bat :app:testFullDebugUnitTest --tests "com.nuvio.tv.ui.screens.player.ExternalAudioAddonSessionTest" --tests "com.nuvio.tv.ui.screens.player.ExternalAudioFailurePolicyTest" --tests "com.nuvio.tv.ui.screens.player.PendingAudioSelectionMatcherTest" --tests "com.nuvio.tv.ui.screens.player.ExternalAudioCompositionTest" --tests "com.nuvio.tv.ui.screens.player.PlayerMediaSourceFactoryTest"
```

Expected: all selected tests pass. Confirm `git diff --name-only` contains no subtitle implementation or subtitle test file.

- [ ] **Step 9: Commit player runtime integration**

```powershell
git add app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerViewModel.kt app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerRuntimeController.kt app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerRuntimeControllerExternalAudio.kt app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerRuntimeControllerInitialization.kt app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerRuntimeControllerLifecycle.kt app/src/main/java/com/nuvio/tv/ui/screens/player/ExternalAudioAddonSession.kt app/src/test/java/com/nuvio/tv/ui/screens/player/ExternalAudioAddonSessionTest.kt
git commit -m "feat(player): add late arriving external audio tracks"
```

---

### Task 7: Update the Maintenance Guide from the Actual Implementation

**Files:**
- Modify: `docs/CUSTOM_EXTERNAL_MEDIA_GUIDE.md`

**Interfaces:**
- Documents only verified production behavior and actual command results.

- [ ] **Step 1: Inspect the final diff and commit history before writing**

```powershell
git status --short
git diff HEAD~6..HEAD --name-status
git log --oneline -12
```

Use the actual changed file list and actual SHAs. Do not claim device tests passed.

- [ ] **Step 2: Update architecture, symbols, failure semantics, and conflict map**

Replace the obsolete “first load error” wording with the correlated Media3 policy/event decision. Document that finite transient and deferred retries retain tracks, strict `errorCount > minimumRetryCount` can become retry-exhausted, terminal fallback is one-shot, and late-arrival/source-failure rebuilds share serialized state preservation.

- [ ] **Step 3: Add `Custom Audio Addon Protocol`**

Document all of:

- `audio` is a Nuvio-specific extension, not a standard Stremio resource;
- manifest JSON;
- `GET {addonBaseUrl}/audio/{type}/{videoId}.json`;
- movie example and series `tt1234567:1:3` example;
- response JSON and required/optional fields;
- percent-encoded addon ID plus raw ID → effective stable ID;
- multiple addon isolation and same-addon deduplication;
- background query, first-playable application gate, empty/error fallback;
- no automatic track selection;
- no debrid URL/token/header sharing;
- response headers apply only to the audio URL;
- subtitle implementation remains unchanged while external-audio recomposition preserves its current state/configuration.

- [ ] **Step 4: Update verification checklist and Git history honestly**

Record exact targeted-test, build, and repository-suite results. Keep every physical-device/media scenario as `NOT TESTED` unless it was actually executed. Add actual new implementation SHAs to Git history; the final documentation commit SHA is reported in the handoff because a commit cannot truthfully contain its own SHA.

- [ ] **Step 5: Commit documentation**

```powershell
git add -f docs/CUSTOM_EXTERNAL_MEDIA_GUIDE.md
git commit -m "docs: document external audio addon protocol"
```

---

### Task 8: Full Verification and Code Review

**Files:**
- Review: every file changed since `72338af2d` plus the approved design and plan.
- Modify only if a failing test or Critical/Important review finding requires a TDD fix.

**Interfaces:**
- Produces: evidence-backed final report and clean feature branch.

- [ ] **Step 1: Run all external-audio and addon bridge unit tests**

```powershell
.\gradlew.bat :app:testFullDebugUnitTest --tests "com.nuvio.tv.domain.model.ExternalAudioTrackJsonTest" --tests "com.nuvio.tv.data.mapper.ExternalAudioMapperTest" --tests "com.nuvio.tv.data.mapper.AddonMapperAudioResourceTest" --tests "com.nuvio.tv.data.repository.ExternalAudioRepositoryImplTest" --tests "com.nuvio.tv.ui.screens.player.ExternalAudioCompositionTest" --tests "com.nuvio.tv.ui.screens.player.ExternalAudioFormatMetadataTest" --tests "com.nuvio.tv.ui.screens.player.ExternalAudioFailurePolicyTest" --tests "com.nuvio.tv.ui.screens.player.ExternalAudioAddonSessionTest" --tests "com.nuvio.tv.ui.screens.player.PendingAudioSelectionMatcherTest" --tests "com.nuvio.tv.ui.screens.player.PlayerMediaSourceFactoryTest"
```

Expected: all selected tests pass.

- [ ] **Step 2: Run affected existing addon tests**

Run existing mapper/repository tests that exercise manifest resource preservation and dynamic addon endpoint behavior. Start with:

```powershell
.\gradlew.bat :app:testFullDebugUnitTest --tests "com.nuvio.tv.data.repository.MetaRepositoryCandidateTypeTest" --tests "com.nuvio.tv.data.repository.MetaRepositoryPreferredAddonTypeTest" --tests "com.nuvio.tv.data.repository.MetaRepositoryAddonCacheTest"
```

Expected: compare any failures with the pre-existing baseline before attributing them to this feature.

- [ ] **Step 3: Build the full debug APK**

```powershell
.\gradlew.bat :app:assembleFullDebug
```

If the repository’s existing signing configuration rejects a missing `nuviotv.jks`, create a throwaway keystore under the OS temp directory, set `NUVIO_RELEASE_STORE_FILE`, `NUVIO_RELEASE_KEY_ALIAS`, `NUVIO_RELEASE_KEY_PASSWORD`, and `NUVIO_RELEASE_STORE_PASSWORD` only for this command, and rerun. Never add a keystore to the repository.

- [ ] **Step 4: Run the repository-wide unit suite when feasible**

```powershell
.\gradlew.bat :app:testFullDebugUnitTest
```

Record the total and exact failing classes. Re-run failures in isolation and compare them with the documented baseline; do not label unchanged baseline failures as feature regressions.

- [ ] **Step 5: Perform final scope and security checks**

```powershell
git diff 72338af2d..HEAD --check
git diff 72338af2d..HEAD --name-only
rg -n "currentStreamUrl|currentHeaders|Authorization|debrid" app/src/main/java/com/nuvio/tv/data/repository/ExternalAudioRepositoryImpl.kt app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerRuntimeControllerExternalAudio.kt
git status --short --branch
```

Confirm no subtitle pipeline/test file changed, no production localhost/LAN address exists, no full audio/signed URL is logged, and no Media3 internal ID prefix is parsed.

- [ ] **Step 6: Request code review and fix every Critical/Important finding with TDD**

Use `superpowers:requesting-code-review`. Review against the approved spec, Media3 bytecode findings, race/release behavior, failure isolation, security, and subtitle non-modification constraint. For each real Critical/Important defect: add a failing regression test, verify RED, implement the minimum fix, verify GREEN, and create a focused commit. Repeat review until no Critical/Important finding remains.

- [ ] **Step 7: Produce the final report**

Report changed/added files, request flow, manifest/endpoint/response, effective ID encoding, Media3 transient/terminal behavior, subtitle compatibility and explicit non-modification, targeted tests, build, repository-wide baseline distinction, `NOT TESTED` device scenarios, every new SHA, updated guide path, and remaining known risks. Include a concise `git diff --stat`/commit summary suitable for forwarding to the user’s friend.
