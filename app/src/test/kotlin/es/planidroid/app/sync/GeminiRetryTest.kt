package es.planidroid.app.sync

import org.junit.Assert.*
import org.junit.Test

class GeminiRetryTest {
    @Test fun credentialsAndExhaustedQuotaDoNotTriggerAnotherRequest() {
        for(code in listOf(401,403,429)){
            assertEquals(GeminiRecovery.NONE,geminiHttpFailure(code,null).recovery)
        }
        assertEquals(GeminiRecovery.NONE,geminiHttpFailure(429,"80").recovery)
    }

    @Test fun briefRateLimitPreservesServerDelay() {
        val failure=geminiHttpFailure(429,"3")
        assertEquals(GeminiRecovery.RETRY,failure.recovery)
        assertEquals(3000L,failure.waitMillis)
    }

    @Test fun missingOrOverloadedModelCanSwitchWithoutRetryingInvalidCredentials() {
        assertEquals(GeminiRecovery.DISCOVER,geminiHttpFailure(404,null).recovery)
        assertEquals(GeminiRecovery.ALTERNATE,geminiHttpFailure(503,null).recovery)
        assertEquals(GeminiRecovery.RETRY,geminiHttpFailure(504,null).recovery)
        assertEquals(GeminiRecovery.COMPATIBILITY,geminiHttpFailure(400,null).recovery)
    }
    @Test fun retryInfoAndHttpDatesRespectTheServerDelay(){
        val now=java.time.Instant.parse("2026-11-28T12:00:00Z")
        assertEquals(1500L,geminiHttpFailure(429,null,"1.5s").waitMillis)
        assertEquals(2000L,geminiHttpFailure(429,"Sat, 28 Nov 2026 12:00:02 GMT",now=now).waitMillis)
        assertEquals(GeminiRecovery.NONE,geminiHttpFailure(503,"20",now=now).recovery)
        assertEquals(GeminiRecovery.NONE,geminiHttpFailure(400,null,errorReason="API_KEY_INVALID").recovery)
    }

    @Test fun discoveryRejectsPreviewAndSpecializedModelsAndKeepsOnlyAStableFlash(){
        val models=listOf("models/gemini-4.0-flash-preview","models/gemini-3.9-flash-image",
            "models/gemini-3.9-flash-live","models/gemini-3.8-flash","models/gemini-3.5-flash-lite")
        assertEquals("gemini-3.5-flash-lite",geminiFlashModel(models,setOf("gemini-3.8-flash")))
        var now=100L
        val selection=GeminiModelPreference{now}
        selection.success("gemini-3.8-flash")
        assertEquals("gemini-3.8-flash",selection.preferred())
        now+=10*60_000L
        assertNull(selection.preferred())
    }
}
