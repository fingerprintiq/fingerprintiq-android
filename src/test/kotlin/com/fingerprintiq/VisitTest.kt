package com.fingerprintiq

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class VisitTest {
    @Test
    fun `reads a full answer`() {
        val visit = Visit(
            JSONObject(
                """
                {
                  "requestId": "req_1", "visitorId": "iq_1", "timestamp": 1798396800000,
                  "identity": {"method": "token", "confidence": 0.99, "lowEntropy": false},
                  "confidence": 0.99, "botProbability": 0, "suspectScore": 25, "suspectReasons": {"vpn": 10, "datacenter": 15},
                  "visitCount": 3, "firstSeenAt": 1798300000000, "lastSeenAt": 1798390000000, "riskFactors": ["vpn_detected"],
                  "decision": {"action": "block", "ruleId": "r1", "ruleName": "No VPN", "reasons": ["VPN"]},
                  "verdicts": {
                    "bot": {"result": false, "probability": 0.02}, "vpn": {"result": true, "confidence": 0.8}, "tor": {"result": false},
                    "app": {"emulator": false, "rooted": true, "hooked": false, "debugger": false}
                  },
                  "ip": "203.0.113.7",
                  "ipLocation": {"country": "DE", "city": "Berlin", "region": "Berlin", "latitude": 52.5, "longitude": 13},
                  "sealedResult": "c2VhbGVk", "somethingNew": {"a": 1}
                }
                """,
            ),
        )
        assertEquals("req_1", visit.requestId)
        assertEquals("iq_1", visit.visitorId)
        assertEquals(1798396800000, visit.timestamp)
        assertEquals("token", visit.identity?.method)
        assertEquals(0.99, visit.identity?.confidence)
        assertEquals(0.0, visit.botProbability)
        assertEquals(25.0, visit.suspectScore)
        assertEquals(mapOf("vpn" to 10.0, "datacenter" to 15.0), visit.suspectReasons)
        assertEquals(3, visit.visitCount)
        assertEquals(1798390000000, visit.lastSeenAt)
        assertEquals(listOf("vpn_detected"), visit.riskFactors)
        assertEquals("block", visit.decision?.action)
        assertEquals(listOf("VPN"), visit.decision?.reasons)
        assertEquals(false, visit.verdicts?.bot?.result)
        assertEquals(0.02, visit.verdicts?.bot?.probability)
        assertEquals(true, visit.verdicts?.vpn?.result)
        assertEquals(true, visit.verdicts?.app?.rooted)
        assertNull(visit.verdicts?.relay)
        assertEquals("Berlin", visit.ipLocation?.city)
        assertEquals(13.0, visit.ipLocation?.longitude)
        assertEquals("c2VhbGVk", visit.sealedResult)
        assertEquals(1, visit.json.getJSONObject("somethingNew").getInt("a"))
    }

    @Test
    fun `reads an answer with IDs only`() {
        val visit = Visit(JSONObject(IDS_ONLY))
        assertEquals("iq_1", visit.visitorId)
        assertNull(visit.verdicts)
        assertNull(visit.decision)
        assertNull(visit.riskFactors)
    }

    @Test
    fun `a field with another type is null`() {
        val visit = Visit(
            JSONObject(
                """
                {
                  "requestId": "req_1", "visitorId": "iq_1", "timestamp": 1798396800000,
                  "identity": "new", "botProbability": "high", "suspectScore": null, "suspectReasons": {"vpn": "ten", "tor": 5},
                  "visitCount": {}, "riskFactors": ["one", 2, null], "decision": null,
                  "verdicts": {"bot": {"result": "yes", "probability": []}, "vpn": true, "app": []}, "ip": 7, "ipLocation": []
                }
                """,
            ),
        )
        assertNull(visit.identity)
        assertNull(visit.botProbability)
        assertNull(visit.suspectScore)
        assertEquals(mapOf("tor" to 5.0), visit.suspectReasons)
        assertNull(visit.visitCount)
        assertEquals(listOf("one"), visit.riskFactors)
        assertNull(visit.decision)
        assertNull(visit.verdicts?.bot?.result)
        assertNull(visit.verdicts?.bot?.probability)
        assertNull(visit.verdicts?.vpn)
        assertNull(visit.verdicts?.app)
        assertNull(visit.ip)
        assertNull(visit.ipLocation)
    }

    @Test
    fun `needs the IDs`() {
        for (answer in listOf("{}", """{"requestId":"req_1","timestamp":1}""", """{"requestId":1,"visitorId":"iq_1","timestamp":1}""")) {
            assertThrows(IllegalArgumentException::class.java) { Visit(JSONObject(answer)) }
        }
    }
}
