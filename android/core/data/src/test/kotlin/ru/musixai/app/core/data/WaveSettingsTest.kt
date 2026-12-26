package ru.musixai.app.core.data

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.musixai.app.core.database.KvEntity
import ru.musixai.app.core.network.ApiJson

/** «Настроить волну» belongs to the account: read from the synced settings, not kept apart. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WaveSettingsTest {
    private suspend fun Harness.synced(json: String) = db.mirror().putKv(KvEntity(SyncEngine.SETTINGS, json))

    @Test fun `the wave tuned on another device shows here`() = runTest {
        val h = Harness(MockWebServer().apply { start() })
        val repo = HomeRepository(h.api, h.db)
        assertEquals("mix" to null, repo.wave.first())
        h.synced("""{"theme":"dark","stream":{"familiarity":"rediscover","sound":null}}""")
        assertEquals("rediscover" to null, repo.wave.first())
        h.synced("""{"stream":{"familiarity":"favorites","sound":"calm"}}""")
        assertEquals("favorites" to "calm", repo.wave.first())
        h.close()
    }

    @Test fun `a choice made here is saved and keeps the other settings`() = runTest {
        val server = MockWebServer().apply { enqueue(MockResponse(200, body = """{"familiarity":"favorites","sound":null}""")); start() }
        val h = Harness(server)
        val repo = HomeRepository(h.api, h.db)
        h.synced("""{"theme":"dark","stream":{"familiarity":"mix","sound":"calm"}}""")
        repo.setWave("favorites", null)
        assertEquals("/api/v2/stream/settings", server.takeRequest().url.encodedPath)
        assertEquals("favorites" to null, repo.wave.first())
        assertEquals("\"dark\"", ApiJson.parseToJsonElement(h.db.mirror().kv(SyncEngine.SETTINGS)!!).jsonObject["theme"].toString())
        h.close()
    }

    @Test fun `a failed save changes nothing`() = runTest {
        val h = Harness(MockWebServer().apply { enqueue(MockResponse(400, body = "{}")); start() })
        val repo = HomeRepository(h.api, h.db)
        h.synced("""{"stream":{"familiarity":"mix","sound":"calm"}}""")
        assertTrue(runCatching { repo.setWave("favorites", null) }.isFailure)
        assertEquals("mix" to "calm", repo.wave.first())
        h.close()
    }
}
