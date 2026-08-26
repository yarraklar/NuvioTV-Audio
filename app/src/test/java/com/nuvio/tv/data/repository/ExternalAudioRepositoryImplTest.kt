package com.nuvio.tv.data.repository

import android.content.Context
import com.nuvio.tv.data.remote.api.AddonApi
import com.nuvio.tv.data.remote.dto.ExternalAudioResponseDto
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.AddonResource
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.ExternalAudioTrack
import com.nuvio.tv.domain.repository.AddonRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class ExternalAudioRepositoryImplTest {

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `enabled audio addon is queried with encoded canonical endpoint and preserved query`() = runTest {
        val api = audioApi(audioResponse("track-a", "Audio A"))
        val repository = repository(
            api,
            addon(
                id = "addon.a",
                baseUrl = "https://addon.example/config?token=addon-token",
                resources = listOf(audioResource(types = listOf("series"), prefixes = listOf("tt")))
            )
        )

        val tracks = repository.getExternalAudioTracks("tv", "tt1234567:1:3")

        assertEquals(listOf("addon.a::track-a"), tracks.map(ExternalAudioTrack::id))
        val url = slot<String>()
        coVerify(exactly = 1) { api.getExternalAudios(capture(url)) }
        assertEquals(
            "https://addon.example/config/audio/series/tt1234567%3A1%3A3.json?token=addon-token",
            url.captured
        )
    }

    @Test
    fun `null stream context keeps legacy endpoint unchanged`() = runTest {
        val api = audioApi(audioResponse("track-a", "Audio A"))
        val repository = repository(api, addon())

        repository.getExternalAudioTracks(
            "movie",
            "tt15239678",
            streamContext = null
        )

        val url = slot<String>()
        coVerify(exactly = 1) { api.getExternalAudios(capture(url)) }
        assertEquals(
            "https://addon.example/audio/movie/tt15239678.json",
            url.captured
        )
    }

    @Test
    fun `stream context appends encoded url filename size and hash`() = runTest {
        val api = audioApi(audioResponse("track-a", "Audio A"))
        val repository = repository(api, addon())

        repository.getExternalAudioTracks(
            type = "movie",
            videoId = "tt15239678",
            streamContext = ExternalAudioStreamContext(
                streamUrl = "https://debrid.example/dl/file.mkv?X-Amz-Signature=a b/c&sig=%20x",
                filename = "Obsession.2026.1080p.WEB-DL.mkv",
                videoSizeBytes = 5583457485L,
                videoHash = "abc123"
            )
        )

        val url = slot<String>()
        coVerify(exactly = 1) { api.getExternalAudios(capture(url)) }
        val captured = url.captured
        assertTrue(captured.startsWith("https://addon.example/audio/movie/tt15239678.json?"))
        assertTrue(captured.contains("streamUrl=https%3A%2F%2Fdebrid.example%2Fdl%2Ffile.mkv%3FX-Amz-Signature%3Da%20b%2Fc%26sig%3D%2520x"))
        assertTrue(captured.contains("filename=Obsession.2026.1080p.WEB-DL.mkv"))
        assertTrue(captured.contains("videoSize=5583457485"))
        assertTrue(captured.contains("videoHash=abc123"))
    }

    @Test
    fun `stream context preserves addon base query before appended params`() = runTest {
        val api = audioApi(audioResponse("track-a", "Audio A"))
        val repository = repository(
            api,
            addon(baseUrl = "https://addon.example/config?token=addon-token")
        )

        repository.getExternalAudioTracks(
            type = "movie",
            videoId = "tt15239678",
            streamContext = ExternalAudioStreamContext(streamUrl = "https://debrid.example/f.mkv")
        )

        val url = slot<String>()
        coVerify(exactly = 1) { api.getExternalAudios(capture(url)) }
        val captured = url.captured
        assertTrue(captured.startsWith("https://addon.example/config/audio/movie/tt15239678.json?token=addon-token&"))
        assertTrue(captured.contains("streamUrl="))
    }

    @Test
    fun `stream context normalizes degenerate base queries without double question mark`() = runTest {
        val api = audioApi(audioResponse("track-a", "Audio A"))

        // Case 1: flag-style query with no '=' (e.g. ".../config?debug")
        val repositoryFlagQuery = repository(api, addon(baseUrl = "https://addon.example/config?debug"))
        repositoryFlagQuery.getExternalAudioTracks(
            type = "movie",
            videoId = "tt15239678",
            streamContext = ExternalAudioStreamContext(streamUrl = "https://debrid.example/f.mkv")
        )

        // Case 2: trailing bare '?' in the addon base URL
        val repositoryBareQuestion = repository(api, addon(baseUrl = "https://addon.example/config?"))
        repositoryBareQuestion.getExternalAudioTracks(
            type = "series",
            videoId = "tt15239678:1:1",
            streamContext = ExternalAudioStreamContext(streamUrl = "https://debrid.example/f.mkv")
        )

        val urls = mutableListOf<String>()
        coVerify(exactly = 2) { api.getExternalAudios(capture(urls)) }
        assertTrue(urls[0].contains("/audio/movie/tt15239678.json?debug&streamUrl=https%3A%2F%2Fdebrid.example%2Ff.mkv"))
        assertFalse(urls[0].contains("??"))
        assertTrue(urls[1].contains("/audio/series/tt15239678%3A1%3A1.json?streamUrl=https%3A%2F%2Fdebrid.example%2Ff.mkv"))
        assertFalse(urls[1].contains("??"))
    }

    @Test
    fun `stream context encodes non-ascii filenames as utf-8 percent escapes`() = runTest {
        val api = audioApi(audioResponse("track-a", "Audio A"))
        val repository = repository(api, addon())

        repository.getExternalAudioTracks(
            type = "movie",
            videoId = "tt15239678",
            streamContext = ExternalAudioStreamContext(
                filename = "Film Adı 2026 (1080p).mkv"
            )
        )

        val url = slot<String>()
        coVerify(exactly = 1) { api.getExternalAudios(capture(url)) }
        val captured = url.captured
        assertTrue(captured.contains("filename=Film%20Ad%C4%B1%202026%20%281080p%29.mkv"))
    }

    @Test
    fun `stream context skips blank optional fields`() = runTest {
        val api = audioApi(audioResponse("track-a", "Audio A"))
        val repository = repository(api, addon())

        repository.getExternalAudioTracks(
            type = "movie",
            videoId = "tt15239678",
            streamContext = ExternalAudioStreamContext(
                streamUrl = "https://debrid.example/f.mkv",
                filename = "   ",
                videoSizeBytes = null,
                videoHash = ""
            )
        )

        val url = slot<String>()
        coVerify(exactly = 1) { api.getExternalAudios(capture(url)) }
        val captured = url.captured
        assertTrue(captured.contains("streamUrl="))
        assertFalse(captured.contains("filename="))
        assertFalse(captured.contains("videoSize="))
        assertFalse(captured.contains("videoHash="))
    }

    @Test
    fun `stream context without any populated field adds no params`() = runTest {
        val api = audioApi(audioResponse("track-a", "Audio A"))
        val repository = repository(api, addon())

        repository.getExternalAudioTracks(
            type = "movie",
            videoId = "tt15239678",
            streamContext = ExternalAudioStreamContext()
        )

        val url = slot<String>()
        coVerify(exactly = 1) { api.getExternalAudios(capture(url)) }
        assertEquals(
            "https://addon.example/audio/movie/tt15239678.json",
            url.captured
        )
    }

    @Test
    fun `addon without audio resource is never queried`() = runTest {
        val api = audioApi(audioResponse("track-a", "Audio A"))
        val repository = repository(
            api,
            addon(resources = listOf(AddonResource("subtitles", listOf("series"), listOf("tt"))))
        )

        assertEquals(emptyList<ExternalAudioTrack>(), repository.getExternalAudioTracks("tv", "tt123:1:1"))
        coVerify(exactly = 0) { api.getExternalAudios(any()) }
    }

    @Test
    fun `disabled audio addon is never queried`() = runTest {
        val api = audioApi(audioResponse("track-a", "Audio A"))
        val repository = repository(api, addon(enabled = false))

        assertEquals(emptyList<ExternalAudioTrack>(), repository.getExternalAudioTracks("series", "tt123:1:1"))
        coVerify(exactly = 0) { api.getExternalAudios(any()) }
    }

    @Test
    fun `initial empty installed addon seed is skipped while manifests load`() = runTest {
        val api = audioApi(audioResponse("track-a", "Audio A"))
        val repository = repository(
            api,
            flowOf(
                emptyList(),
                listOf(addon(id = "addon.a"))
            )
        )

        assertEquals(
            listOf("addon.a::track-a"),
            repository.getExternalAudioTracks("movie", "tt123").map(ExternalAudioTrack::id)
        )
    }

    @Test
    fun `cancellation while awaiting installed addons is propagated`() = runTest {
        val api = audioApi(audioResponse("track-a", "Audio A"))
        val repository = repository(
            api,
            flow {
                awaitCancellation()
            }
        )
        val request = async {
            repository.getExternalAudioTracks("movie", "tt123")
        }
        runCurrent()

        request.cancel()

        try {
            request.await()
            fail("CancellationException expected")
        } catch (_: CancellationException) {
            // Parent cancellation must leave the repository boundary unchanged.
        }
    }

    @Test
    fun `audio discovery respects canonical type and resource then top level id prefixes`() = runTest {
        val api = audioApi(audioResponse("track-a", "Audio A"))
        val matchingResourcePrefix = addon(
            id = "resource-prefix",
            resources = listOf(audioResource(types = listOf("series"), prefixes = listOf("tt"))),
            idPrefixes = listOf("kitsu:")
        )
        val matchingTopLevelPrefix = addon(
            id = "top-level-prefix",
            resources = listOf(audioResource(types = listOf("series"), prefixes = null)),
            idPrefixes = listOf("tt")
        )
        val wrongType = addon(
            id = "wrong-type",
            resources = listOf(audioResource(types = listOf("movie"), prefixes = listOf("tt")))
        )
        val wrongPrefix = addon(
            id = "wrong-prefix",
            resources = listOf(audioResource(types = listOf("series"), prefixes = listOf("kitsu:")))
        )
        val repository = repository(
            api,
            matchingResourcePrefix,
            matchingTopLevelPrefix,
            wrongType,
            wrongPrefix
        )

        val tracks = repository.getExternalAudioTracks("TV", "tt123:1:1")

        assertEquals(
            listOf("resource-prefix::track-a", "top-level-prefix::track-a"),
            tracks.map(ExternalAudioTrack::id)
        )
        coVerify(exactly = 2) { api.getExternalAudios(any()) }
    }

    @Test
    fun `matching addons enter retrofit concurrently before either response is released`() = runTest {
        val enteredA = CompletableDeferred<Unit>()
        val enteredB = CompletableDeferred<Unit>()
        val releaseA = CompletableDeferred<Unit>()
        val releaseB = CompletableDeferred<Unit>()
        val api = mockk<AddonApi>()
        coEvery { api.getExternalAudios(match { "addon-a.example" in it }) } coAnswers {
            enteredA.complete(Unit)
            releaseA.await()
            Response.success(audioResponse("track-a", "Audio A"))
        }
        coEvery { api.getExternalAudios(match { "addon-b.example" in it }) } coAnswers {
            enteredB.complete(Unit)
            releaseB.await()
            Response.success(audioResponse("track-b", "Audio B"))
        }
        val repository = repository(
            api,
            addon(id = "addon.a", baseUrl = "https://addon-a.example"),
            addon(id = "addon.b", baseUrl = "https://addon-b.example")
        )

        val result = async { repository.getExternalAudioTracks("series", "tt123:1:1") }
        runCurrent()
        awaitAll(enteredA, enteredB)
        assertEquals(false, result.isCompleted)

        releaseA.complete(Unit)
        releaseB.complete(Unit)
        assertEquals(
            listOf("addon.a::track-a", "addon.b::track-b"),
            result.await().map(ExternalAudioTrack::id)
        )
    }

    @Test
    fun `one addon failure preserves successful addon tracks`() = runTest {
        val api = mockk<AddonApi>()
        coEvery { api.getExternalAudios(match { "addon-a.example" in it }) } throws IllegalStateException("boom")
        coEvery { api.getExternalAudios(match { "addon-b.example" in it }) } returns
            Response.success(audioResponse("track-b", "Audio B"))
        val repository = repository(
            api,
            addon(id = "addon.a", baseUrl = "https://addon-a.example"),
            addon(id = "addon.b", baseUrl = "https://addon-b.example")
        )

        assertEquals(
            listOf("addon.b::track-b"),
            repository.getExternalAudioTracks("series", "tt123:1:1").map(ExternalAudioTrack::id)
        )
    }

    @Test
    fun `all addon failures return an empty list`() = runTest {
        val api = mockk<AddonApi>()
        coEvery { api.getExternalAudios(any()) } throws IllegalStateException("boom")
        val repository = repository(api, addon(id = "addon.a"), addon(id = "addon.b"))

        assertEquals(emptyList<ExternalAudioTrack>(), repository.getExternalAudioTracks("movie", "tt123"))
    }

    @Test
    fun `final tracks keep installed addon order when second addon completes first`() = runTest {
        val releaseA = CompletableDeferred<Unit>()
        val completedB = CompletableDeferred<Unit>()
        val api = mockk<AddonApi>()
        coEvery { api.getExternalAudios(match { "addon-a.example" in it }) } coAnswers {
            releaseA.await()
            Response.success(audioResponse("track-a", "Audio A"))
        }
        coEvery { api.getExternalAudios(match { "addon-b.example" in it }) } coAnswers {
            completedB.complete(Unit)
            Response.success(audioResponse("track-b", "Audio B"))
        }
        val repository = repository(
            api,
            addon(id = "addon.a", baseUrl = "https://addon-a.example"),
            addon(id = "addon.b", baseUrl = "https://addon-b.example")
        )

        val result = async { repository.getExternalAudioTracks("series", "tt123:1:1") }
        runCurrent()
        completedB.await()
        releaseA.complete(Unit)

        assertEquals(
            listOf("addon.a::track-a", "addon.b::track-b"),
            result.await().map(ExternalAudioTrack::id)
        )
    }

    @Test
    fun `progressive callback emits completed second addon then ordered final snapshot`() = runTest {
        val enteredA = CompletableDeferred<Unit>()
        val releaseA = CompletableDeferred<Unit>()
        val emittedB = CompletableDeferred<Unit>()
        val api = mockk<AddonApi>()
        coEvery { api.getExternalAudios(match { "addon-a.example" in it }) } coAnswers {
            enteredA.complete(Unit)
            releaseA.await()
            Response.success(audioResponse("track-a", "Audio A"))
        }
        coEvery { api.getExternalAudios(match { "addon-b.example" in it }) } returns
            Response.success(audioResponse("track-b", "Audio B"))
        val repository = repository(
            api,
            addon(id = "addon.a", baseUrl = "https://addon-a.example"),
            addon(id = "addon.b", baseUrl = "https://addon-b.example")
        )
        val emissions = mutableListOf<List<String>>()

        val result = async {
            repository.getExternalAudioTracks("series", "tt123:1:1", onTracksEmitted = { tracks ->
                emissions += tracks.map(ExternalAudioTrack::id)
                if (tracks.map(ExternalAudioTrack::id) == listOf("addon.b::track-b")) {
                    emittedB.complete(Unit)
                }
            })
        }
        runCurrent()
        awaitAll(enteredA, emittedB)
        assertEquals(listOf(listOf("addon.b::track-b")), emissions)
        releaseA.complete(Unit)

        assertEquals(
            listOf("addon.a::track-a", "addon.b::track-b"),
            result.await().map(ExternalAudioTrack::id)
        )
        assertEquals(
            listOf(
                listOf("addon.b::track-b"),
                listOf("addon.a::track-a", "addon.b::track-b")
            ),
            emissions
        )
    }

    @Test
    fun `progressive callback delivery is serialized so cumulative snapshots cannot regress`() = runTest {
        Dispatchers.setMain(Dispatchers.IO)
        val api = audioApi(audioResponse("shared", "Shared"))
        val repository = repository(
            api,
            addon(id = "addon.a", baseUrl = "https://addon-a.example"),
            addon(id = "addon.b", baseUrl = "https://addon-b.example")
        )
        val callbackOrdinal = AtomicInteger(0)
        val firstCallbackEntered = CountDownLatch(1)
        val releaseFirstCallback = CountDownLatch(1)
        val secondCallbackEntered = CountDownLatch(1)
        val emittedSizes = Collections.synchronizedList(mutableListOf<Int>())

        val result = async {
            repository.getExternalAudioTracks("movie", "tt123", onTracksEmitted = { tracks ->
                if (callbackOrdinal.incrementAndGet() == 1) {
                    firstCallbackEntered.countDown()
                    releaseFirstCallback.await(5, TimeUnit.SECONDS)
                } else {
                    secondCallbackEntered.countDown()
                }
                emittedSizes += tracks.size
            })
        }
        runCurrent()

        assertTrue(firstCallbackEntered.await(5, TimeUnit.SECONDS))
        try {
            assertFalse(secondCallbackEntered.await(300, TimeUnit.MILLISECONDS))
        } finally {
            releaseFirstCallback.countDown()
        }

        assertEquals(2, result.await().size)
        assertEquals(listOf(1, 2), emittedSizes)
    }

    @Test
    fun `same raw id from different addons remains distinct`() = runTest {
        val api = audioApi(audioResponse("shared", "Shared"))
        val repository = repository(api, addon(id = "addon.a"), addon(id = "addon.b"))

        assertEquals(
            listOf("addon.a::shared", "addon.b::shared"),
            repository.getExternalAudioTracks("movie", "tt123").map(ExternalAudioTrack::id)
        )
    }

    private fun repository(api: AddonApi, vararg addons: Addon): ExternalAudioRepositoryImpl {
        return repository(api, flowOf(addons.toList()))
    }

    private fun repository(
        api: AddonApi,
        installedAddons: Flow<List<Addon>>
    ): ExternalAudioRepositoryImpl {
        val context = mockk<Context>(relaxed = true) {
            every { getString(any()) } returns "Network error"
        }
        val addonRepository = mockk<AddonRepository>(relaxed = true) {
            every { getInstalledAddons() } returns installedAddons
        }
        return ExternalAudioRepositoryImpl(context, addonRepository, api)
    }

    private fun audioApi(response: ExternalAudioResponseDto): AddonApi = mockk<AddonApi>().also { api ->
        coEvery { api.getExternalAudios(any()) } returns Response.success(response)
    }

    private fun addon(
        id: String = "addon.audio",
        baseUrl: String = "https://addon.example",
        resources: List<AddonResource> = listOf(audioResource()),
        idPrefixes: List<String> = emptyList(),
        enabled: Boolean = true
    ) = Addon(
        id = id,
        name = id,
        version = "1.0.0",
        description = null,
        logo = null,
        baseUrl = baseUrl,
        catalogs = emptyList(),
        types = listOf(ContentType.MOVIE, ContentType.SERIES),
        rawTypes = listOf("movie", "series"),
        resources = resources,
        idPrefixes = idPrefixes,
        enabled = enabled
    )

    private fun audioResource(
        types: List<String> = emptyList(),
        prefixes: List<String>? = null
    ) = AddonResource(name = "audio", types = types, idPrefixes = prefixes)

    private fun audioResponse(id: String, label: String) = ExternalAudioResponseDto(
        audios = listOf(
            mapOf(
                "id" to id,
                "url" to "https://audio.example/$id.m4a",
                "label" to label
            )
        )
    )
}
