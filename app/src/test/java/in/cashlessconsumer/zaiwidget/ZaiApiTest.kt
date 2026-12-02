package `in`.cashlessconsumer.zaiwidget

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ZaiApiTest {

    private val now = 1_700_000_000_000L

    private fun parse(json: String): Snapshot =
        ZaiApi.parseSnapshot(JSONObject(json), Resets(emptyList(), emptyList()), now)

    /** Live V3 credits plan payload (z.ai, since 2026-07-24). */
    private val creditsPlan = """
        {"code":200,"msg":"Operation successful","data":{"limits":[
          {"type":"CREDIT_LIMIT","unit":3,"number":5,"usage":2000,"currentValue":71,"remaining":1929,"percentage":3,"nextResetTime":1786073946574},
          {"type":"CREDIT_LIMIT","unit":6,"number":1,"usage":10000,"currentValue":2005,"remaining":7994,"percentage":20,"nextResetTime":1787210351998}
        ],"level":"lite"},"success":true}
    """.trimIndent()

    @Test
    fun `parses credit limits with absolute amounts and weekly window`() {
        val s = parse(creditsPlan)
        assertEquals("lite", s.quota.level)
        assertEquals(2, s.quota.limits.size)

        val five = s.quota.limits[0]
        assertEquals("CREDIT_LIMIT", five.type)
        assertEquals(5.0, five.windowHours!!, 1e-9)
        assertEquals(71.0, five.used!!, 1e-9)
        assertEquals(2000.0, five.total!!, 1e-9)
        assertEquals(3, five.percentage)

        val week = s.quota.limits[1]
        assertEquals(168.0, week.windowHours!!, 1e-9)
        assertEquals(20, week.percentage)

        val v = Runway.view(s)
        assertEquals("5h", v.primaryLabel)
        assertEquals(3, v.five!!.pct)
        assertEquals(20, v.week!!.pct)
        assertEquals(2005.0, v.week!!.used!!, 1e-9)
        assertEquals(10000.0, v.week!!.total!!, 1e-9)
    }

    @Test
    fun `derives percentage from currentValue and usage when absent`() {
        val s = parse(
            """
            {"code":200,"success":true,"data":{"limits":[
              {"type":"CREDIT_LIMIT","unit":3,"number":5,"usage":2000,"currentValue":500,"remaining":1500},
              {"type":"CREDIT_LIMIT","unit":6,"number":1,"usage":10000,"currentValue":1000,"remaining":9000}
            ],"level":"pro"}}
            """.trimIndent(),
        )
        assertEquals(25, s.quota.limits[0].percentage)
        assertEquals(10, s.quota.limits[1].percentage)
    }

    @Test
    fun `derives total from used plus remaining when usage is absent`() {
        val s = parse(
            """
            {"code":200,"message":"success","data":[
              {"type":"CREDIT_LIMIT","unit":3,"number":5,"currentValue":100,"remaining":1900},
              {"type":"CREDIT_LIMIT","unit":6,"number":1,"currentValue":100,"remaining":9900}
            ]}
            """.trimIndent(),
        )
        assertEquals(2, s.quota.limits.size)
        assertEquals(2000.0, s.quota.limits[0].total!!, 1e-9)
        assertEquals(5, s.quota.limits[0].percentage)
        assertEquals(10000.0, s.quota.limits[1].total!!, 1e-9)
        assertEquals(1, s.quota.limits[1].percentage)
    }

    @Test
    fun `legacy TOKENS_LIMIT rows still parse`() {
        val s = parse(
            """
            {"success":true,"data":{"limits":[
              {"type":"TOKENS_LIMIT","unit":3,"number":5,"percentage":47,"nextResetTime":${now + 133 * 60_000}},
              {"type":"TOKENS_LIMIT","unit":6,"number":1,"percentage":12,"nextResetTime":${now + 6 * 86_400_000L}},
              {"type":"TIME_LIMIT","unit":5,"number":1,"percentage":38}
            ]}}
            """.trimIndent(),
        )
        val v = Runway.view(s)
        assertEquals(47, v.five!!.pct)
        assertEquals(12, v.week!!.pct)
        assertEquals(38, v.toolsPct)
        assertEquals(168.0, v.week!!.hours, 1e-9)
    }

    @Test
    fun `empty data means no active window, not a crash`() {
        val s = parse("""{"code":200,"msg":"Operation successful","data":{},"success":true}""")
        assertEquals(0, s.quota.limits.size)
        val v = Runway.view(s)
        assertNull(v.five)
        assertNull(v.week)
        assertNull(v.primary)
    }

    @Test
    fun `unit may arrive as a string`() {
        val s = parse(
            """
            {"code":200,"success":true,"data":{"limits":[
              {"type":"CREDIT_LIMIT","unit":"3","number":"5","usage":2000,"currentValue":100,"percentage":5}
            ]}}
            """.trimIndent(),
        )
        assertEquals(1, s.quota.limits.size)
        assertEquals(5.0, s.quota.limits[0].windowHours!!, 1e-9)
    }

    @Test
    fun `reset packs tolerate alternate field spellings`() {
        val r = ZaiApi.resetsFrom(
            JSONObject(
                """
                {"success":true,"data":{
                  "fiveHourResets":[{"available":true,"expireTime":"2026-12-07 15:59:59"}],
                  "weeklyResets":[{"available":true,"expireTime":"2026-12-08 15:59:59"},{"available":false,"expireTime":"2026-12-09 15:59:59"}]
                }}
                """.trimIndent(),
            ),
        )
        assertEquals(1, r.fiveHourResets.size)
        assertEquals(2, r.weekResets.size)
        assertEquals(1, r.weekResets.count { it.available })
    }
}
