// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.data.fubo

import com.squareup.moshi.Moshi
import it.allard.etincelle.core.domain.DetailKind
import it.allard.etincelle.core.model.AppError
import it.allard.etincelle.core.model.DrmSpec
import it.allard.etincelle.core.model.EpisodeButton
import it.allard.etincelle.core.model.ListsOf
import it.allard.etincelle.core.model.LoginResult
import it.allard.etincelle.core.model.PlaybackSource
import it.allard.etincelle.core.model.ProgramWindow
import it.allard.etincelle.core.model.RecordAction
import it.allard.etincelle.core.model.UpNext
import it.allard.etincelle.core.model.UserSession
import it.allard.etincelle.core.model.WATCHED_TO_END
import it.allard.etincelle.core.network.ProfilePick
import it.allard.etincelle.core.network.ProgressStore
import it.allard.etincelle.core.network.SessionManager
import it.allard.etincelle.core.network.SessionStore
import it.allard.etincelle.core.remote.RemoteProtocol
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

class FuboRepositoryTest {

    private lateinit var server: MockWebServer
    private lateinit var repo: FuboRepository
    private val session = SessionManager()
    private val store = FakeSessionStore()
    private val progress = FakeProgressStore()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val api = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .addConverterFactory(MoshiConverterFactory.create(Moshi.Builder().build()))
            .build()
            .create(FuboApi::class.java)
        repo = FuboRepository(api, session, store, progress, clock = { System.currentTimeMillis() + later })
    }

    // How far ahead of the real time the repository's clock is.
    private var later = 0L

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun `a recorded airing plays its recording`() = runTest {
        session.session = UserSession("AT", "RT", "u1", "p1")
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/papi/v1/program-details/program/LIVE_9?tabID=id-tab-about") ->
                        MockResponse().setBody("""{"content":{"metadata":{"id":"m","title":{"text":"Agde"}},"player":{"id":"p"}}}""")
                    path == "/papi/v1/program-details/program/LIVE_9" -> MockResponse().setBody(
                        """{"content":{"player":{"actions":{"on_display":[{"type":"play",
                          "endpoint":{"url":"https://api-eu.fubo.tv/vapi/asset/v1?id=LIVE_9&type=dvr"}}]}}}}""",
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        assertEquals("LIVE_9", repo.fetchProgramDetail("LIVE_9", DetailKind.PROGRAM).recordingAssetId)
    }

    @Test
    fun `a recordings row's link brings the recordings page under its own address`() = runTest {
        session.session = UserSession("AT", "RT", "u1", "p1")
        server.enqueue(MockResponse().setBody("""{"title":{"text":"Enregistrements"},"content":{"sections":[]}}"""))

        val page = repo.loadPage("https://api-eu.fubo.tv/papi/v1/my-stuff/main?selectedTab=recordings&trkOriginPage=home")

        assertTrue(server.takeRequest().path!!.startsWith("/papi/v1/my-stuff/status/recordings"))
        assertEquals("papi/v1/my-stuff/status/recordings", page.reloadUrl)
    }

    // Answers the guide by offset, [pages] being where the page after each begins, and refuses any other.
    private fun guide(pages: Map<Int, Int?>, before: (Int) -> Unit = {}) = object : Dispatcher() {
        val asked = CopyOnWriteArrayList<Int>()

        override fun dispatch(request: RecordedRequest): MockResponse {
            val offset = request.requestUrl!!.queryParameter("offset")?.toInt() ?: 0
            asked += offset
            before(offset)
            if (offset !in pages) return MockResponse().setResponseCode(400)
            return MockResponse().setBody(
                """{"response":[{"data":{"channel":{"id":"$offset","name":"C$offset"},"programsWithAssets":[
                  {"program":{"title":"P"},"assets":[{"assetId":"LIVE_$offset","accessRights":
                    {"startTime":"2026-11-15T20:00:00Z","endTime":"2026-11-15T21:00:00Z"}}]}]}}],
                  "metadata":[{"type":"paginationState","data":{"totalResults":2,"currentOffset":0,"nextOffset":${pages[offset]}}}]}""",
            )
        }
    }

    @Test
    fun `the guide follows the pages to the last channel, the first two asked for together`() = runTest {
        session.session = UserSession("AT", "RT", "u1", "p1")
        val both = CountDownLatch(2)
        val dispatcher = guide(mapOf(0 to 100, 100 to 200, 200 to null)) {
            both.countDown()
            both.await(5, TimeUnit.SECONDS)
        }
        server.dispatcher = dispatcher

        // In the order of the channels, whichever came first.
        assertEquals(listOf("C0", "C100", "C200"), repo.loadGuide().rails.map { it.title })
        assertEquals(setOf(0, 100), dispatcher.asked.take(2).toSet())
        assertEquals(listOf(200), dispatcher.asked.drop(2))
    }

    @Test
    fun `a guide of one page does without the second, however it fails`() = runTest {
        session.session = UserSession("AT", "RT", "u1", "p1")
        server.dispatcher = guide(mapOf(0 to null))
        assertEquals(listOf("C0"), repo.loadGuide().rails.map { it.title })

        // One that ends elsewhere than expected goes on from there.
        server.dispatcher = guide(mapOf(0 to 40, 40 to null))
        assertEquals(listOf("C0", "C40"), repo.loadGuide().rails.map { it.title })

        // Wanted, one that cannot be had is said: no guide with half of the channels.
        server.dispatcher = guide(mapOf(0 to 100))
        assertTrue(runCatching { repo.loadGuide() }.isFailure)
    }

    @Test
    fun `login loads the profile and persists the session`() = runTest {
        server.enqueue(MockResponse().setBody("""{"access_token":"AT","refresh_token":"RT","id_token":"IT"}"""))
        server.enqueue(MockResponse().setBody("""{"data":{"id":"u1","profiles":[{"id":"p1"}]}}"""))

        val result = (repo.login("e@x", "pw") as LoginResult.SignedIn).session

        assertEquals("u1", result.userId)
        assertEquals("p1", result.profileId)
        assertEquals("AT", session.accessToken)
        assertEquals("AT", store.saved?.accessToken)
    }

    @Test
    fun `a sign-in survives a network failure as the user is loaded`() = runTest {
        server.enqueue(MockResponse().setBody("""{"access_token":"AT","refresh_token":"RT","id_token":"IT"}"""))
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        server.enqueue(MockResponse().setBody("""{"data":{"id":"u1","profiles":[{"id":"p1"}]}}"""))

        val result = (repo.login("e@x", "pw") as LoginResult.SignedIn).session

        assertEquals("u1", result.userId)
        assertEquals("AT", store.saved?.accessToken)
        assertEquals(3, server.requestCount)
    }

    @Test
    fun `login unwraps the v2 signin envelope and sends the email as username`() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """{"type":"signin","payload":{"access_token":"AT","refresh_token":"RT","id_token":"IT"}}"""
            )
        )
        server.enqueue(MockResponse().setBody("""{"data":{"id":"u1","profiles":[{"id":"p1"}]}}"""))

        val result = (repo.login("e@x", "pw") as LoginResult.SignedIn).session

        val request = server.takeRequest()
        assertEquals("/v2/signin", request.path)
        assertEquals("""{"username":"e@x","password":"pw"}""", request.body.readUtf8())
        assertEquals("u1", result.userId)
        assertEquals("AT", session.accessToken)
        assertEquals("RT", store.saved?.refreshToken)
    }

    @Test
    fun `restoreSession reloads a saved session`() = runTest {
        store.saved = UserSession("AT", "RT", "u1", "p1")
        assertTrue(repo.restoreSession())
        assertEquals("AT", session.accessToken)
    }

    // Any page that takes one request.
    private val films = "papi/v1/page/films"

    @Test
    fun `a 401 triggers a refresh and retries the call`() = runTest {
        session.session = UserSession("OLD", "RT", "u1", "p1")
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setBody("""{"access_token":"NEW","refresh_token":"RT2"}""")) // refresh
        server.enqueue(MockResponse().setBody("""{"title":{"text":"Films"},"content":{"template":"catalog","sections":[]}}""")) // retry

        repo.loadPage(films)

        assertEquals("NEW", session.accessToken)
        assertEquals("NEW", store.saved?.accessToken)
        assertEquals(3, server.requestCount)
        server.takeRequest() // the 401'd page
        val refresh = server.takeRequest()
        assertEquals("/refresh", refresh.path)
        assertEquals("Bearer RT", refresh.getHeader("Authorization"))
    }

    // Answers the home page and the channels page, each after the other has been asked for when
    // [together], and refuses both to a token other than [good].
    private inner class HomeDispatcher(private val good: String?, private val together: Boolean, private val channels: Int = 200) : Dispatcher() {
        val asked = CopyOnWriteArrayList<String>()
        private val both = CountDownLatch(2)

        override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.path.orEmpty()
            asked += path
            if (path == "/refresh") return MockResponse().setBody("""{"access_token":"NEW","refresh_token":"RT2"}""")
            if (session.accessToken != good) return MockResponse().setResponseCode(401)
            both.countDown()
            if (together && !both.await(5, TimeUnit.SECONDS)) return MockResponse().setResponseCode(400)
            return when {
                path.startsWith("/papi/v1/page/home") ->
                    MockResponse().setBody("""{"title":{"text":"Accueil"},"content":{"template":"catalog","sections":[]}}""")
                path.startsWith("/papi/v1/page/channels") -> MockResponse().setResponseCode(channels).setBody(
                    """{"content":{"sections":[{"title":{"text":"Apps"},"component_type":"channel","components":[
                      {"id":"app1","title":{"text":"MyTF1"}}]}]}}""",
                )
                else -> MockResponse().setResponseCode(404)
            }
        }
    }

    @Test
    fun `the home loads with the channels page beside it and nothing else`() = runTest {
        session.session = UserSession("AT", "RT", "u1", "p1")
        val dispatcher = HomeDispatcher("AT", together = true)
        server.dispatcher = dispatcher

        val home = repo.loadHome()

        assertEquals("Accueil", home.title)
        assertEquals(1, home.rails.size)
        assertEquals(2, dispatcher.asked.size)
        // The channels page is kept for a while: the home alone next.
        assertEquals(home, repo.loadHome())
        assertEquals(3, dispatcher.asked.size)
    }

    @Test
    fun `a home refused with its channels page renews the session once and has both`() = runTest {
        session.session = UserSession("OLD", "RT", "u1", "p1")
        val dispatcher = HomeDispatcher("NEW", together = true)
        server.dispatcher = dispatcher

        assertEquals(1, repo.loadHome().rails.size)
        assertEquals("NEW", store.saved?.accessToken)
        assertEquals(1, dispatcher.asked.count { it == "/refresh" })
    }

    @Test
    fun `a home without its channels page shows all the same`() = runTest {
        session.session = UserSession("AT", "RT", "u1", "p1")
        server.dispatcher = HomeDispatcher("AT", together = true, channels = 500)

        val home = repo.loadHome()

        assertEquals("Accueil", home.title)
        assertTrue(home.rails.isEmpty())
    }

    @Test
    fun `a refresh under way is seen through when its caller is cancelled`() = runBlocking {
        session.session = UserSession("OLD", "RT", "u1", "p1")
        store.saved = session.session
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(
            MockResponse().setBody("""{"access_token":"NEW","refresh_token":"RT2"}""").setBodyDelay(300, TimeUnit.MILLISECONDS),
        ) // refresh

        val call = launch(Dispatchers.Default) { runCatching { repo.loadPage(films) } }
        server.takeRequest() // the 401'd page
        server.takeRequest() // the refresh has reached the server
        call.cancelAndJoin()

        assertEquals("NEW", store.saved?.accessToken)
        assertEquals("RT2", repo.currentSession()?.refreshToken)
    }

    private fun enqueueRenewal() {
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setBody("""{"access_token":"NEW","refresh_token":"RT2"}"""))
        server.enqueue(MockResponse().setBody("{}"))
    }

    @Test
    fun `renewed tokens that could not be saved are saved by the next call that can`() = runTest {
        session.session = UserSession("OLD", "RT", "u1", "p1")
        store.saved = session.session
        store.failing = true
        enqueueRenewal()
        repo.homeRecommendations() // succeeds all the same
        assertEquals("RT", store.saved?.refreshToken)

        server.enqueue(MockResponse().setBody("{}"))
        repo.homeRecommendations() // still failing, and no harm to the call
        assertEquals("RT", store.saved?.refreshToken)

        store.failing = false
        repeat(2) { server.enqueue(MockResponse().setBody("{}")) }
        repo.homeRecommendations()
        assertEquals(UserSession("NEW", "RT2", "u1", "p1"), store.saved)
        repo.homeRecommendations() // saved: not written again
        assertEquals(3, store.saves)
    }

    @Test
    fun `tokens that could not be saved are not saved after a sign-out`() = runTest {
        session.session = UserSession("OLD", "RT", "u1", "p1")
        store.saved = session.session
        store.failing = true
        enqueueRenewal()
        repo.homeRecommendations()
        store.failing = false
        repo.logout()

        // Whoever signs in next has a session of their own to save.
        session.session = UserSession("AT", "RT3", "u2", "p3")
        server.enqueue(MockResponse().setBody("{}"))
        repo.homeRecommendations()

        assertNull(store.saved)
        assertEquals(1, store.saves)
    }

    @Test
    fun `a sign-in under way is not saved by another call`() = runTest {
        val before = UserSession("NEW", "RT2", "u1", "p1")
        session.session = UserSession("OLD", "RT", "u1", "p1")
        store.saved = session.session
        store.failing = true
        enqueueRenewal()
        repo.homeRecommendations()
        store.failing = false

        // It has its tokens, not its user yet; the tokens of the session before wait to be saved.
        session.session = UserSession("AT", "RT3", "", "")
        server.enqueue(MockResponse().setBody("{}"))
        repo.homeRecommendations()
        assertEquals("RT", store.saved?.refreshToken)
        // Nor is it when its own tokens are renewed.
        enqueueRenewal()
        repo.homeRecommendations()
        assertEquals("RT", store.saved?.refreshToken)

        // It failed, and the session before is back.
        session.session = before
        server.enqueue(MockResponse().setBody("{}"))
        repo.homeRecommendations()
        assertEquals(before, store.saved)
    }

    // The list of profiles is asked for first, so that choosing one goes straight to the session.
    private suspend fun loadProfiles() {
        server.enqueue(MockResponse().setBody("""{"profiles":[{"id":"p1","name":"a"},{"id":"p2","name":"b"}]}"""))
        repo.profiles()
    }

    @Test
    fun `a profile chosen while renewed tokens are saved is the one kept`() = runBlocking {
        session.session = UserSession("OLD", "RT", "u1", "p1")
        loadProfiles()
        store.failing = true
        enqueueRenewal()
        repo.homeRecommendations()
        store.failing = false
        val gate = CompletableDeferred<Unit>()
        store.gate = gate

        server.enqueue(MockResponse().setBody("{}"))
        val saving = launch(start = CoroutineStart.UNDISPATCHED) { repo.homeRecommendations() }
        val choosing = launch(start = CoroutineStart.UNDISPATCHED) { repo.selectProfile("p2") }
        gate.complete(Unit)
        choosing.join()
        saving.join()

        assertEquals(UserSession("NEW", "RT2", "u1", "p2"), session.session)
        assertEquals(session.session, store.saved)
    }

    @Test
    fun `a profile chosen while saving fails is in use, and saved by the next call that can`() = runTest {
        session.session = UserSession("AT", "RT", "u1", "p1")
        store.saved = session.session
        loadProfiles()
        store.failing = true

        repo.selectProfile("p2")
        assertEquals("p2", session.profileId)
        assertEquals("p1", store.saved?.profileId)

        store.failing = false
        loadProfiles() // asked again: what was kept for the profile left is dropped
        assertEquals(2, server.requestCount)
        assertEquals("p2", store.saved?.profileId)
    }

    @Test
    fun `a start after a chosen profile was not saved asks who is watching`() = runTest {
        session.session = UserSession("AT", "RT", "u1", "p1")
        store.saved = session.session
        store.pick = ProfilePick(System.currentTimeMillis(), "p1,p2")
        loadProfiles()
        assertNull(repo.profilesToPick()) // picked a moment ago
        store.failing = true
        repo.selectProfile("p2")

        session.session = store.saved // what a start reads back
        server.enqueue(MockResponse().setBody("""{"profiles":[{"id":"p1","name":"a"},{"id":"p2","name":"b"}]}"""))
        assertEquals("p1", session.profileId)
        assertEquals(2, repo.profilesToPick()?.profiles?.size)
    }

    @Test
    fun `a profile created while saving fails is not reported as failed`() = runTest {
        session.session = UserSession("AT", "RT", "u1", "p1")
        store.pick = ProfilePick(0, "p1,p2")
        store.failingPick = true
        server.enqueue(MockResponse().setBody("""{"profile":{"id":"p3","name":"c"}}"""))
        server.enqueue(MockResponse().setBody("""{"profiles":[{"id":"p1","name":"a"},{"id":"p3","name":"c"}]}"""))

        assertEquals("p3", repo.createProfile("c", null).id)
    }

    @Test
    fun `the remote key as last known asks for nothing until what it is made of changes here`() = runTest {
        session.session = UserSession("AT", "RT", "u1", "p1")
        fun profiles(vararg ids: String) =
            server.enqueue(MockResponse().setBody(ids.joinToString(",", """{"profiles":[""", "]}") { """{"id":"$it","name":"$it"}""" }))
        profiles("p1", "p2")
        val key = repo.remoteKey(asLastKnown = true)
        assertArrayEquals(RemoteProtocol.accountKey("u1", listOf("p1", "p2")), key)
        assertEquals(1, server.requestCount)
        later = 24 * 3_600_000L
        assertArrayEquals(key, repo.remoteKey(asLastKnown = true))
        assertEquals(1, server.requestCount)

        // A profile was added elsewhere: seen once asked for again.
        profiles("p1", "p2", "p3")
        val newer = repo.remoteKey()
        assertArrayEquals(RemoteProtocol.accountKey("u1", listOf("p1", "p2", "p3")), newer)
        assertArrayEquals(newer, repo.remoteKey(asLastKnown = true))
        assertEquals(2, server.requestCount)

        // Another account's are not known, nor any once signed out.
        session.session = UserSession("AT", "RT", "u2", "q1")
        profiles("q1")
        assertArrayEquals(RemoteProtocol.accountKey("u2", listOf("q1")), repo.remoteKey(asLastKnown = true))
        repo.logout()
        assertNull(repo.remoteKey(asLastKnown = true))
        assertEquals(3, server.requestCount)
    }

    @Test
    fun `a profile being chosen does not outlive a sign-out`() = runBlocking {
        session.session = UserSession("AT", "RT", "u1", "p1")
        loadProfiles()
        val gate = CompletableDeferred<Unit>()
        store.gate = gate

        val choosing = launch(start = CoroutineStart.UNDISPATCHED) { repo.selectProfile("p2") }
        val leaving = launch(start = CoroutineStart.UNDISPATCHED) { repo.logout() }
        gate.complete(Unit)
        choosing.join()
        leaving.join()

        assertNull(session.session)
        assertNull(store.saved)
        assertNull(store.pick)
    }

    @Test
    fun `a call refused with nobody signed in here leaves the saved session alone`() = runTest {
        // Saved, but not read: a passing Keystore failure.
        store.saved = UserSession("AT", "RT", "u1", "p1")
        progress.positions["p1/vod"] = 60_000L
        server.enqueue(MockResponse().setResponseCode(401))

        val error = runCatching { repo.loadPage(films) }.exceptionOrNull()

        assertTrue(error is AppError.Unauthorized)
        assertEquals("AT", store.saved?.accessToken)
        assertEquals(60_000L, progress.positions["p1/vod"])
    }

    @Test
    fun `a 401 from a host that is not sent the session does not end it`() = runTest {
        val api = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .addConverterFactory(MoshiConverterFactory.create(Moshi.Builder().build()))
            .build()
            .create(FuboApi::class.java)
        val guarded = FuboRepository(api, session, store, progress, ownHost = { false })
        session.session = UserSession("AT", "RT", "u1", "p1")
        store.saved = session.session
        server.enqueue(MockResponse().setResponseCode(401))

        val error = runCatching { guarded.loadPage(films) }.exceptionOrNull()

        assertTrue(error is AppError)
        assertEquals("AT", repo.currentSession()?.accessToken)
        assertEquals("AT", store.saved?.accessToken)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `a 401 reached through a redirect from another host does not end the session`() = runTest {
        // The same machine under another name stands for the other host.
        val elsewhere = MockWebServer()
        elsewhere.start()
        try {
            val api = Retrofit.Builder()
                .baseUrl(elsewhere.url("/").newBuilder().host("127.0.0.1").build())
                .addConverterFactory(MoshiConverterFactory.create(Moshi.Builder().build()))
                .build()
                .create(FuboApi::class.java)
            val own = server.url("/home").newBuilder().host("localhost").build()
            val guarded = FuboRepository(api, session, store, progress, ownHost = { it == "localhost" })
            session.session = UserSession("AT", "RT", "u1", "p1")
            store.saved = session.session
            elsewhere.enqueue(MockResponse().setResponseCode(302).setHeader("Location", own.toString()))
            server.enqueue(MockResponse().setResponseCode(401))

            val error = runCatching { guarded.loadPage(films) }.exceptionOrNull()

            assertTrue(error is AppError)
            assertEquals("AT", repo.currentSession()?.accessToken)
            assertEquals("AT", store.saved?.accessToken)
            assertEquals(1, server.requestCount)
        } finally {
            elsewhere.shutdown()
        }
    }

    @Test
    fun `a 401 from another host reached through a redirect does not end the session`() = runTest {
        val elsewhere = MockWebServer()
        elsewhere.start()
        try {
            val api = Retrofit.Builder()
                .baseUrl(server.url("/").newBuilder().host("localhost").build())
                .addConverterFactory(MoshiConverterFactory.create(Moshi.Builder().build()))
                .build()
                .create(FuboApi::class.java)
            val other = elsewhere.url("/home").newBuilder().host("127.0.0.1").build()
            val guarded = FuboRepository(api, session, store, progress, ownHost = { it == "localhost" })
            session.session = UserSession("AT", "RT", "u1", "p1")
            store.saved = session.session
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", other.toString()))
            elsewhere.enqueue(MockResponse().setResponseCode(401))

            val error = runCatching { guarded.loadPage(films) }.exceptionOrNull()

            assertTrue(error is AppError)
            assertEquals("AT", repo.currentSession()?.accessToken)
            assertEquals("AT", store.saved?.accessToken)
            assertEquals(1, server.requestCount)
        } finally {
            elsewhere.shutdown()
        }
    }

    @Test
    fun `a refresh refused as unauthorised signs out`() = runTest {
        session.session = UserSession("OLD", "RT", "u1", "p1")
        store.saved = session.session
        progress.positions["p1/vod"] = 60_000L
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setResponseCode(401)) // refresh

        val error = runCatching { repo.loadPage(films) }.exceptionOrNull()

        assertTrue(error is AppError.Unauthorized)
        assertNull(repo.currentSession())
        assertNull(store.saved)
        // Nobody asked to leave: the account finds its resume points on signing in again.
        assertEquals(60_000L, progress.positions["p1/vod"])

        // Signed out by hand, they go.
        repo.logout()
        assertNull(progress.positions["p1/vod"])
    }

    @Test
    fun `a refresh that fails for another reason keeps the session`() = runTest {
        session.session = UserSession("OLD", "RT", "u1", "p1")
        store.saved = session.session
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setResponseCode(503)) // refresh

        val error = runCatching { repo.loadPage(films) }.exceptionOrNull()

        assertTrue(error is AppError.Network)
        assertEquals("OLD", repo.currentSession()?.accessToken)
        assertEquals("OLD", store.saved?.accessToken)
    }

    @Test
    fun `a call refused again with the renewed session signs out`() = runTest {
        session.session = UserSession("OLD", "RT", "u1", "p1")
        store.saved = session.session
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setBody("""{"access_token":"NEW","refresh_token":"RT2"}""")) // refresh
        server.enqueue(MockResponse().setResponseCode(401)) // retry

        val error = runCatching { repo.loadPage(films) }.exceptionOrNull()

        assertTrue(error is AppError.Unauthorized)
        assertNull(repo.currentSession())
    }

    @Test
    fun `a series detail still opens for an account without recordings`() = runTest {
        session.session = UserSession("AT", "RT", "u1", "p1")
        // Its watch-now tab is asked for at once, and given up: the page has none.
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/papi/v1/program-details/series/100001?tabID=id-tab-about" ->
                    MockResponse().setBody("""{"title":{"text":"Une série"},"content":{"sections":[]}}""")
                "/papi/v1/program-details/series/100001?tabID=id-tab-watch-now" -> MockResponse().setResponseCode(500)
                else -> MockResponse().setResponseCode(404).setBody("404 page not found")
            }
        }

        val detail = repo.fetchProgramDetail("100001", DetailKind.SERIES)

        assertTrue(detail.recordings.isEmpty())
        assertTrue(detail.episodes.isEmpty())
    }

    @Test
    fun `a series detail lists the episodes of its watch-now tab`() = runTest {
        session.session = UserSession("AT", "RT", "u1", "p1")
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/papi/v1/program-details/series/100001?tabID=id-tab-about" -> MockResponse().setBody(
                    """{"title":{"text":"Une série"},"content":{"sections":[
                      {"component_type":"tab","components":[{"slug":"tab-watch-now"}]}]}}""",
                )
                "/papi/v1/program-details/series/100001?tabID=id-tab-watch-now" -> MockResponse().setBody(
                    """{"content":{"sections":[{"component_type":"list-item-wide","components":[
                      {"id":"VOD_1","title":{"text":"Épisode 1"},"actions":{"on_click":[{"type":"navigation",
                        "endpoint":{"url":"program-details/program/VOD_1"}}]}}]}]}}""",
                )
                else -> MockResponse().setResponseCode(404).setBody("404 page not found")
            }
        }

        val detail = repo.fetchProgramDetail("100001", DetailKind.SERIES)

        assertEquals(listOf("VOD_1"), detail.episodes.map { it.id })
    }

    // A series' watch-now tab lists its recordings among its replays, where they aired; its folder of
    // recordings says which are the account's own. Here the tab's row of one has no tag of its own.
    // The series and the airing both carry the button a series page has.
    private fun seriesWithRecordings(): Dispatcher {
        val button = """{"type":"button","id":"id-play-mre-button","text":{"text":"Reprendre S2 E3"},
          "actions":{"on_click":[{"type":"navigation","endpoint":{"url":"/papi/v1/program-details/program/VOD_3?x=1"}}]}}"""
        fun row(id: String, title: String) =
            """{"id":"$id-row","title":{"text":"$title"},
              "actions":{"on_click":[{"type":"navigation","endpoint":{"url":"program-details/program/$id"}}]}}"""
        return object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/papi/v1/program-details/series/100001?tabID=id-tab-about" -> MockResponse().setBody(
                    """{"title":{"text":"Une série"},"content":{"metadata":{"id":"id-metadata-100001","ctas":[$button]},"sections":[
                      {"component_type":"tab","components":[{"slug":"tab-watch-now"}]}]}}""",
                )
                "/papi/v1/program-details/series/100001?tabID=id-tab-watch-now" -> MockResponse().setBody(
                    """{"content":{"sections":[{"component_type":"list-item-wide","components":[
                      ${row("VOD_3", "S2 E3 Lyon")},${row("LIVE_2", "S2 E2 Agde")}]},
                      {"component_type":"list-item-wide","components":[${row("VOD_1", "S1 E1 Sète")}]}]}}""",
                )
                "/papi/v1/my-stuff/folder/seriesId/100001" -> MockResponse().setBody(
                    """{"content":{"sections":[{"component_type":"list-item-wide","components":[
                      {"id":"12008536_2-0","title":{"text":"S2 E2 Agde"},"tags":[{"label":"REC"}],
                       "actions":{"on_click":[{"type":"navigation","endpoint":{"url":"program-details/program/LIVE_2"}}]}},
                      {"id":"12008536_9-0","title":{"text":"S1 E9 Nîmes"},"tags":[{"label":"REC"}],
                       "actions":{"on_click":[{"type":"navigation","endpoint":{"url":"program-details/program/LIVE_9"}}]}}]}]}}""",
                )
                "/papi/v1/program-details/program/LIVE_2?tabID=id-tab-about" -> MockResponse().setBody(
                    """{"content":{"metadata":{"id":"id-metadata-12008536_2","ctas":[$button,{"action_items":[
                      {"actions":{"on_click":[{"type":"navigation","endpoint":{"url":"program-details/series/100001"}}]}}]}]}}}""",
                )
                "/papi/v1/program-details/program/LIVE_2" -> MockResponse().setBody("""{"content":{}}""")
                else -> MockResponse().setResponseCode(404).setBody("404 page not found")
            }
        }
    }

    @Test
    fun `a series detail keeps its recordings among its episodes, each played from the DVR`() = runTest {
        session.session = UserSession("AT", "RT", "u1", "p1")
        server.dispatcher = seriesWithRecordings()

        val detail = repo.fetchProgramDetail("100001", DetailKind.SERIES)

        // Where the tab lists it, and one it does not list after the rest, each with the folder's tag.
        assertEquals(listOf("VOD_3", "LIVE_2", "VOD_1", "LIVE_9"), detail.episodes.map { it.vodId })
        assertEquals(listOf(null, "LIVE_2", null, "LIVE_9"), detail.episodes.map { it.recordingAssetId })
        assertEquals(listOf(null, "REC", null, "REC"), detail.episodes.map { it.tag?.label })
        assertTrue(detail.recordings.isEmpty())
        assertEquals(EpisodeButton("Reprendre S2 E3", "VOD_3"), detail.episodeButton)
        // Asked for alone, as when the page is come back to.
        assertEquals(EpisodeButton("Reprendre S2 E3", "VOD_3"), repo.episodeButton("100001"))
    }

    @Test
    fun `an episode opened from its series' page does not ask for the series again`() = runTest {
        session.session = UserSession("AT", "RT", "u1", "p1")
        server.dispatcher = seriesWithRecordings()
        val series = "/papi/v1/program-details/series/100001?tabID=id-tab-about"
        fun asked() = generateSequence { server.takeRequest(0, TimeUnit.SECONDS) }.count { it.path == series }

        repo.fetchProgramDetail("100001", DetailKind.SERIES)
        assertEquals(1, asked())
        val episode = repo.fetchProgramDetail("LIVE_2", DetailKind.PROGRAM)

        assertEquals(listOf("VOD_3", "VOD_1"), episode.episodes.map { it.vodId })
        assertEquals(0, asked())
        // The page itself is asked for each time, and what was recorded since is asked for again.
        repo.fetchProgramDetail("100001", DetailKind.SERIES)
        assertEquals(1, asked())
        runCatching { repo.record(RecordAction("Enregistrer", "papi/v1/record", emptyMap())) }
        repo.detailLists(repo.fetchProgramDetail("LIVE_2", DetailKind.PROGRAM).listsOf!!)
        assertEquals(1, asked())
    }

    @Test
    fun `an airing's detail lists its own recording apart and the episodes without it`() = runTest {
        session.session = UserSession("AT", "RT", "u1", "p1")
        server.dispatcher = seriesWithRecordings()

        // Its page comes first, its lists apart.
        val own = repo.fetchProgramDetail("LIVE_2", DetailKind.PROGRAM)
        assertEquals(ListsOf("100001", "12008536_2", null), own.listsOf)
        assertTrue(own.recordings.isEmpty() && own.episodes.isEmpty())
        val detail = own.with(repo.detailLists(own.listsOf!!))

        assertNull(detail.listsOf)
        assertEquals(listOf("LIVE_2"), detail.recordings.map { it.assetId })
        assertEquals(listOf("VOD_3", "VOD_1"), detail.episodes.map { it.vodId })
        assertTrue(detail.episodes.all { it.recordingAssetId == null })
        // Only a series page's own button is one.
        assertNull(detail.episodeButton)
        // Opened again, it has them from the start.
        assertEquals(detail, repo.fetchProgramDetail("LIVE_2", DetailKind.PROGRAM))
    }

    @Test
    fun `a channel's page comes before the episodes of what is on and its carousels`() = runTest {
        session.session = UserSession("AT", "RT", "u1", "p1")
        val series = seriesWithRecordings()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/papi/v1/program-details/channel/12?tabID=id-tab-about" -> MockResponse().setBody(
                    """{"content":{"metadata":{"id":"id-metadata-12","ctas":[{"action_items":[
                      {"actions":{"on_click":[{"type":"navigation","endpoint":{"url":"program-details/series/100001"}}]}}]}]}}}""",
                )
                "/papi/v1/program-details/channel/12?tabID=id-tab-see-also" -> MockResponse().setBody(
                    """{"content":{"sections":[{"component_type":"list-item-wide","title":{"text":"Replay"},"components":[
                      {"id":"VOD_8","title":{"text":"Autre"},"actions":{"on_click":[{"type":"navigation",
                        "endpoint":{"url":"program-details/program/VOD_8"}}]}}]}]}}""",
                )
                else -> series.dispatch(request)
            }
        }

        val own = repo.fetchProgramDetail("12", DetailKind.CHANNEL)

        assertEquals(ListsOf("100001", null, "12"), own.listsOf)
        assertTrue(own.isLive && own.episodes.isEmpty() && own.sections.isEmpty())
        val whole = own.with(repo.detailLists(own.listsOf!!))
        // No recording of its own is told apart there: the series' list as it is.
        assertEquals(listOf("VOD_3", "LIVE_2", "VOD_1"), whole.episodes.map { it.vodId })
        assertTrue(whole.recordings.isEmpty())
        assertEquals(listOf("Replay"), whole.sections.map { it.title })
        // Opened again, the episodes are there from the start, for the replay among them, and the
        // carousels to come as before.
        val again = repo.fetchProgramDetail("12", DetailKind.CHANNEL)
        assertEquals(whole.episodes, again.episodes)
        assertEquals(own.listsOf, again.listsOf)
        assertEquals(whole, again.with(repo.detailLists(again.listsOf!!)))
    }

    // Waits for the tab in real time, as the two guide tests below do.
    @Test
    fun `a series detail lists the airings to come of its upcoming tab`() = runBlocking {
        session.session = UserSession("AT", "RT", "u1", "p1")
        var upcoming = MockResponse().setBody(
            """{"content":{"sections":[{"component_type":"list-item-wide","components":[
              {"id":"A_1","title":{"text":"S1 E2 Un anniversaire"},"subtitle":{"text":"1h 05m"},"info":{"text":"12 déc. à 19h55"},
               "actions":{"on_click":[{"type":"navigation","endpoint":{"url":"program-details/program/LIVE_9"}}]}}]}]}}""",
        )
        var tabs = """{"slug":"tab-watch-now"},{"slug":"tab-upcoming"}"""
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/papi/v1/program-details/series/100001?tabID=id-tab-about" -> MockResponse().setBody(
                    """{"title":{"text":"Une série"},"content":{"sections":[{"component_type":"tab","components":[$tabs]}]}}""",
                )
                "/papi/v1/program-details/series/100001?tabID=id-tab-watch-now" -> MockResponse().setBody(
                    """{"content":{"sections":[{"component_type":"list-item-wide","components":[
                      {"id":"VOD_1","title":{"text":"Épisode 1"},"actions":{"on_click":[{"type":"navigation",
                        "endpoint":{"url":"program-details/program/VOD_1"}}]}}]}]}}""",
                )
                "/papi/v1/program-details/series/100001?tabID=id-tab-upcoming" -> upcoming
                else -> MockResponse().setResponseCode(404).setBody("404 page not found")
            }
        }

        val detail = repo.fetchProgramDetail("100001", DetailKind.SERIES)

        // Each with when it airs and how long it lasts, opening the airing's own page.
        assertEquals(listOf("S1 E2 Un anniversaire"), detail.upcoming.map { it.title })
        assertEquals(listOf("12 déc. à 19h55 • 1h 05m"), detail.upcoming.map { it.caption })
        assertEquals(listOf("LIVE_9"), detail.upcoming.map { it.vodId })
        assertEquals(listOf("VOD_1"), detail.episodes.map { it.id })

        // A tab that cannot be had leaves the page as it was without one, and so does a page without it.
        upcoming = MockResponse().setResponseCode(500)
        val without = repo.fetchProgramDetail("100001", DetailKind.SERIES)
        assertTrue(without.upcoming.isEmpty())
        assertEquals(listOf("VOD_1"), without.episodes.map { it.id })
        tabs = """{"slug":"tab-watch-now"}"""
        assertTrue(repo.fetchProgramDetail("100001", DetailKind.SERIES).upcoming.isEmpty())
    }

    @Test
    fun `resolveVod applies the saved resume position`() = runTest {
        progress.positions["VOD_7"] = 42_000L
        server.enqueue(
            MockResponse().setBody(
                """{"stream":{"url":"https://cdn/m.mpd","packagingProtocol":"dash","drmProtected":false,"live":false},"type":"vod"}""",
            ),
        )

        val source = repo.resolveVod("VOD_7")

        assertEquals("VOD_7", source.resumeKey)
        assertEquals(42_000L, source.startPositionMs)
    }

    // A playback answer whose asset says where it was left ([asset] is its JSON, or nothing).
    private fun answer(asset: String?, type: String = "vod") = MockResponse().setBody(
        """{"stream":{"url":"https://cdn/m.mpd","packagingProtocol":"dash","drmProtected":false,"live":false},"type":"$type"
          ${asset?.let { ""","asset":$it""" } ?: ""}}""",
    )

    // An answer for VOD_7, 2410 s long, which the service says was left at [offset] s.
    private fun leftAt(offset: Long) = answer("""{"assetId":"VOD_7","playbackDurationSec":2410,"userProperties":{"lastOffset":$offset}}""")

    @Test
    fun `a programme resumes from the further along of the service's point and this device's own`() = runTest {
        session.session = UserSession("AT", "RT", "u1", "p1")
        progress.positions["p1/VOD_7"] = 42_000L
        server.enqueue(leftAt(1204))
        assertEquals(1_204_000L, repo.resolveVod("VOD_7").startPositionMs)

        // This device further along, as when the service missed the end of a cast: its own point.
        progress.positions["p1/VOD_7"] = 1_500_000L
        server.enqueue(leftAt(1204))
        assertEquals(1_500_000L, repo.resolveVod("VOD_7").startPositionMs)

        // Watched into its credits, told at its whole length: from its beginning, whatever this device says.
        server.enqueue(leftAt(2410))
        assertEquals(0L, repo.resolveVod("VOD_7").startPositionMs)

        // Watched to its end here, as a cast the service stopped hearing of when the receiver's token
        // ran out: from its beginning, whatever point the service kept, or none.
        progress.positions["p1/VOD_7"] = WATCHED_TO_END
        server.enqueue(leftAt(1204))
        assertEquals(0L, repo.resolveVod("VOD_7").startPositionMs)
        server.enqueue(answer(null))
        assertEquals(0L, repo.resolveVod("VOD_7").startPositionMs)
        progress.positions["p1/VOD_7"] = 1_500_000L

        // Barely begun or nothing on the service, no length to judge it by, or an asset of another
        // shape: this device's own point.
        val others = listOf(
            """{"assetId":"VOD_7","playbackDurationSec":2410,"userProperties":{"lastOffset":4}}""",
            """{"assetId":"VOD_7","playbackDurationSec":2410,"userProperties":{"lastOffset":0}}""",
            null,
            """{"assetId":"VOD_7","playbackDurationSec":2410}""",
            """{"userProperties":{"lastOffset":1204}}""",
            "\"VOD_7\"",
        )
        for (asset in others) {
            server.enqueue(answer(asset))
            assertEquals(1_500_000L, repo.resolveVod("VOD_7").startPositionMs)
        }
    }

    @Test
    fun `the service's point counts from 10 s to 15 s before the end`() = runTest {
        session.session = UserSession("AT", "RT", "u1", "p1")
        for ((offset, expected) in listOf(9L to 0L, 10L to 10_000L, 2394L to 2_394_000L, 2395L to 0L)) {
            server.enqueue(leftAt(offset))
            assertEquals(expected, repo.resolveVod("VOD_7").startPositionMs)
        }
    }

    @Test
    fun `a recording resumes from the further along of the service's point and this device's own`() = runTest {
        session.session = UserSession("AT", "RT", "u1", "p1")
        val recording = """{"assetId":"LIVE_42","playbackDurationSec":3420,"userProperties":{"lastOffset":2621}}"""
        server.enqueue(answer(recording, type = "dvr"))
        assertEquals(2_621_000L, repo.resolveRecording("LIVE_42").startPositionMs)

        progress.positions["p1/LIVE_42"] = 3_000_000L
        server.enqueue(answer(recording, type = "dvr"))
        assertEquals(3_000_000L, repo.resolveRecording("LIVE_42").startPositionMs)
    }

    @Test
    fun `resolveRecording requests the dvr asset and keeps its origin for re-resolving`() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """{"stream":{"url":"https://cdn/r.mpd","packagingProtocol":"dash","drmProtected":false,"live":false},"type":"dvr"}""",
            ),
        )

        val source = repo.resolveRecording("LIVE_42")

        val request = server.takeRequest()
        assertEquals("dvr", request.requestUrl?.queryParameter("type"))
        assertEquals("LIVE_42", request.requestUrl?.queryParameter("id"))
        assertEquals("LIVE_42", source.originRecordingAssetId)
    }

    // A live channel whose stream says its programme started at [planned], and whose guide answers [guide].
    private fun liveChannel(planned: String, end: String, guide: MockResponse) {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.requestUrl?.encodedPath) {
                "/epg" -> if (request.requestUrl?.queryParameter("stationId") == "600048") guide else MockResponse().setResponseCode(400)
                "/vapi/asset/v1" -> MockResponse().setBody(
                    """{"stream":{"url":"https://cdn/l.mpd","packagingProtocol":"dash","drmProtected":false,"live":true},"type":"live",
                      "accessRightsV2":{"live":{"startTime":"$planned","endTime":"$end"}}}""",
                )
                else -> MockResponse().setResponseCode(404)
            }
        }
    }

    // The two tests below wait for the guide in real time: the virtual time of runTest would cut it short.
    @Test
    fun `a live channel starts its programme where the guide says it began`() = runBlocking {
        val now = System.currentTimeMillis()
        val planned = rfc3339Utc(now - 30 * 60_000)
        val began = rfc3339Utc(now - 16 * 60_000)
        val end = rfc3339Utc(now + 60 * 60_000)
        liveChannel(
            planned, end,
            MockResponse().setBody(
                """{"response":[{"data":{"channel":{"id":"600048","name":"RMC Story"},"programsWithAssets":[
                  {"program":{"title":"P"},"assets":[{"accessRights":{"startTime":"$began","endTime":"$end"}}]}]}}]}""",
            ),
        )
        val window = ProgramWindow(rfc3339UtcToEpochMillis(began)!!, rfc3339UtcToEpochMillis(end)!!, "P")

        assertEquals(window, repo.resolveLiveChannel("600048").programWindow)
        assertEquals(window, repo.liveProgramWindow("600048"))
    }

    @Test
    fun `a live channel keeps its stream's programme window when the guide has none`() = runBlocking {
        val now = System.currentTimeMillis()
        val planned = rfc3339Utc(now - 30 * 60_000)
        val end = rfc3339Utc(now + 60 * 60_000)
        val window = ProgramWindow(rfc3339UtcToEpochMillis(planned)!!, rfc3339UtcToEpochMillis(end)!!)

        liveChannel(planned, end, MockResponse().setResponseCode(404))
        assertEquals(window, repo.resolveLiveChannel("600048").programWindow)
        assertEquals(window, repo.liveProgramWindow("600048"))

        liveChannel(planned, end, MockResponse().setBody("""{"response":[]}"""))
        assertEquals(window, repo.resolveLiveChannel("600048").programWindow)
    }

    @Test
    fun `the programme that was on earlier is the guide's to say, not the stream's`() = runBlocking {
        val now = System.currentTimeMillis()
        val earlier = now - 90 * 60_000
        val began = rfc3339Utc(earlier - 20 * 60_000)
        val ended = rfc3339Utc(earlier + 10 * 60_000)
        val guide = """{"response":[{"data":{"channel":{"id":"600048","name":"RMC Story"},"programsWithAssets":[
            {"program":{"title":"P"},"assets":[{"accessRights":{"startTime":"$began","endTime":"$ended"}}]}]}}]}"""

        liveChannel(rfc3339Utc(now - 30 * 60_000), rfc3339Utc(now + 60 * 60_000), MockResponse().setBody(guide))
        assertEquals(
            ProgramWindow(rfc3339UtcToEpochMillis(began)!!, rfc3339UtcToEpochMillis(ended)!!, "P"),
            repo.liveProgramWindow("600048", earlier),
        )

        // Unknown to the guide: none, rather than the window of what is on now.
        liveChannel(rfc3339Utc(now - 30 * 60_000), rfc3339Utc(now + 60 * 60_000), MockResponse().setBody("""{"response":[]}"""))
        assertNull(repo.liveProgramWindow("600048", earlier))
    }

    @Test
    fun `savePlaybackPosition stores a position and clears it at zero`() = runTest {
        session.session = UserSession("AT", "RT", "u1", "p1")
        repo.savePlaybackPosition("VOD_7", 30_000L)
        assertEquals(mapOf("p1/VOD_7" to 30_000L), progress.positions)

        repo.savePlaybackPosition("VOD_7", 0L)
        assertTrue(progress.positions.isEmpty())

        // Watched to its end here: kept as such, through a play begun again and left at once too.
        repo.savePlaybackPosition("VOD_7", WATCHED_TO_END)
        assertEquals(mapOf("p1/VOD_7" to WATCHED_TO_END), progress.positions)
        repo.savePlaybackPosition("VOD_7", 0L)
        assertEquals(mapOf("p1/VOD_7" to WATCHED_TO_END), progress.positions)
        // Played on past ten seconds, it has a point again.
        repo.savePlaybackPosition("VOD_7", 30_000L)
        assertEquals(mapOf("p1/VOD_7" to 30_000L), progress.positions)
    }

    @Test
    fun `a resume point belongs to the profile that left it`() = runTest {
        val vod = """{"stream":{"url":"https://cdn/m.mpd","packagingProtocol":"dash","drmProtected":false,"live":false},"type":"vod"}"""
        repeat(3) { server.enqueue(MockResponse().setBody(vod)) }
        session.session = UserSession("AT", "RT", "u1", "p1")
        repo.savePlaybackPosition("VOD_7", 30_000L)

        session.session = UserSession("AT", "RT", "u1", "p2")
        assertEquals(0L, repo.resolveVod("VOD_7").startPositionMs)
        session.session = UserSession("AT", "RT", "u1", "p1")
        assertEquals(30_000L, repo.resolveVod("VOD_7").startPositionMs)

        // One saved before they were per profile counts until it is replaced.
        progress.positions["VOD_8"] = 42_000L
        assertEquals(42_000L, repo.resolveVod("VOD_8").startPositionMs)
        repo.savePlaybackPosition("VOD_8", 50_000L)
        assertEquals(mapOf("p1/VOD_7" to 30_000L, "p1/VOD_8" to 50_000L), progress.positions)
    }

    @Test
    fun `nothing is saved once signed out`() = runTest {
        repo.savePlaybackPosition("VOD_7", 30_000L)
        assertTrue(progress.positions.isEmpty())
    }

    private fun playheadSource(payload: Map<String, Any?>) = PlaybackSource(
        manifestUrl = "https://cdn/m.mpd",
        drm = DrmSpec.None,
        isLive = false,
        progressUrl = server.url("/playhead/v2").toString(),
        progressPayload = payload,
    )

    @Test
    fun `reportProgress posts lastOffset in seconds and echoes the payload as integers`() = runTest {
        server.enqueue(MockResponse().setBody("""{"playhead":{"ping_interval":10}}"""))

        // Moshi decodes JSON numbers as Double; the body must send them back as integers.
        repo.reportProgress(
            playheadSource(mapOf("assetId" to "175982", "duration" to 6054.0, "lastOffset" to "@")),
            positionMs = 120_000L,
            durationMs = 6_054_000L,
        )

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/playhead/v2", request.path)
        val body = request.body.readUtf8()
        assertTrue(body, body.contains("\"lastOffset\":120"))
        assertTrue(body, body.contains("\"duration\":6054"))
        assertTrue(body, body.contains("\"assetId\":\"175982\""))
    }

    @Test
    fun `reportProgress marks watched with full duration near the end`() = runTest {
        server.enqueue(MockResponse().setBody("{}"))

        repo.reportProgress(
            playheadSource(mapOf("lastOffset" to "@", "duration" to 6054.0)),
            positionMs = 6_050_000L,
            durationMs = 6_054_000L,
        )

        assertTrue(server.takeRequest().body.readUtf8().contains("\"lastOffset\":6054"))
    }

    @Test
    fun `reportProgress marks an episode left in its credits as watched`() = runTest {
        server.enqueue(MockResponse().setBody("{}"))
        // The next episode is announced from 5800 s on, well before the last 15 s.
        val next = UpNext(5800, 9, "Next", null, "Commence dans %s", "Regarder", "Générique", "VOD_3")

        repo.reportProgress(
            playheadSource(mapOf("lastOffset" to "@", "duration" to 6054.0)).copy(upNext = next),
            positionMs = 5_900_000L,
            durationMs = 6_054_000L,
        )

        assertTrue(server.takeRequest().body.readUtf8().contains("\"lastOffset\":6054"))
    }

    @Test
    fun `reportProgress is a no-op for live, barely-started, or unknown-duration playback`() = runTest {
        // live source carries no playhead
        repo.reportProgress(PlaybackSource("https://cdn/m.mpd", DrmSpec.None, isLive = true), 30_000L, 60_000L)
        // barely started (< 10s): skipped, matching the local resume policy
        repo.reportProgress(playheadSource(mapOf("lastOffset" to "@")), positionMs = 5_000L, durationMs = 60_000L)
        // unknown duration: skipped (cannot mirror the local store)
        repo.reportProgress(playheadSource(mapOf("lastOffset" to "@")), positionMs = 30_000L, durationMs = -1L)

        assertEquals(0, server.requestCount)
    }

    @Test
    fun `a server error surfaces a friendly French message`() = runTest {
        session.session = UserSession("AT", "RT", "u1", "p1")
        server.enqueue(MockResponse().setResponseCode(500))

        val error = runCatching { repo.loadPage(films) }.exceptionOrNull()

        assertTrue(error is AppError.Network)
        assertEquals("Service indisponible, réessayez", error?.message)
    }

    @Test
    fun `an answer of an unexpected shape surfaces a plain message, not the parser's`() = runTest {
        session.session = UserSession("AT", "RT", "u1", "p1")
        // A title sent as a plain string where an object is expected.
        server.enqueue(MockResponse().setBody("""{"title":"Accueil","content":{"template":"catalog","sections":[]}}"""))

        val error = runCatching { repo.loadPage(films) }.exceptionOrNull()

        assertTrue(error is AppError.Unspecified)
        assertEquals("Chargement impossible, réessayez", error?.message)
    }

    @Test
    fun `a 451 sign-in is a region block and a 403 is a blocked account`() = runTest {
        server.enqueue(MockResponse().setResponseCode(451))
        val geo = runCatching { repo.login("e@x", "pw") }.exceptionOrNull()
        assertTrue(geo is AppError.GeoBlocked)

        server.enqueue(MockResponse().setResponseCode(403))
        val blocked = runCatching { repo.login("e@x", "pw") }.exceptionOrNull()
        assertEquals("Ce compte est bloqué", blocked?.message)
    }

    @Test
    fun `a 451 names which of the three blocks it is`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(451)
                .setBody("""{"error":{"code":"VPN_NETWORK","message":"vpn"}}""")
        )
        val vpn = runCatching { repo.login("e@x", "pw") }.exceptionOrNull()
        assertEquals("Désactivez votre VPN pour accéder au service", vpn?.message)

        server.enqueue(
            MockResponse().setResponseCode(451)
                .setBody("""{"error":{"code":"NO_SERVICE_FOR_SUBSCRIPTION","message":"sub"}}""")
        )
        val subscription = runCatching { repo.login("e@x", "pw") }.exceptionOrNull()
        assertTrue(subscription is AppError.NotEntitled)

        server.enqueue(
            MockResponse().setResponseCode(451)
                .setBody("""{"error":{"code":"NO_SERVICE_IN_COUNTRY","message":"country"}}""")
        )
        val country = runCatching { repo.login("e@x", "pw") }.exceptionOrNull()
        assertTrue(country is AppError.GeoBlocked)
    }

    @Test
    fun `a 451 outside sign-in is mapped the same way`() = runTest {
        session.session = UserSession("AT", "RT", "u1", "p1")
        server.enqueue(
            MockResponse().setResponseCode(451)
                .setBody("""{"error":{"code":"VPN_NETWORK","message":"vpn"}}""")
        )

        val vpn = runCatching { repo.loadPage(films) }.exceptionOrNull()

        assertEquals("Désactivez votre VPN pour accéder au service", vpn?.message)
    }

    @Test
    fun `a 401 that is not a wrong password says what it actually is`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(401)
                .setBody("""{"error":{"code":"MFA_TOKEN_EXPIRED","message":"mfa"}}""")
        )
        val mfa = runCatching { repo.login("e@x", "pw") }.exceptionOrNull()
        assertEquals("Délai de validation dépassé, reconnectez-vous", mfa?.message)

        // A wrong password keeps the curated message.
        server.enqueue(
            MockResponse().setResponseCode(401)
                .setBody("""{"error":{"code":"INVALID_USERNAME_PASSWORD","message":"nope"}}""")
        )
        val wrong = runCatching { repo.login("e@x", "pw") }.exceptionOrNull()
        assertEquals("Email ou mot de passe incorrect", wrong?.message)

        // An unrecognised code surfaces the backend's localised message instead of blaming the password.
        server.enqueue(
            MockResponse().setResponseCode(401)
                .setBody("""{"error":{"code":"SOMETHING_NEW","message":"en","lc_message":"message localisé"}}""")
        )
        val unknown = runCatching { repo.login("e@x", "pw") }.exceptionOrNull()
        assertEquals("message localisé", unknown?.message)

        // No body at all still falls back cleanly.
        server.enqueue(MockResponse().setResponseCode(401))
        val empty = runCatching { repo.login("e@x", "pw") }.exceptionOrNull()
        assertEquals("Email ou mot de passe incorrect", empty?.message)
    }

    @Test
    fun `a sign-in error with a message but no code keeps the message`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(401)
                .setBody("""{"error":{"lc_message":"Votre compte doit être réactivé"}}""")
        )
        val codeless = runCatching { repo.login("e@x", "pw") }.exceptionOrNull()
        assertEquals("Votre compte doit être réactivé", codeless?.message)

        // An error object carrying neither a code nor a message still blames nothing but the password.
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{}}"""))
        val bare = runCatching { repo.login("e@x", "pw") }.exceptionOrNull()
        assertEquals("Email ou mot de passe incorrect", bare?.message)
    }

    @Test
    fun `search keeps one card per title, preferring an included copy, and recounts the rail`() = runTest {
        session.session = UserSession("AT", "RT", "u1", "p1")
        fun card(id: String, title: String, locked: Boolean = false) =
            """{"id":"$id","title":{"text":"$title"},"is_locked":$locked,"actions":{"on_click":[{"type":"navigation","endpoint":{"url":"program-details/program/$id"}}]}}"""
        server.enqueue(
            MockResponse().setBody(
                """{"content":{"sections":[
                {"title":{"text":"Programmes (3)"},"component_type":"poster","components":[${card("a", "Show", locked = true)},${card("c", "Other")},${card("b", "show ")}]},
                {"title":{"text":"Chaînes (40)"},"component_type":"square","components":[${card("d", "Same")},${card("e", "Same")}]}
                ]}}"""
            )
        )

        val page = repo.search("show")

        // The copy the subscription includes stands in for the locked one, where the first copy was.
        assertEquals(listOf("b", "c"), page.rails[0].cards.map { it.id })
        assertEquals("Programmes (2)", page.rails[0].title)
        // A count above the cards received is a total the page does not hold: leave it.
        assertEquals("Chaînes (40)", page.rails[1].title)
    }

    @Test
    fun `search keeps apart series of the same title on different channels`() = runTest {
        session.session = UserSession("AT", "RT", "u1", "p1")
        fun card(id: String, title: String, kind: String, logo: String?, locked: Boolean = false) =
            """{"id":"$id","title":{"text":"$title"},"is_locked":$locked,${logo?.let { "\"header\":{\"station_logo\":{\"url\":\"https://img/$it.png\"}}," } ?: ""}
               "actions":{"on_click":[{"type":"navigation","endpoint":{"url":"program-details/$kind/$id"}}]}}"""
        server.enqueue(
            MockResponse().setBody(
                """{"content":{"sections":[{"title":{"text":"Programmes (7)"},"component_type":"poster","components":[
                ${card("story", "Camping", "series", "rmcstory")},
                ${card("life", "Camping", "series", "rmclife", locked = true)},
                ${card("other", "Other", "series", "tf1")},
                ${card("airing", "Camping", "program", "rmclife")},
                ${card("lifeIncluded", "camping ", "series", "rmclife")},
                ${card("otherAiring", "Other", "program", "tmc")},
                ${card("twice", "Other", "series", "tf1")}
                ]}]}}"""
            )
        )

        val page = repo.search("camping")

        // The two series called Camping, each where its channel's first copy was, the one on RMC
        // Life by the copy the subscription includes; their airings and a second copy of a series
        // on the same channel go as before.
        assertEquals(listOf("story", "lifeIncluded", "other"), page.rails[0].cards.map { it.id })
        assertEquals("Programmes (3)", page.rails[0].title)
    }

    @Test
    fun `a search result carries the logo of its channel`() = runTest {
        session.session = UserSession("AT", "RT", "u1", "p1")
        server.enqueue(
            MockResponse().setBody(
                """{"content":{"sections":[{"title":{"text":"Programmes (2)"},"component_type":"poster","components":[
                {"id":"a","title":{"text":"Show"},"body":{"picture":{"url":"https://img/a"},"station_logo":{"url":"https://logo/f2"}}},
                {"id":"b","title":{"text":"Other"},"header":{"station_logo":{"url":"https://logo/tf1"}},"body":{"picture":{"url":"https://img/b"}}}
                ]}]}}"""
            )
        )

        val cards = repo.search("show").rails[0].cards

        assertEquals("https://logo/f2", cards[0].channelLogoUrl)
        assertEquals("https://img/a", cards[0].imageUrl)
        assertEquals("https://logo/tf1", cards[1].channelLogoUrl)
    }

    private class FakeSessionStore : SessionStore {
        var saved: UserSession? = null
        override suspend fun read() = saved
        var failing = false
        var saves = 0
        /** Holds the next save until completed. */
        var gate: CompletableDeferred<Unit>? = null
        override suspend fun save(session: UserSession) {
            saves++
            if (failing) throw java.io.IOException("store")
            gate?.also { gate = null }?.await()
            saved = session
        }
        override suspend fun clear() { saved = null; pick = null }
        var pick: ProfilePick? = null
        override suspend fun readPick() = pick
        var failingPick = false
        override suspend fun savePick(pick: ProfilePick) {
            if (failingPick) throw java.io.IOException("store")
            this.pick = pick
        }
    }

    private class FakeProgressStore : ProgressStore {
        val positions = mutableMapOf<String, Long>()
        override suspend fun read(key: String) = positions[key] ?: 0L
        override suspend fun save(key: String, positionMs: Long) { positions[key] = positionMs }
        override suspend fun clear(key: String) { positions.remove(key) }
        override suspend fun clearAll() { positions.clear() }
    }
}
