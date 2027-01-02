package code.name.monkey.retromusic.service.djia

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LlmEngineTest {

    @Test
    fun `mock engine initializes to ready`() = runBlocking {
        val engine = LlmEngine.MockEngine()
        assertEquals(LlmEngine.State.IDLE, engine.state)
        val result = engine.initialize()
        assertTrue(result)
        assertEquals(LlmEngine.State.READY, engine.state)
    }

    @Test
    fun `mock engine generates default response`() = runBlocking {
        val engine = LlmEngine.MockEngine(defaultResponse = "Hello world")
        engine.initialize()
        val result = engine.generate("test prompt")
        assertEquals("Hello world", result.text)
        assertEquals(LlmEngine.FinishReason.COMPLETED, result.finishReason)
        assertTrue(result.tokensUsed > 0)
    }

    @Test
    fun `mock engine generates matched response`() = runBlocking {
        val engine = LlmEngine.MockEngine(
            responses = mapOf("greeting" to "Hola!", "farewell" to "Adiós!"),
            defaultResponse = "Default"
        )
        engine.initialize()
        val result1 = engine.generate("Say greeting")
        assertEquals("Hola!", result1.text)
        val result2 = engine.generate("Say farewell")
        assertEquals("Adiós!", result2.text)
        val result3 = engine.generate("Something else")
        assertEquals("Default", result3.text)
    }

    @Test
    fun `mock engine generateJson returns text`() = runBlocking {
        val engine = LlmEngine.MockEngine(defaultResponse = "{\"key\":\"value\"}")
        engine.initialize()
        val result = engine.generateJson("Generate JSON")
        assertNotNull(result)
        assertEquals("{\"key\":\"value\"}", result)
    }

    @Test
    fun `mock engine close sets closed state`() = runBlocking {
        val engine = LlmEngine.MockEngine()
        engine.initialize()
        engine.close()
        assertEquals(LlmEngine.State.CLOSED, engine.state)
    }

    @Test
    fun `generation config has defaults`() {
        val config = LlmEngine.GenerationConfig()
        assertEquals(0.7f, config.temperature, 0.001f)
        assertEquals(256, config.maxTokens)
        assertEquals(0.9f, config.topP, 0.001f)
        assertEquals(40, config.topK)
        assertTrue(config.stopSequences.isEmpty())
    }

    @Test
    fun `generation config can be customized`() {
        val config = LlmEngine.GenerationConfig(
            temperature = 0.5f,
            maxTokens = 128,
            stopSequences = listOf("END", "STOP")
        )
        assertEquals(0.5f, config.temperature, 0.001f)
        assertEquals(128, config.maxTokens)
        assertEquals(2, config.stopSequences.size)
    }

    @Test
    fun `generation result has correct fields`() {
        val result = LlmEngine.GenerationResult(
            text = "Test",
            finishReason = LlmEngine.FinishReason.COMPLETED,
            tokensUsed = 10,
            latencyMs = 100L
        )
        assertEquals("Test", result.text)
        assertEquals(LlmEngine.FinishReason.COMPLETED, result.finishReason)
        assertEquals(10, result.tokensUsed)
        assertEquals(100L, result.latencyMs)
    }

    @Test
    fun `engine name is configurable`() {
        val engine = LlmEngine.MockEngine(engineName = "TestEngine")
        assertEquals("TestEngine", engine.engineName)
    }
}
