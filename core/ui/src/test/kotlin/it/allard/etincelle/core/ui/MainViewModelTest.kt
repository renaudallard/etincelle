// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.ui

import it.allard.etincelle.core.domain.DetailKind
import it.allard.etincelle.core.domain.MolotovRepository
import it.allard.etincelle.core.model.AppError
import it.allard.etincelle.core.model.CardTag
import it.allard.etincelle.core.model.ContentCard
import it.allard.etincelle.core.model.EpisodeButton
import it.allard.etincelle.core.model.ContentPage
import it.allard.etincelle.core.model.ContentRail
import it.allard.etincelle.core.model.DetailLists
import it.allard.etincelle.core.model.DrmSpec
import it.allard.etincelle.core.model.ListsOf
import it.allard.etincelle.core.model.LoginResult
import it.allard.etincelle.core.model.MfaChallenge
import it.allard.etincelle.core.model.PlayKind
import it.allard.etincelle.core.model.PlaybackSource
import it.allard.etincelle.core.model.ProgramDetail
import it.allard.etincelle.core.model.ProgramWindow
import it.allard.etincelle.core.model.Profiles
import it.allard.etincelle.core.model.RecordAction
import it.allard.etincelle.core.model.UpNext
import it.allard.etincelle.core.model.UserSession
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import it.allard.etincelle.core.model.WATCHED_TO_END
import java.io.File
import java.lang.reflect.Proxy
import java.nio.file.Files
import java.security.MessageDigest
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.TimeZone
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTest {

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun openingAPageDuringARefreshTakesTheProgressBarDown() {
        val repo = FakeRepo()
        val vm = viewModel(repo)
        val reload = CompletableDeferred<ContentPage>()
        repo.home = { reload.await() }
        vm.refreshCurrent()
        assertTrue(vm.state.value.refreshing)

        vm.onCardClick(CARD)
        assertFalse(vm.state.value.refreshing)
        vm.closeDetail()

        // Pull to refresh works again.
        vm.refreshCurrent()
        assertTrue(vm.state.value.refreshing)
    }

    @Test
    fun theBarMarksTheTabWhoseOwnPageARowOpens() {
        val vm = viewModel(FakeRepo())
        assertEquals(Tab.HOME, vm.state.value.shownTab)

        // Accueil's "En direct à la TV" row leads to the Direct tab's own page, its link tracked.
        vm.onRailSeeAll(ContentRail("live", "En direct à la TV", emptyList(), "https://api-eu.fubo.tv/papi/v1/page/live-tv?trkOriginPage=home"))
        assertEquals(Tab.HOME, vm.state.value.tab)
        assertEquals(Tab.LIVE, vm.state.value.shownTab)

        // Back on Accueil, marked again.
        vm.back()
        assertEquals(Tab.HOME, vm.state.value.shownTab)

        // A page of Accueil's own leaves it marked.
        vm.onRailSeeAll(ContentRail("tonight", "Ce soir", emptyList(), "https://api-eu.fubo.tv/papi/v1/page/ce-soir?trkOriginPage=home"))
        assertEquals(Tab.HOME, vm.state.value.shownTab)
    }

    @Test
    fun theRecordingsPageARecordingsRowBringsMarksItsTab() {
        val repo = FakeRepo()
        val vm = viewModel(repo)
        // The row's link is the my-stuff landing; what comes is the recordings page, under its address.
        repo.page = { ContentPage("Enregistrements", emptyList(), reloadUrl = "papi/v1/my-stuff/status/recordings") }
        vm.onRailSeeAll(ContentRail("rec", "Vos enregistrements", emptyList(), "https://api-eu.fubo.tv/papi/v1/my-stuff/main?selectedTab=recordings"))
        assertEquals(Tab.RECORDINGS, vm.state.value.shownTab)
        assertEquals("papi/v1/my-stuff/status/recordings", vm.state.value.current?.reloadUrl)
    }

    @Test
    fun aTabsOwnPageKeepsItsMarkOnThePagesOpenedFromIt() {
        val vm = viewModel(FakeRepo())

        // Accueil's "Que voulez-vous regarder ?" row opens the Films tab's own page...
        vm.onCardClick(CARD.copy(vodId = null, actionUrl = "https://api-eu.fubo.tv/papi/v1/page/films?trkOriginPage=home"))
        assertEquals(Tab.MOVIES, vm.state.value.shownTab)
        // ...and a row of that page one of its own.
        vm.onRailSeeAll(ContentRail("best", "Le meilleur du cinéma", emptyList(), "https://api-eu.fubo.tv/papi/v1/page/films/grid/best?trkOriginPage=films"))
        assertEquals(Tab.MOVIES, vm.state.value.shownTab)

        vm.back()
        assertEquals(Tab.MOVIES, vm.state.value.shownTab)
        vm.back()
        assertEquals(Tab.HOME, vm.state.value.shownTab)
    }

    @Test
    fun theSearchStaysMarkedOverWhatItsRowsOpen() {
        val vm = viewModel(FakeRepo())
        vm.selectTab(Tab.SEARCH)
        vm.onRailSeeAll(ContentRail("live", "En direct", emptyList(), "https://api-eu.fubo.tv/papi/v1/page/live-tv"))
        assertEquals(Tab.SEARCH, vm.state.value.shownTab)
    }

    @Test
    fun backDuringARefreshTakesTheProgressBarDown() {
        val repo = FakeRepo()
        val vm = viewModel(repo)
        vm.onCardClick(CARD.copy(vodId = null, actionUrl = "papi/v1/page/x"))
        repo.page = { CompletableDeferred<ContentPage>().await() }
        vm.refreshCurrent()
        assertTrue(vm.state.value.refreshing)

        vm.back()
        assertFalse(vm.state.value.refreshing)
    }

    @Test
    fun stoppingWhileTheNextEpisodeLoadsLeavesNoSpinner() {
        val repo = FakeRepo()
        val vm = viewModel(repo)
        // Playing from the episode's page, which the next one will replace.
        vm.onCardClick(CARD)
        vm.watchRecording("REC_1")
        repo.detail = { _, _ -> CompletableDeferred<ProgramDetail>().await() }
        vm.playUpNext()
        assertTrue(vm.state.value.busy)

        vm.stopPlaying()
        assertFalse(vm.state.value.busy)
        assertEquals(null, vm.state.value.playing)
    }

    @Test
    fun aNextEpisodeThatFailsAfterAStopSaysNothing() {
        val repo = FakeRepo()
        val vm = viewModel(repo)
        vm.onCardClick(CARD)
        vm.watchRecording("REC_1")
        val next = CompletableDeferred<ProgramDetail>()
        repo.detail = { _, _ -> next.await() }
        vm.playUpNext()
        vm.stopPlaying()

        next.completeExceptionally(AppError.Network("offline"))

        assertNull(vm.state.value.error)
        assertFalse(vm.state.value.busy)
    }

    @Test
    fun aProgrammeAskedForTheChannelLeftAnswersNothing() {
        val repo = FakeRepo()
        val vm = viewModel(repo)
        repo.programme = { throw AppError.Network("offline") }
        assertNull(runBlocking { vm.liveProgramWindow("1", 0L) })

        // Left while the guide is asked: what waited for the answer does not go on as if there was none.
        repo.programme = { awaitCancellation() }
        var wentOn = false
        val asking = CoroutineScope(Dispatchers.Main).launch {
            vm.liveProgramWindow("1", 0L)
            wentOn = true
        }
        asking.cancel()
        assertTrue(asking.isCancelled)
        assertFalse(wentOn)
    }

    @Test
    fun anEpisodeLeftForTheNextIsWatchedToItsEnd() {
        val repo = FakeRepo()
        repo.recording = { SOURCE.copy(resumeKey = it) }
        val vm = viewModel(repo)
        vm.watchRecording("REC_1")
        vm.playUpNext()

        assertEquals(NEXT, vm.state.value.playing)
        assertTrue("save REC_1 $WATCHED_TO_END" in repo.saved)
    }

    @Test
    fun whatACastKeepsIsFollowedByItsOwnNextEpisode() {
        val repo = FakeRepo()
        repo.recording = { SOURCE.copy(resumeKey = it) }
        val vm = viewModel(repo)
        vm.watchRecording("REC_1")
        val kept = vm.state.value.playing!!
        vm.watchRecording("REC_2")

        // The Chromecast refused the second and goes on with the first.
        vm.playbackKept(kept)
        assertTrue(vm.state.value.playing === kept)

        vm.playUpNext()
        assertEquals(NEXT, vm.state.value.playing)
        assertTrue("save REC_1 $WATCHED_TO_END" in repo.saved)
        assertFalse("save REC_2 $WATCHED_TO_END" in repo.saved)

        vm.stopPlaying()
        vm.playbackKept(kept)
        assertNull(vm.state.value.playing)
    }

    @Test
    fun theNextEpisodeOfACastLeavesThePageBeingBrowsed() {
        val repo = FakeRepo()
        val vm = viewModel(repo)
        vm.watchRecording("REC_1")
        // The viewer went back to Accueil while it plays on (a cast): no page is pushed over it.
        vm.playUpNext()

        assertEquals(NEXT, vm.state.value.playing)
        assertTrue(vm.state.value.detailStack.isEmpty())
        assertFalse(vm.state.value.busy)
    }

    @Test
    fun aFavouriteSavedDuringAReloadTakesItsSpinnerDown() {
        val repo = FakeRepo()
        val vm = viewModel(repo)
        repo.home = { CompletableDeferred<ContentPage>().await() }
        vm.refreshCurrent()
        assertTrue(vm.state.value.refreshing)

        vm.toggleFavorite(CARD.copy(favorite = RecordAction("Ajouter", "https://action", emptyMap())))
        assertFalse(vm.state.value.busy)
        assertEquals("Ajoutée aux favoris", vm.state.value.info)
    }

    @Test
    fun aFavouriteSavedDuringAReloadIsShownByAReloadAskedAfterIt() {
        val repo = FakeRepo()
        val vm = viewModel(repo)
        // The reload on its way asked for the page before the save; the one after it sees the new star.
        val before = CompletableDeferred<ContentPage>()
        val after = CompletableDeferred<ContentPage>()
        val answers = ArrayDeque(listOf(before, after))
        var asked = 0
        repo.home = { asked++; answers.removeFirst().await() }
        vm.refreshCurrent()
        assertEquals(1, asked)

        vm.toggleFavorite(CARD.copy(favorite = RecordAction("Ajouter", "https://action", emptyMap())))
        assertEquals(2, asked)
        assertTrue(vm.state.value.refreshing)

        // The first answer, stale, is no longer waited for; the second one is the page shown.
        val fresh = ContentPage("Accueil à jour", emptyList())
        before.complete(ContentPage("Accueil d'avant", emptyList()))
        after.complete(fresh)
        assertEquals(fresh, vm.state.value.current)
        assertFalse(vm.state.value.refreshing)
        assertFalse(vm.state.value.busy)
    }

    @Test
    fun aFavouriteSavedWhileAPageOpensLeavesItsSpinner() {
        val repo = FakeRepo()
        val vm = viewModel(repo)
        val saved = CompletableDeferred<Unit>()
        repo.favorite = { saved.await() }
        vm.toggleFavorite(CARD.copy(favorite = RecordAction("Ajouter", "https://action", emptyMap())))
        // A card opened before the save has answered.
        repo.detail = { _, _ -> CompletableDeferred<ProgramDetail>().await() }
        vm.onCardClick(CARD)
        saved.complete(Unit)

        assertTrue(vm.state.value.busy)
    }

    @Test
    fun aSignInWhoseHomePageFailsIsStillASignIn() {
        val repo = FakeRepo()
        repo.restore = { false }
        val vm = MainViewModel(repo, CHECKER)
        assertFalse(vm.state.value.loggedIn)
        repo.home = { throw AppError.Network("offline") }
        vm.login("a@b.c", "secret")

        assertTrue(vm.state.value.loggedIn)
        assertFalse(vm.state.value.busy)
        assertEquals("Échec du chargement de l'accueil", vm.state.value.error)
        // Accueil loads when chosen again.
        repo.home = { HOME }
        vm.selectTab(Tab.HOME)
        assertEquals(HOME, vm.state.value.current)
    }

    @Test
    fun thePageRefreshesUnderWhatPlaysOnATv() {
        val repo = FakeRepo()
        val vm = viewModel(repo)
        vm.watchRecording("REC_1")
        repo.home = { CompletableDeferred<ContentPage>().await() }
        // The player covers the page: nothing to refresh until it closes.
        vm.refreshCurrent()
        assertFalse(vm.state.value.refreshing)

        // Playing on a TV, the page is the one being browsed.
        vm.setPlayerAside(true)
        vm.refreshCurrent()
        assertTrue(vm.state.value.refreshing)
    }

    @Test
    fun aTabThatFailedToLoadLoadsWhenChosenAgain() {
        val repo = FakeRepo()
        val vm = viewModel(repo)
        repo.page = { throw AppError.Network("down") }
        vm.selectTab(Tab.MOVIES)
        // Not the page of the tab that was left, under the new tab's name.
        assertEquals(Tab.MOVIES, vm.state.value.tab)
        assertTrue(vm.state.value.backStack.isEmpty())
        assertEquals("down", vm.state.value.error)

        repo.page = { url -> ContentPage("Films", emptyList(), reloadUrl = url) }
        vm.selectTab(Tab.MOVIES)
        assertEquals("Films", vm.state.value.current?.title)
        assertEquals(null, vm.state.value.error)
    }

    @Test
    fun aPageStillLoadingDoesNotLandInSearch() {
        val repo = FakeRepo()
        val vm = viewModel(repo)
        val films = CompletableDeferred<ContentPage>()
        repo.page = { films.await() }
        vm.selectTab(Tab.MOVIES)
        vm.selectTab(Tab.SEARCH)
        films.complete(ContentPage("Films", emptyList()))

        assertEquals(Tab.SEARCH, vm.state.value.tab)
        assertTrue(vm.state.value.backStack.isEmpty())
    }

    @Test
    fun profilesAnsweredAfterSignOutDoNotShowOverTheSignInScreen() {
        val repo = FakeRepo()
        val vm = viewModel(repo)
        val answer = CompletableDeferred<Profiles>()
        repo.allProfiles = { answer.await() }
        vm.openProfiles()
        vm.logout()
        assertFalse(vm.state.value.loggedIn)

        answer.complete(Profiles(emptyList(), emptyList(), 5))

        assertNull(vm.state.value.profileScreen)
        assertNull(vm.state.value.error)
    }

    @Test
    fun loggingOutKeepsHideLocked() {
        val vm = viewModel(FakeRepo())
        vm.setHideLocked(true)
        vm.logout()

        assertFalse(vm.state.value.loggedIn)
        assertTrue(vm.state.value.hideLocked)
    }

    @Test
    fun aLinkStillOpensWhenTheHomePageFailsAtStart() {
        val repo = FakeRepo()
        val restore = CompletableDeferred<Boolean>()
        repo.restore = { restore.await() }
        repo.home = { throw AppError.Network("offline") }
        val vm = MainViewModel(repo, CHECKER)
        vm.onDeepLink("VOD_1", DetailKind.PROGRAM)
        restore.complete(true)

        assertTrue(vm.state.value.loggedIn)
        assertEquals("VOD_1", vm.state.value.detailStack.single().id)
    }

    @Test
    fun theResumePointIsSavedAfterTheScreenIsGone() {
        val repo = FakeRepo()
        val store = ViewModelStore()
        val vm = ViewModelProvider.create(store, MainViewModelFactory(repo, UpdateChecker("0", "mobile", "http://127.0.0.1:9/")))[MainViewModel::class]
        store.clear()

        vm.savePlaybackPosition("VOD_1", 42_000)
        vm.reportProgress(SOURCE, 42_000, 90_000)
        assertEquals(listOf("save VOD_1 42000", "report 42000"), repo.saved)
    }

    @Test
    fun aRecordedProgrammePlaysItsRecording() {
        val repo = FakeRepo()
        repo.detail = { _, _ -> DETAIL.copy(vodId = "LIVE_1", recordingAssetId = "LIVE_1") }
        val vm = viewModel(repo)
        vm.onCardClick(CARD.copy(vodId = "LIVE_1"))
        vm.watchDetail()

        assertEquals(listOf("LIVE_1"), repo.resolvedRecordings)
        assertEquals(SOURCE.copy(originPageVodId = "LIVE_1"), vm.state.value.playing)
    }

    @Test
    fun aGuideProgrammeNotBegunOffersNoWatchAndSaysWhenItStarts() {
        val vm = viewModel(FakeRepo())
        vm.onCardClick(CARD.copy(vodId = "SYN_1", startsAtMs = System.currentTimeMillis() + 3_600_000))

        assertTrue(vm.state.value.detail?.upcomingMessage?.startsWith("Programme en direct ") == true)
    }

    @Test
    fun theBackendsOwnWordOnAProgrammeToComeIsKept() {
        val repo = FakeRepo()
        repo.detail = { _, _ -> DETAIL.copy(upcomingMessage = "Programme en direct dans 1 heure.") }
        val vm = viewModel(repo)
        vm.onCardClick(CARD.copy(vodId = "LIVE_2", startsAtMs = System.currentTimeMillis() + 3_600_000))

        assertEquals("Programme en direct dans 1 heure.", vm.state.value.detail?.upcomingMessage)
    }

    @Test
    fun aGuideProgrammeBegunSinceItsGuideWasLoadedOffersWatch() {
        val vm = viewModel(FakeRepo())
        vm.onCardClick(CARD.copy(vodId = "SYN_1", startsAtMs = System.currentTimeMillis() - 1_000))

        assertNull(vm.state.value.detail?.upcomingMessage)
    }

    @Test
    fun whenAProgrammeStartsIsSaidByItsDay() {
        val paris = ZoneId.of("Europe/Paris")
        fun at(day: Int, month: Int, hour: Int, minute: Int) = ZonedDateTime.of(2026, month, day, hour, minute, 0, 0, paris).toInstant().toEpochMilli()
        val zone = TimeZone.getTimeZone(paris)
        val now = at(29, 11, 16, 45)

        assertEquals("Programme en direct à 19h00.", startsLater(at(29, 11, 19, 0), now, zone))
        assertEquals("Programme en direct demain à 00h10.", startsLater(at(30, 11, 0, 10), now, zone))
        assertEquals("Programme en direct demain à 14h00.", startsLater(at(30, 11, 14, 0), now, zone))
        assertEquals("Programme en direct le 1 décembre à 09h05.", startsLater(at(1, 12, 9, 5), now, zone))
    }

    @Test
    fun aRecordingPlayedFromItsPageOffersTheNextEpisode() {
        val next = UpNext(1500, 9, "Next", null, "Commence dans %s", "Regarder", "Générique", "VOD_3")
        val repo = FakeRepo()
        repo.detail = { _, _ -> DETAIL.copy(vodId = "LIVE_1", recordingAssetId = "LIVE_1", upNext = next) }
        val vm = viewModel(repo)
        vm.onCardClick(CARD.copy(vodId = "LIVE_1"))
        vm.watchDetail()

        assertEquals(next, vm.state.value.playing?.upNext)
        // The page it was played from goes with it: a TV asked for it finds the next episode there.
        assertEquals("LIVE_1", vm.state.value.playing?.originPageVodId)
    }

    @Test
    fun anEpisodeHandedOverDuringItsCreditsGoesOnFromThere() {
        val next = UpNext(1500, 9, "Next", null, "Commence dans %s", "Regarder", "Générique", "VOD_3")
        val repo = FakeRepo()
        repo.detail = { _, _ -> DETAIL.copy(upNext = next) }
        val vm = viewModel(repo)

        vm.playFromRemote(PlayKind.VOD, "VOD_1", positionMs = 1_520_000, rewindMs = 0)

        assertEquals(1_520_000L, vm.state.value.playing?.startPositionMs)
        assertEquals(next, vm.state.value.playing?.upNext)
    }

    @Test
    fun aProgrammeSentWithoutAPositionStartsAtTheTvsOwnUnlessAskedFromItsStart() {
        val repo = FakeRepo()
        repo.vod = { NEXT.copy(startPositionMs = 600_000) }
        val vm = viewModel(repo)

        vm.playFromRemote(PlayKind.VOD, "VOD_1", positionMs = 0, rewindMs = 0)
        assertEquals(600_000L, vm.state.value.playing?.startPositionMs)

        vm.playFromRemote(PlayKind.VOD, "VOD_1", positionMs = 0, rewindMs = 0, fromStart = true)
        assertEquals(0L, vm.state.value.playing?.startPositionMs)
    }

    @Test
    fun aLiveProgrammeOffersTheEpisodeOnDemandThatGoesByItsName() {
        val episode = CARD.copy(id = "e16", title = "S26 E16 Dans le coma", vodId = "VOD_16")
        val other = CARD.copy(id = "e9", title = "S13 E9 Perdu en chemin", vodId = "VOD_9")
        val live = DETAIL.copy(
            channelId = "46", vodId = null, isLive = true, subtitle = "S26 E16 Dans le coma", episodes = listOf(other, episode),
        )

        assertEquals(episode, live.replay)
        // A programme that is no episode goes by its title.
        val film = episode.copy(title = "Show")
        assertEquals(film, live.copy(subtitle = null, episodes = listOf(other, film)).replay)
        // The programme on air is listed by that name too, and is no copy of itself.
        val airing = episode.copy(id = "a", vodId = "LIVE_4864992")
        assertNull(live.copy(episodes = listOf(airing, other)).replay)
        assertEquals(episode, live.copy(episodes = listOf(airing, episode)).replay)
        // No episode by that name, or not a live page: none.
        assertNull(live.copy(episodes = listOf(other)).replay)
        assertNull(live.copy(isLive = false).replay)
    }

    @Test
    fun theReplayOfALiveProgrammePlaysFromItsBeginningOverItsOwnPage() {
        val episode = CARD.copy(id = "e16", title = "S26 E16", vodId = "VOD_16")
        val live = DETAIL.copy(channelId = "46", vodId = null, isLive = true, subtitle = "S26 E16", episodes = listOf(episode))
        val repo = FakeRepo()
        repo.detail = { _, kind -> if (kind == DetailKind.CHANNEL) live else DETAIL.copy(vodId = "VOD_16") }
        // Left in the middle earlier.
        repo.vod = { NEXT.copy(originVodId = it, startPositionMs = 42_000) }
        val vm = viewModel(repo)
        vm.onCardClick(CARD.copy(vodId = null, channelId = "46"))
        vm.watchReplay()

        assertEquals("VOD_16", vm.state.value.playing?.originVodId)
        assertEquals(0L, vm.state.value.playing?.startPositionMs)
        assertEquals(listOf("46", "VOD_16"), vm.state.value.detailStack.map { it.id })
    }

    @Test
    fun aSeriesButtonPlaysItsEpisodeFromWhereItWasLeftOverItsOwnPage() {
        val series = DETAIL.copy(vodId = "100001", isSeries = true, episodeButton = EpisodeButton("Reprendre S16 E46", "VOD_46"))
        val repo = FakeRepo()
        repo.detail = { id, kind -> if (kind == DetailKind.SERIES) series else DETAIL.copy(vodId = id) }
        repo.vod = { NEXT.copy(originVodId = it, startPositionMs = 42_000) }
        val vm = viewModel(repo)
        vm.onCardClick(CARD.copy(vodId = null, seriesId = "100001"))
        vm.watchEpisodeButton()

        assertEquals("VOD_46", vm.state.value.playing?.originVodId)
        assertEquals(42_000L, vm.state.value.playing?.startPositionMs)
        assertEquals(false, vm.state.value.playing?.fromStart)
        assertEquals(listOf("100001", "VOD_46"), vm.state.value.detailStack.map { it.id })
    }

    @Test
    fun aSeriesButtonFollowsWhatWasWatchedWhenItsPageIsComeBackTo() {
        val series = DETAIL.copy(vodId = "100001", isSeries = true, episodeButton = EpisodeButton("Commencez à regarder S16 E46", "VOD_46"))
        val repo = FakeRepo()
        repo.detail = { id, kind -> if (kind == DetailKind.SERIES) series else DETAIL.copy(vodId = id) }
        val asked = mutableListOf<String>()
        repo.button = { asked += it; EpisodeButton("Regarder l'épisode suivant : S16 E47", "VOD_47") }
        val vm = viewModel(repo)
        vm.onCardClick(CARD.copy(vodId = null, seriesId = "100001"))
        vm.watchEpisodeButton()

        // Back from the player to the episode's page: the series page is not on screen yet.
        vm.stopPlaying()
        assertTrue(asked.isEmpty())
        vm.closeDetail()
        assertEquals(listOf("100001"), asked)
        assertEquals(EpisodeButton("Regarder l'épisode suivant : S16 E47", "VOD_47"), vm.state.value.detail?.episodeButton)

        // When that cannot be had, the page stays as it was.
        repo.button = { throw AppError.Network("down") }
        vm.watchEpisodeButton()
        vm.stopPlaying()
        vm.closeDetail()
        assertEquals("VOD_47", vm.state.value.detail?.episodeButton?.vodId)
    }

    @Test
    fun aSeriesButtonIsAskedForAgainOnceWhatPlayedOverItsPageIsReported() {
        val series = DETAIL.copy(vodId = "100001", isSeries = true, episodeButton = EpisodeButton("Commencez à regarder S16 E46", "VOD_46"))
        val repo = FakeRepo()
        repo.detail = { id, kind -> if (kind == DetailKind.SERIES) series else DETAIL.copy(vodId = id) }
        val answers = ArrayDeque(listOf(EpisodeButton("Commencez à regarder S16 E46", "VOD_46"), EpisodeButton("Reprendre S16 E46", "VOD_46")))
        repo.button = { answers.removeFirst() }
        val vm = viewModel(repo)
        vm.onCardClick(CARD.copy(vodId = null, seriesId = "100001"))
        // A recording played from its row, over the series page.
        vm.watchRecording("LIVE_9")
        vm.stopPlaying()
        assertEquals("Commencez à regarder S16 E46", vm.state.value.detail?.episodeButton?.label)

        // The player reports where it was left only as it closes.
        vm.reportProgress(SOURCE, 600_000, 3_000_000)
        assertEquals("Reprendre S16 E46", vm.state.value.detail?.episodeButton?.label)
    }

    @Test
    fun theFirstPageIsAskedForAwayFromTheMainThread() {
        val away = StandardTestDispatcher(TestCoroutineScheduler())
        val repo = FakeRepo()
        var asked = 0
        repo.home = { HOME.also { asked++ } }
        val vm = MainViewModel(repo, CHECKER, starting = away)
        assertEquals(0, asked)
        assertTrue(vm.state.value.checking)
        away.scheduler.runCurrent()
        assertEquals(1, asked)
        assertTrue(vm.state.value.loggedIn)
        assertEquals(listOf(HOME), vm.state.value.backStack)
    }

    @Test
    fun aPageShowsBeforeItsListsWhichFillInWhereverItIsByThen() {
        val repo = FakeRepo()
        val lists = CompletableDeferred<DetailLists>()
        repo.detail = { id, _ -> if (id == "VOD_1") DETAIL.copy(listsOf = OF) else DETAIL.copy(vodId = id) }
        repo.lists = { of ->
            assertEquals(OF, of)
            lists.await()
        }
        val vm = viewModel(repo)
        vm.onCardClick(CARD)
        assertEquals("VOD_1", vm.state.value.detail?.vodId)
        assertFalse(vm.state.value.busy)

        // Another page opens over it, and the first gets its lists there.
        vm.onCardClick(CARD.copy(id = "c2", vodId = "VOD_9"))
        assertEquals(listOf("VOD_1", "VOD_9"), vm.state.value.detailStack.map { it.id })
        lists.complete(DetailLists(listOf(EPISODE), emptyList(), emptyList()))
        assertEquals(listOf(listOf(EPISODE), emptyList()), vm.state.value.detailStack.map { it.detail.episodes })
        vm.closeDetail()
        assertEquals(listOf(EPISODE), vm.state.value.detail?.episodes)
        assertNull(vm.state.value.detail?.listsOf)
    }

    @Test
    fun aProgrammeOpenedAgainDoesNotTakeTheListsAskedForBefore() {
        val repo = FakeRepo()
        val answers = listOf(CompletableDeferred<DetailLists>(), CompletableDeferred())
        var asked = 0
        repo.detail = { _, _ -> DETAIL.copy(listsOf = OF.copy()) }
        repo.lists = { answers[asked++].await() }
        val vm = viewModel(repo)
        vm.onCardClick(CARD)
        vm.closeDetail()
        vm.onCardClick(CARD)
        assertEquals(2, asked)
        answers[0].complete(DetailLists(listOf(EPISODE), emptyList(), emptyList()))
        assertEquals(emptyList<ContentCard>(), vm.state.value.detail?.episodes)
        val own = EPISODE.copy(id = "own")
        answers[1].complete(DetailLists(listOf(own), emptyList(), emptyList()))
        assertEquals(listOf(own), vm.state.value.detail?.episodes)
    }

    @Test
    fun aPageThatIsNotAiredYetWaitsForItsLists() {
        val repo = FakeRepo()
        val lists = CompletableDeferred<DetailLists>()
        repo.detail = { _, _ -> DETAIL.copy(listsOf = OF, upcomingMessage = "Dans 4 jours") }
        repo.lists = { lists.await() }
        val vm = viewModel(repo)
        vm.onCardClick(CARD)
        assertTrue(vm.state.value.busy)
        assertTrue(vm.state.value.detailStack.isEmpty())
        lists.complete(DetailLists(listOf(EPISODE), emptyList(), emptyList()))
        assertEquals(listOf(EPISODE), vm.state.value.detail?.episodes)
        assertFalse(vm.state.value.busy)
    }

    @Test
    fun aRecordActionAndTheListsOfItsPageDoNotGetInEachOthersWay() {
        val repo = FakeRepo()
        val lists = CompletableDeferred<DetailLists>()
        val action = RecordAction("Enregistrer", "url", emptyMap())
        repo.detail = { _, _ -> DETAIL.copy(listsOf = OF, recordActions = listOf(action)) }
        repo.lists = { lists.await() }
        val done = CompletableDeferred<Unit>()
        repo.recordWith = { done.await() }
        val vm = viewModel(repo)
        vm.onCardClick(CARD)

        // The lists come while the action is under way: it still says so once done.
        vm.recordDetail(action)
        lists.complete(DetailLists(listOf(EPISODE), emptyList(), emptyList()))
        assertEquals(listOf(EPISODE), vm.state.value.detail?.episodes)
        assertTrue(vm.state.value.busy)
        repo.detail = { _, _ -> DETAIL.copy(listsOf = OF) }
        done.complete(Unit)
        assertFalse(vm.state.value.busy)
        assertEquals("Enregistrement programmé", vm.state.value.info)
        assertEquals(emptyList<RecordAction>(), vm.state.value.detail?.recordActions)
        assertEquals(listOf(EPISODE), vm.state.value.detail?.episodes)
    }

    @Test
    fun whatPlaysDoesNotWaitForTheListsOfItsPage() {
        val repo = FakeRepo()
        val lists = CompletableDeferred<DetailLists>()
        repo.detail = { id, _ -> DETAIL.copy(vodId = id, listsOf = OF) }
        repo.lists = { lists.await() }
        repo.vod = { id -> NEXT.copy(originVodId = id) }
        val vm = viewModel(repo)
        vm.playFromRemote(PlayKind.VOD, "VOD_7", 0, 0)
        assertEquals("VOD_7", vm.state.value.playing?.originVodId)
        assertEquals(emptyList<ContentCard>(), vm.state.value.detail?.episodes)
        lists.complete(DetailLists(listOf(EPISODE), emptyList(), emptyList()))
        assertEquals(listOf(EPISODE), vm.state.value.detail?.episodes)
        assertEquals("VOD_7", vm.state.value.playing?.originVodId)
    }

    @Test
    fun aRecordActionUnderWayIsNotOvertakenByTheSeriesButton() {
        val series = DETAIL.copy(vodId = "100001", isSeries = true, episodeButton = EpisodeButton("Commencez à regarder S16 E46", "VOD_46"))
        val repo = FakeRepo()
        repo.detail = { id, kind -> if (kind == DetailKind.SERIES) series else DETAIL.copy(vodId = id) }
        val answer = CompletableDeferred<EpisodeButton?>()
        repo.button = { answer.await() }
        val recorded = CompletableDeferred<Unit>()
        repo.recordWith = { recorded.await() }
        val vm = viewModel(repo)
        vm.onCardClick(CARD.copy(vodId = null, seriesId = "100001"))
        vm.watchEpisodeButton()
        vm.stopPlaying()
        // Back on the series page, whose button is being asked for, the series is recorded.
        vm.closeDetail()
        vm.recordDetail(RecordAction("Enregistrer la série", "https://record", emptyMap()))
        answer.complete(EpisodeButton("Regarder l'épisode suivant : S16 E47", "VOD_47"))
        recorded.complete(Unit)

        assertFalse(vm.state.value.busy)
        assertEquals("Enregistrement programmé", vm.state.value.info)
    }

    @Test
    fun aSeriesButtonAskedForWithTheSessionGoneLeadsToSignIn() {
        val series = DETAIL.copy(vodId = "100001", isSeries = true, episodeButton = EpisodeButton("Commencez à regarder S16 E46", "VOD_46"))
        val repo = FakeRepo()
        repo.detail = { id, kind -> if (kind == DetailKind.SERIES) series else DETAIL.copy(vodId = id) }
        repo.button = {
            repo.session = null
            throw AppError.Unauthorized
        }
        val vm = viewModel(repo)
        vm.onCardClick(CARD.copy(vodId = null, seriesId = "100001"))
        vm.watchEpisodeButton()
        vm.stopPlaying()
        vm.closeDetail()

        assertFalse(vm.state.value.loggedIn)
        assertTrue(vm.state.value.detailStack.isEmpty())
    }

    @Test
    fun aSeriesButtonOpensAnEpisodeNotAiredYetWithoutPlayingIt() {
        val series = DETAIL.copy(vodId = "100001", isSeries = true, episodeButton = EpisodeButton("Regarder l'épisode suivant : S1 E3", "LIVE_9"))
        val repo = FakeRepo()
        repo.detail = { id, kind -> if (kind == DetailKind.SERIES) series else DETAIL.copy(vodId = id, upcomingMessage = "Programme en direct à 21h00.") }
        val vm = viewModel(repo)
        vm.onCardClick(CARD.copy(vodId = null, seriesId = "100001"))
        vm.watchEpisodeButton()

        assertNull(vm.state.value.playing)
        assertEquals(listOf("100001", "LIVE_9"), vm.state.value.detailStack.map { it.id })
        assertFalse(vm.state.value.busy)
    }

    @Test
    fun aSeriesButtonPlaysARecordedEpisodeFromTheRecorder() {
        val series = DETAIL.copy(vodId = "100001", isSeries = true, episodeButton = EpisodeButton("Regarder l'épisode suivant : S1 E3", "LIVE_9"))
        val repo = FakeRepo()
        repo.detail = { id, kind -> if (kind == DetailKind.SERIES) series else DETAIL.copy(vodId = id, recordingAssetId = "LIVE_9") }
        val vm = viewModel(repo)
        vm.onCardClick(CARD.copy(vodId = null, seriesId = "100001"))
        vm.watchEpisodeButton()

        assertEquals(listOf("LIVE_9"), repo.resolvedRecordings)
        assertEquals(listOf("100001", "LIVE_9"), vm.state.value.detailStack.map { it.id })
    }

    @Test
    fun anUpdateIsFetchedAndInstalledWithoutAWordWhenAutomaticUpdatesAreOn() = withUpdate { store, info ->
        val vm = MainViewModel(FakeRepo(), CHECKER, store)
        vm.take(info)
        assertTrue(vm.state.value.update!!.quiet)

        // Nothing is handed over before the download is complete.
        val installed = mutableListOf<Pair<String, Int>>()
        waitFor {
            vm.installFetchedUpdate { apk, version -> installed += version to apk.readBytes().size }
            installed.isNotEmpty()
        }
        assertEquals(listOf(info.version to APK.size), installed)
        assertFalse(store.file.exists())
        assertNull(store.byHand)

        // Once only.
        vm.installFetchedUpdate { _, _ -> error("installed twice") }
    }

    @Test
    fun anUpdateIsNotInstalledOverASignInWaitingForItsCode() = withUpdate { store, info ->
        val repo = FakeRepo()
        repo.restore = { false }
        repo.signIn = { LoginResult.CodeRequired(CHALLENGE) }
        val vm = MainViewModel(repo, CHECKER, store)
        vm.take(info)
        waitFor { store.file.exists() }
        vm.login("a@b.c", "password")
        assertTrue(vm.state.value.mfa != null)

        vm.installFetchedUpdate { _, _ -> error("installed over a sign-in") }

        assertTrue(store.file.exists())
    }

    @Test
    fun aTabThatFailedToLoadLoadsOnRefresh() {
        val repo = FakeRepo()
        val vm = viewModel(repo)
        repo.page = { throw java.io.IOException("down") }
        vm.selectTab(Tab.MOVIES)
        assertNull(vm.state.value.current)

        repo.page = { url -> ContentPage("Films", emptyList(), reloadUrl = url) }
        vm.refreshCurrent()

        assertEquals("Films", vm.state.value.current?.title)
    }

    @Test
    fun profilesStillLoadingDoNotOpenOnceTheSettingsAreLeft() {
        val repo = FakeRepo()
        val vm = viewModel(repo)
        val list = CompletableDeferred<Profiles>()
        repo.allProfiles = { list.await() }
        vm.openSettings()
        vm.openProfiles()
        assertTrue(vm.state.value.busy)

        vm.closeSettings()
        list.complete(Profiles(emptyList(), emptyList(), 5))

        assertNull(vm.state.value.profileScreen)
        assertFalse(vm.state.value.busy)
    }

    @Test
    fun leavingTheCodeScreenDropsTheRequestStillOut() {
        val repo = FakeRepo()
        repo.restore = { false }
        repo.session = null
        repo.signIn = { LoginResult.CodeRequired(CHALLENGE) }
        val vm = MainViewModel(repo, CHECKER)
        vm.login("a@b.c", "password")
        val again = CompletableDeferred<MfaChallenge>()
        repo.resend = { again.await() }

        vm.resendCode()
        vm.cancelCode()
        again.complete(CHALLENGE)

        assertNull(vm.state.value.mfa)
        assertNull(vm.state.value.info)
        assertFalse(vm.state.value.busy)

        // The same for a code being checked.
        vm.login("a@b.c", "password")
        val checked = CompletableDeferred<Unit>()
        repo.verify = { checked.await() }
        vm.verifyCode("123456")
        vm.cancelCode()
        checked.complete(Unit)

        assertNull(vm.state.value.mfa)
        assertFalse(vm.state.value.loggedIn)
    }

    @Test
    fun anUpdateIsProposedWhenAutomaticUpdatesAreOffOrNotPossible() = withUpdate { store, info ->
        store.enabled = false
        val vm = MainViewModel(FakeRepo(), CHECKER, store)
        vm.take(info)
        assertFalse(vm.state.value.update!!.quiet)

        // Turning the setting on takes the known version along, and off again proposes it.
        vm.setAutoUpdate(true)
        assertTrue(store.enabled)
        assertTrue(vm.state.value.update!!.quiet)
        vm.setAutoUpdate(false)
        assertFalse(vm.state.value.update!!.quiet)

        store.possible = false
        vm.setAutoUpdate(true)
        assertFalse(vm.state.value.update!!.quiet)
    }

    @Test
    fun aVersionWhoseAutomaticInstallNeededSomeoneIsProposed() = withUpdate { store, info ->
        val vm = MainViewModel(FakeRepo(), CHECKER, store)
        vm.take(info)
        waitFor {
            vm.installFetchedUpdate { _, _ -> throw IllegalStateException("refused") }
            store.byHand != null
        }
        assertEquals(info.version, store.byHand)
        assertFalse(store.file.exists())

        vm.take(info)
        assertFalse(vm.state.value.update!!.quiet)
        // A later version is automatic again.
        vm.take(info.copy(version = "9.9.10"))
        assertTrue(vm.state.value.update!!.quiet)
    }

    @Test
    fun aPageShowingWhatIsOnAirIsLoadedAgainOnceItIsOld() {
        val repo = FakeRepo()
        var loads = 0
        // Each load answers a page of its own, as the backend does.
        repo.home = { loads++; ON_AIR.copy() }
        var now = 1_000_000L
        val vm = MainViewModel(repo, CHECKER, clock = { now })
        assertEquals(1, loads)

        // Back in the foreground soon after: still fresh.
        now += 60_000
        vm.refreshOnResume()
        assertEquals(1, loads)

        now += 60_000
        vm.refreshOnResume()
        assertEquals(2, loads)

        // The new page starts its own two minutes, also when coming back from a programme's page.
        now += 60_000
        vm.onCardClick(CARD)
        vm.closeDetail()
        assertEquals(2, loads)
        now += 60_000
        vm.onCardClick(CARD)
        vm.closeDetail()
        assertEquals(3, loads)
    }

    @Test
    fun aPageWithNothingOnAirIsLeftAlone() {
        val repo = FakeRepo()
        var loads = 0
        repo.home = { loads++; HOME }
        var now = 1_000_000L
        val vm = MainViewModel(repo, CHECKER, clock = { now })
        now += 3_600_000
        vm.refreshOnResume()
        assertEquals(1, loads)
    }

    @Test
    fun aReloadNobodyAskedForFailsWithoutAWord() {
        val repo = FakeRepo()
        var now = 1_000_000L
        repo.home = { ON_AIR.copy() }
        val vm = MainViewModel(repo, CHECKER, clock = { now })
        val shown = vm.state.value.current

        repo.home = { throw AppError.Network("offline") }
        now += 600_000
        vm.refreshOnResume()
        assertNull(vm.state.value.error)
        assertFalse(vm.state.value.refreshing)
        assertTrue(vm.state.value.current === shown)

        // Asked for, the same failure is said.
        vm.refreshCurrent()
        assertEquals("offline", vm.state.value.error)
    }

    // Runs [test] with a store in a scratch directory and an update whose APK a local server hands out.
    private fun withUpdate(test: (FakeStore, UpdateInfo) -> Unit) {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse().setBody(Buffer().write(APK))
        }
        server.start()
        val dir = Files.createTempDirectory("auto-update").toFile()
        val store = FakeStore(File(dir, "update-auto.apk"))
        try {
            val sha = MessageDigest.getInstance("SHA-256").digest(APK).joinToString("") { "%02x".format(it) }
            test(store, UpdateInfo("9.9.9", server.url("/etincelle-9.9.9-mobile.apk").toString(), APK.size.toLong(), sha))
        } finally {
            server.shutdown()
            // Only the two files a download may leave; no tree walk.
            File(store.file.path + ".part").delete()
            store.file.delete()
            dir.delete()
        }
    }

    private fun waitFor(done: () -> Boolean) {
        val deadline = System.nanoTime() + 10_000_000_000L
        while (!done()) {
            check(System.nanoTime() < deadline) { "timed out" }
            Thread.sleep(20)
        }
    }

    private class FakeStore(override val file: File) : AutoUpdateStore {
        override var enabled = true
        override var byHand: String? = null
        override var possible = true
    }

    private fun viewModel(repo: FakeRepo) = MainViewModel(repo, CHECKER).also {
        assertTrue(it.state.value.loggedIn)
    }

    private class FakeRepo : MolotovRepository by UNEXPECTED {
        var programme: suspend () -> ProgramWindow? = { null }
        override suspend fun liveProgramWindow(channelId: String, atMs: Long?) = programme()

        var restore: suspend () -> Boolean = { true }
        var home: suspend () -> ContentPage = { HOME }
        var page: suspend (String) -> ContentPage = { url -> ContentPage("page", emptyList(), reloadUrl = url) }
        var detail: suspend (String, DetailKind) -> ProgramDetail = { _, _ -> DETAIL }
        var session: UserSession? = UserSession("access", "refresh", "user", "profile")

        var favorite: suspend () -> Unit = {}
        override suspend fun toggleFavorite(action: RecordAction) = favorite()
        override suspend fun restoreSession() = restore()
        var signIn: suspend () -> LoginResult = { LoginResult.SignedIn(session!!) }
        override suspend fun login(email: String, password: String): LoginResult = signIn()
        var resend: suspend () -> MfaChallenge = { CHALLENGE }
        override suspend fun resendCode(challenge: MfaChallenge) = resend()
        var verify: suspend () -> Unit = {}
        override suspend fun verifyCode(challenge: MfaChallenge, code: String): UserSession {
            verify()
            return UserSession("access", "refresh", "user", "profile").also { session = it }
        }
        override fun currentSession() = session
        override suspend fun loadHome() = home()
        override suspend fun loadPage(url: String) = page(url)
        override suspend fun fetchProgramDetail(id: String, kind: DetailKind) = detail(id, kind)
        var lists: suspend (ListsOf) -> DetailLists = { throw UnsupportedOperationException("detailLists") }
        override suspend fun detailLists(of: ListsOf) = lists(of)
        var button: suspend (String) -> EpisodeButton? = { throw UnsupportedOperationException("episodeButton") }
        override suspend fun episodeButton(seriesId: String) = button(seriesId)
        var recordWith: suspend (RecordAction) -> Unit = {}
        override suspend fun record(action: RecordAction) = recordWith(action)
        override suspend fun profilesToPick(): Profiles? = null
        var allProfiles: suspend () -> Profiles = { Profiles(emptyList(), emptyList(), 5) }
        override suspend fun profiles() = allProfiles()
        val resolvedRecordings = mutableListOf<String>()
        var vod: suspend (String) -> PlaybackSource = { NEXT }
        override suspend fun resolveVod(vodId: String) = vod(vodId)
        var recording: (String) -> PlaybackSource = { SOURCE }
        override suspend fun resolveRecording(assetId: String): PlaybackSource {
            resolvedRecordings += assetId
            return recording(assetId)
        }
        val saved = mutableListOf<String>()
        override suspend fun savePlaybackPosition(key: String, positionMs: Long) {
            saved += "save $key $positionMs"
        }
        override suspend fun reportProgress(source: PlaybackSource, positionMs: Long, durationMs: Long) {
            saved += "report $positionMs"
        }
        override suspend fun logout() {
            session = null
        }
    }

    private companion object {
        // Never reached by these tests: nothing listens there.
        val CHECKER = UpdateChecker("0", "mobile", "http://127.0.0.1:9/")
        val APK = ByteArray(50_000) { (it * 31).toByte() }
        // Any repository call a test did not plan for fails it.
        val UNEXPECTED = Proxy.newProxyInstance(
            MolotovRepository::class.java.classLoader,
            arrayOf(MolotovRepository::class.java),
        ) { _, method, _ -> throw UnsupportedOperationException(method.name) } as MolotovRepository

        val HOME = ContentPage("Accueil", emptyList())
        val CHALLENGE = MfaChallenge("token", "Code", null, "Code", "code", 6, "Valider", "u", emptyMap(), null, null)
        // A page with a programme now on a channel, as the backend tags it.
        val ON_AIR = ContentPage(
            "Accueil",
            listOf(ContentRail("live", "En direct", listOf(ContentCard("l1", "Journal", null, false, "12", null, null, null, tag = CardTag("DIRECT", null))))),
        )
        val CARD = ContentCard("c1", "Show", null, false, null, "VOD_1", null, null)
        val OF = ListsOf("100001", "1_1", null)
        val EPISODE = ContentCard("e1", "S1 E1", null, false, null, "VOD_5", null, null)
        val DETAIL = ProgramDetail(
            title = "Show", subtitle = null, synopsis = null, posterUrl = null, genre = null, year = null,
            classification = null, credits = null, tags = emptyList(), channelId = null, vodId = "VOD_1",
            isLive = false,
        )
        val SOURCE = PlaybackSource(
            manifestUrl = "https://example.invalid/a.mpd",
            drm = DrmSpec.None,
            isLive = false,
            upNext = UpNext(60, 10, "Next", null, "Commence dans %s", "Regarder", "Générique", "VOD_2"),
            originVodId = "VOD_1",
        )
        val NEXT = PlaybackSource(manifestUrl = "https://example.invalid/b.mpd", drm = DrmSpec.None, isLive = false, originVodId = "VOD_2")
    }
}
