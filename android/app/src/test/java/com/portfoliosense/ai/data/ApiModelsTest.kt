package com.portfoliosense.ai.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class ApiModelsTest {

    private val json = PortfolioApi.DefaultJson

    @Test
    fun decodesCompleteJobPayloadFromBackend() {
        val body = """
            {"job_id":"abc","status":"complete","error":null,"result":{
              "provider":"anthropic","tickers":["INFY"],"sentiment_score":64,"confidence_score":81,
              "logic_breakdown":"x","data_verifier":["PAN redacted"],"suggested_move":"Hold",
              "holdings":[{"name":"INFY","instrument_type":"stock","quantity":25,"isin":null,
                           "category":null,"invested_value":2500.5,"current_value":3100,"source":"a.xlsx"}],
              "portfolio_diagnosis":"ok","risk_flags":["IT heavy"],
              "top_actions":[{"ticker":"INFY","action":"BUY","reason":"r","priority":"high"}],
              "future_field":123}}
        """.trimIndent()
        val status = json.decodeFromString(JobStatusResponse.serializer(), body)
        val r = status.result!!
        assertEquals("complete", status.status)
        assertEquals(64, r.sentimentScore)
        assertEquals(2500.5, r.holdings.single().investedValue!!, 0.0)
        assertNull(r.holdings.single().isin)
        assertEquals("high", r.topActions.single().priority)
    }

    @Test
    fun decodesQueuedStatusAndUploadResponse() {
        val s = json.decodeFromString(JobStatusResponse.serializer(), """{"job_id":"j","status":"in_progress","result":null}""")
        assertNull(s.result)
        val u = json.decodeFromString(UploadResponse.serializer(), """{"job_id":"j","status":"queued","file_count":2,"filenames":["a.pdf","b.xlsx"]}""")
        assertEquals(2, u.fileCount)
    }

    @Test
    fun endpointBuildsEncodedPaths() {
        assertEquals("http://10.0.2.2:8000/analyze", PortfolioApi.endpoint("http://10.0.2.2:8000/", "analyze").toString())
        assertEquals("https://x.example/api/jobs/a%20b", PortfolioApi.endpoint("https://x.example/api", "jobs", "a b").toString())
        assertThrows(ApiException::class.java) { PortfolioApi.endpoint("not a url", "analyze") }
    }
}
