package com.fingerprintiq

import org.json.JSONObject

/**
 * The answer to [FingerprintIQ.identify]. With "Only the IDs" on your key, only the first three fields and
 * [sealedResult] arrive. A field that is missing, or that has another type than expected, is null.
 */
public class Visit internal constructor(
    /** The answer as it arrived. New fields appear here before this class knows them. */
    public val json: JSONObject,
) {
    /** Send it to your server, which reads the visit with `GET /v1/events/:requestId`. */
    public val requestId: String = requireNotNull(json.text("requestId"))
    public val visitorId: String = requireNotNull(json.text("visitorId"))

    /** Milliseconds since 1970, like every time here. */
    public val timestamp: Long = requireNotNull(json.number("timestamp")).toLong()

    public val identity: Identity? = json.optJSONObject("identity")?.let(::Identity)
    public val verdicts: Verdicts? = json.optJSONObject("verdicts")?.let(::Verdicts)

    /** What the rules in your dashboard decided. Null when none matched. */
    public val decision: Decision? = json.optJSONObject("decision")?.let(::Decision)
    public val botProbability: Double? = json.number("botProbability")?.toDouble()
    public val suspectScore: Double? = json.number("suspectScore")?.toDouble()

    /** The points behind [suspectScore], such as `{vpn=10.0}`. */
    public val suspectReasons: Map<String, Double>? = json.optJSONObject("suspectReasons")?.numbers()
    public val riskFactors: List<String>? = json.texts("riskFactors")

    /** How complete the visit is. For the match see [Identity.confidence]. */
    public val confidence: Double? = json.number("confidence")?.toDouble()
    public val visitCount: Int? = json.number("visitCount")?.toInt()
    public val firstSeenAt: Long? = json.number("firstSeenAt")?.toLong()

    /** Null on the first visit. */
    public val lastSeenAt: Long? = json.number("lastSeenAt")?.toLong()
    public val ip: String? = json.text("ip")

    /** Where the IP address is. */
    public val ipLocation: Location? = json.optJSONObject("ipLocation")?.let(::Location)

    /** The whole visit, encrypted for your server. */
    public val sealedResult: String? = json.text("sealedResult")

    internal val visitorToken: String? = json.text("visitorToken")

    public class Identity internal constructor(json: JSONObject) {
        /** How the visitor was recognised: `token`, `exact`, `fuzzy` or `new`. */
        public val method: String? = json.text("method")

        /** How sure we are that [visitorId] is the right one, 0 to 1. */
        public val confidence: Double? = json.number("confidence")?.toDouble()
    }

    public class Verdicts internal constructor(json: JSONObject) {
        public val bot: Bot? = json.optJSONObject("bot")?.let(::Bot)
        public val app: App? = json.optJSONObject("app")?.let(::App)
        public val vpn: Verdict? = json.optJSONObject("vpn")?.let(::Verdict)
        public val tor: Verdict? = json.optJSONObject("tor")?.let(::Verdict)
        public val proxy: Verdict? = json.optJSONObject("proxy")?.let(::Verdict)

        /** iCloud Private Relay. Not counted as a VPN. */
        public val relay: Verdict? = json.optJSONObject("relay")?.let(::Verdict)
        public val tampering: Verdict? = json.optJSONObject("tampering")?.let(::Verdict)

        /** Far more visits than a person makes. */
        public val highActivity: Verdict? = json.optJSONObject("highActivity")?.let(::Verdict)
        public val ipBlocklist: Verdict? = json.optJSONObject("ipBlocklist")?.let(::Verdict)
    }

    public class Verdict internal constructor(json: JSONObject) {
        public val result: Boolean? = json.flag("result")
    }

    public class Bot internal constructor(json: JSONObject) {
        public val result: Boolean? = json.flag("result")

        /** 0 to 1. */
        public val probability: Double? = json.number("probability")?.toDouble()
    }

    public class App internal constructor(json: JSONObject) {
        public val emulator: Boolean? = json.flag("emulator")
        public val rooted: Boolean? = json.flag("rooted")
        public val hooked: Boolean? = json.flag("hooked")
        public val debugger: Boolean? = json.flag("debugger")
    }

    public class Decision internal constructor(json: JSONObject) {
        /** The strictest action among your matching rules: `allow`, `flag`, `challenge` or `block`. */
        public val action: String? = json.text("action")
        public val ruleId: String? = json.text("ruleId")
        public val ruleName: String? = json.text("ruleName")
        public val reasons: List<String>? = json.texts("reasons")
    }

    public class Location internal constructor(json: JSONObject) {
        public val country: String? = json.text("country")
        public val region: String? = json.text("region")
        public val city: String? = json.text("city")
        public val latitude: Double? = json.number("latitude")?.toDouble()
        public val longitude: Double? = json.number("longitude")?.toDouble()
    }
}

private fun JSONObject.text(name: String) = opt(name) as? String

private fun JSONObject.flag(name: String) = opt(name) as? Boolean

private fun JSONObject.number(name: String) = opt(name) as? Number

private fun JSONObject.texts(name: String): List<String>? =
    optJSONArray(name)?.let { array -> (0 until array.length()).mapNotNull { array.opt(it) as? String } }

private fun JSONObject.numbers(): Map<String, Double> =
    keys().asSequence().mapNotNull { name -> number(name)?.let { name to it.toDouble() } }.toMap()
