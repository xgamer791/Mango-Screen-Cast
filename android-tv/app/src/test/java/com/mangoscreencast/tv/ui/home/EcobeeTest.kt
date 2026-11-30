package com.mangoscreencast.tv.ui.home

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * ecobee's thermostat answer (its API's shape: tenths of a degree Fahrenheit, a week's schedule in half hours from
 * Monday, events, sensors' capabilities), read as the ecobee widget and page show it; and the changes they send.
 */
class EcobeeTest {
    /** Sunday 29 November 2026, 6:05 PM at the thermostat: heating to 70 in Auto, held until 10 PM. */
    private fun answer(
        status: String = "heatPump,fan",
        mode: String = "auto",
        events: JSONArray = JSONArray().put(JSONObject()
            .put("type", "hold").put("running", true).put("holdClimateRef", "")
            .put("endDate", "2026-11-29").put("endTime", "22:00:00")),
    ): String {
        // Sleep until 6 AM, Home until 10 PM, every day.
        val day = JSONArray((0 until 48).map { if (it in 12 until 44) "home" else "sleep" })
        val week = JSONArray((0 until 7).map { day })
        return JSONObject()
            .put("status", JSONObject().put("code", 0).put("message", ""))
            .put("thermostatList", JSONArray().put(JSONObject()
                .put("identifier", "411931234567")
                .put("name", "Home")
                .put("thermostatTime", "2026-11-29 18:05:33")
                .put("equipmentStatus", status)
                .put("settings", JSONObject()
                    .put("hvacMode", mode).put("heatRangeLow", 450).put("heatRangeHigh", 790)
                    .put("coolRangeLow", 650).put("coolRangeHigh", 920).put("heatCoolMinDelta", 50).put("holdAction", "nextPeriod"))
                .put("runtime", JSONObject()
                    .put("connected", true).put("actualTemperature", 731).put("actualHumidity", 45)
                    .put("desiredHeat", 700).put("desiredCool", 760))
                .put("events", events)
                .put("program", JSONObject()
                    .put("currentClimateRef", "home")
                    .put("climates", JSONArray()
                        .put(JSONObject().put("climateRef", "away").put("name", "Away"))
                        .put(JSONObject().put("climateRef", "home").put("name", "Home"))
                        .put(JSONObject().put("climateRef", "sleep").put("name", "Sleep")))
                    .put("schedule", week))
                .put("remoteSensors", JSONArray()
                    .put(sensor("Bedroom", "ecobee3_remote_sensor", "720", "false"))
                    .put(sensor("Home", "thermostat", "731", "true"))
                    .put(sensor("Garage", "monitor_sensor", "unknown", null)))
                .put("weather", JSONObject().put("forecasts", JSONArray().put(JSONObject().put("temperature", 641).put("condition", "mostly cloudy"))))))
            .toString()
    }

    private fun sensor(name: String, type: String, temperature: String, occupied: String?) = JSONObject()
        .put("name", name).put("type", type)
        .put("capability", JSONArray().put(JSONObject().put("type", "temperature").put("value", temperature)).apply {
            if (occupied != null) put(JSONObject().put("type", "occupancy").put("value", occupied))
        })

    @Test
    fun readsTheThermostatNow() {
        val t = Ecobee.parse(answer())!!
        assertEquals("Home", t.name)
        assertEquals(73, t.temperature)
        assertEquals(45, t.humidity)
        assertEquals(70, t.heat)
        assertEquals(76, t.cool)
        assertEquals(Ecobee.Mode.AUTO, t.mode)
        assertEquals(Ecobee.Running.HEATING, t.running)
        assertEquals("Heating to 70°", t.doing)
        assertEquals(64, t.outside)
        assertEquals("Mostly Cloudy", t.outsideWords)
        assertEquals(5, t.gap)
    }

    @Test
    fun theHoldAndWhatsNextInTheSchedule() {
        val t = Ecobee.parse(answer())!!
        assertEquals("Hold", t.hold)
        assertEquals("10:00 PM", t.holdUntil)
        assertEquals("Hold until 10:00 PM", t.comfortWords)
        assertEquals("sleep", t.next?.ref)
        assertEquals("10:00 PM", t.nextAt)
        val scheduled = Ecobee.parse(answer(events = JSONArray()))!!
        assertNull(scheduled.hold)
        assertEquals("Home", scheduled.comfortWords)
    }

    @Test
    fun roomsTheThermostatFirstAndOnlyThoseWithSomethingToSay() {
        val t = Ecobee.parse(answer())!!
        assertEquals(listOf(Ecobee.Sensor("Home", 73, true), Ecobee.Sensor("Bedroom", 72, false)), t.sensors)
    }

    @Test
    fun whatItsDoingInWords() {
        assertEquals("Cooling to 76°", Ecobee.parse(answer(status = "compCool1,fan"))!!.doing)
        assertEquals("Auto 70–76°", Ecobee.parse(answer(status = ""))!!.doing)
        assertEquals("Heat 70°", Ecobee.parse(answer(status = "", mode = "heat"))!!.doing)
        assertEquals("Off", Ecobee.parse(answer(status = "", mode = "off"))!!.doing)
        assertEquals(Ecobee.Running.FAN, Ecobee.running("fan"))
        assertEquals(Ecobee.Running.HEATING, Ecobee.running("auxHeat1"))
    }

    @Test
    fun aHoldSentAsEcobeeHoldsAChange() {
        val t = Ecobee.parse(answer())!!
        val body = JSONObject(Ecobee.holdBody(t, 72, 78))
        assertEquals("411931234567", body.getJSONObject("selection").getString("selectionMatch"))
        val function = body.getJSONArray("functions").getJSONObject(0)
        assertEquals("setHold", function.getString("type"))
        val params = function.getJSONObject("params")
        assertEquals("nextTransition", params.getString("holdType"))
        assertEquals(720, params.getInt("heatHoldTemp"))
        assertEquals(780, params.getInt("coolHoldTemp"))
        assertEquals("away", JSONObject(Ecobee.comfortBody(t, "away")).getJSONArray("functions").getJSONObject(0).getJSONObject("params").getString("holdClimateRef"))
        assertEquals("cool", JSONObject(Ecobee.modeBody(t, Ecobee.Mode.COOL)).getJSONObject("thermostat").getJSONObject("settings").getString("hvacMode"))
        assertEquals("resumeProgram", JSONObject(Ecobee.resumeBody(t)).getJSONArray("functions").getJSONObject(0).getString("type"))
    }

    @Test
    fun inAutoTheOtherIsPushedToKeepTheGap() {
        val t = Ecobee.parse(answer())!!
        assertEquals(73 to 78, Ecobee.moved(t, 70, 76, movingHeat = true, value = 73))
        assertEquals(69 to 74, Ecobee.moved(t, 70, 76, movingHeat = false, value = 74))
        assertEquals(79 to 84, Ecobee.moved(t, 70, 76, movingHeat = true, value = 95))
    }
}
