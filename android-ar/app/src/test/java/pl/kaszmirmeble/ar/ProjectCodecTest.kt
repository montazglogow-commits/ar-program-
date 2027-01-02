package pl.kaszmirmeble.ar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ProjectCodecTest {

    private fun sampleItem(id: String = "m_1", name: String = "Kowalski", token: String = "KM1|typ=kuchnia|wA=3000") =
        SavedMeasurement(
            id = id,
            date = "2027-01-02 10:00",
            name = name,
            kind = "Kuchnia",
            layout = "L",
            wallsMm = listOf(3000, 2000),
            netMm = 4400,
            anglesDeg = listOf(90.5),
            heightMm = 2570,
            depthMm = 580,
            decorLabel = "Kaszmir",
            decorCode = "5981_BS",
            ledLabel = "LED 3K",
            drcSummary = "A: 5 mod.",
            priceRange = "18 400 – 21 300 zł",
            token = token,
            rawPointsMm = listOf(listOf(0, 0, 0), listOf(3000, 0, 0), listOf(3000, 0, 2000)),
            manualWallsMm = mapOf(0 to 3050),
            curvatures = listOf(CurvatureMeasurement(0, 12, 1500, 50)),
            controlSummary = "zgodny",
            ceilingMm = 2600,
            photoPath = "/data/photos/m_1.jpg",
            isWardrobe = false,
            heightIdx = -1,
            depthIdx = -1,
            decorIdx = 0,
            ledIdx = 1,
            interiorSign = 1,
            customHeightMm = 2570,
            customDepthMm = 580
        )

    @Test fun km1FromApp() {
        val p = ProjectCodec.parseProject(
            "KM1|src=ar_apk_v25|typ=kuchnia|uklad=L|wA=3000|wB=2000|net=4400|h=2600|d=600" +
                "|decor=5981_BS|led=3000K|ang=90.5|gap=5|odch=5|korekt=A:3050|krzyw=A:12@1500|sufit=2630|hsrc=ar"
        )
        assertEquals(listOf(3000, 2000), p.wallsMm)
        assertEquals(90.5, p.anglesDeg.single(), 0.001)
        assertEquals(2600, p.heightMm)
        assertEquals(600, p.depthMm)
        assertEquals("5981_BS", p.decorCode)
        assertEquals(mapOf(0 to 3050), p.manualWallsMm)
        assertEquals(12, p.curvatures.single().deviationMm)
        assertEquals(2630, p.ceilingMm)
        assertEquals("L", p.layout)
    }

    @Test fun km1InsideWhatsAppMessage() {
        val msg = "Dzień dobry, wymiary poniżej\nKM1|typ=szafa|uklad=I|wA=2400|h=2800|d=650|decor=0164_PE|led=brak\nPozdrawiam"
        val p = ProjectCodec.parseProject(msg)
        assertTrue(p.isWardrobe)
        assertEquals(listOf(2400), p.wallsMm)
        assertEquals(2800, p.heightMm)
    }

    @Test fun km1FromWebsiteHasNoDimensions() {
        try {
            ProjectCodec.parseProject("KM1|typ=kuchnia|miasto=Lubin|dekor=Kaszmir")
            fail("Powinien zgłosić brak wymiarów")
        } catch (e: ProjectCodec.ImportException) {
            assertTrue(e.message!!.contains("nie zawiera wymiarów"))
        }
    }

    @Test fun jsonPolishFieldsMm() {
        val p = ProjectCodec.parseProject(
            """{"nazwa":"Nowak","typ":"kuchnia","scianyMm":[3200,2100],"wysokoscMm":2600,
               "glebokoscMm":600,"dekor":"U638_ST9","led":"4000K","katy":[89.8],"miasto":"Lubin"}"""
        )
        assertEquals("Nowak", p.name)
        assertEquals(listOf(3200, 2100), p.wallsMm)
        assertEquals(89.8, p.anglesDeg.single(), 0.001)
        assertEquals("Lubin", p.city)
    }

    @Test fun jsonSketchCm() {
        val p = ProjectCodec.parseProject(
            """{"typ":"szafa","sciany":[240,180],"wysokosc":260,"glebokosc":60}"""
        )
        assertEquals(listOf(2400, 1800), p.wallsMm)
        assertEquals(2600, p.heightMm)
        assertEquals(600, p.depthMm)
        assertTrue(p.warnings.any { it.contains("centymetr") })
    }

    @Test fun jsonUnitsAndObjectWalls() {
        val p = ProjectCodec.parseProject(
            """{"walls":{"A":"3,05 m","B":"210 cm"},"height":"260 cm","depth":"600mm"}"""
        )
        assertEquals(listOf(3050, 2100), p.wallsMm)
        assertEquals(2600, p.heightMm)
        assertEquals(600, p.depthMm)
    }

    @Test fun jsonWithTokenOnly() {
        val p = ProjectCodec.parseProject(
            """{"nazwa":"Zieliński","token":"KM1|typ=kuchnia|wA=3000|wB=2000|h=2400|d=550"}"""
        )
        assertEquals("Zieliński", p.name)
        assertEquals(listOf(3000, 2000), p.wallsMm)
        assertEquals(550, p.depthMm)
    }

    @Test fun backupFileRejectedAsProject() {
        val backup = ProjectCodec.exportBackupJson(listOf(sampleItem()), "2027-01-02 10:00")
        try {
            ProjectCodec.parseProject(backup)
            fail("Kopia zapasowa nie jest projektem")
        } catch (e: ProjectCodec.ImportException) {
            assertTrue(e.message!!.contains("kopia zapasowa"))
        }
    }

    @Test fun tokenRoundTrip() {
        val token = ProjectCodec.buildToken(
            source = "ar_apk_v26",
            isWardrobe = false,
            wallsMm = listOf(3000, 2000),
            netMm = 4400,
            heightMm = 2600,
            depthMm = 600,
            decorCode = "5981_BS",
            ledToken = "3000K",
            anglesDeg = listOf(95.0),
            manualWallsMm = mapOf(1 to 2050),
            curvatures = listOf(CurvatureMeasurement(0, -8, 1000, 33)),
            ceilingMm = null
        )
        assertTrue(token.startsWith("KM1|src=ar_apk_v26|typ=kuchnia|uklad=L|wA=3000|wB=2000|net=4400|h=2600|d=600"))
        val p = ProjectCodec.parseKm1(token)
        assertEquals(listOf(3000, 2000), p.wallsMm)
        assertEquals(95.0, p.anglesDeg.single(), 0.001)
        assertEquals(mapOf(1 to 2050), p.manualWallsMm)
        assertEquals(-8, p.curvatures.single().deviationMm)
    }

    @Test fun backupRoundTripWithPhotoAndCustomDims() {
        val item = sampleItem()
        val json = ProjectCodec.exportBackupJson(
            listOf(item), "2027-01-02 10:00", mapOf(item.id to "aGVsbG8=")
        )
        val backup = ProjectCodec.parseBackup(json)
        assertEquals(1, backup.items.size)
        val restored = backup.items.single()
        assertEquals(item.name, restored.name)
        assertEquals(item.wallsMm, restored.wallsMm)
        assertEquals(item.manualWallsMm, restored.manualWallsMm)
        assertEquals(item.curvatures, restored.curvatures)
        assertEquals(2570, restored.customHeightMm)
        assertEquals(580, restored.customDepthMm)
        assertEquals("", restored.photoPath) // ścieżka z innego telefonu nie wraca
        assertEquals("aGVsbG8=", backup.photoBase64ById[item.id])
    }

    @Test fun backupMergeSkipsDuplicatesAndRemapsClash() {
        val existing = listOf(sampleItem(id = "m_1"))
        val same = sampleItem(id = "m_1")
        val clash = sampleItem(id = "m_1", name = "Inny klient", token = "KM1|typ=szafa|wA=1000")
        val fresh = sampleItem(id = "m_2", name = "Nowy")
        var n = 0
        val result = ProjectCodec.mergeBackup(existing, listOf(same, clash, fresh)) { "m_new_${n++}" }
        assertEquals(1, result.skippedDuplicates)
        assertEquals(2, result.added.size)
        assertEquals(3, result.merged.size)
        assertEquals("m_new_0", result.remappedIds["m_1"])
        assertTrue(result.merged.any { it.name == "Inny klient" && it.id == "m_new_0" })
    }

    @Test fun storedItemsJsonRoundTripWithNanAngle() {
        val item = sampleItem().copy(anglesDeg = listOf(Double.NaN))
        val json = ProjectCodec.itemsToJson(listOf(item))
        val parsed = JsonMini.parse(json) as List<*>
        @Suppress("UNCHECKED_CAST")
        val restored = ProjectCodec.itemFromMap(parsed.single() as Map<String, Any?>)!!
        assertTrue(restored.anglesDeg.single().isNaN())
        assertEquals(item.token, restored.token)
    }

    @Test fun pointsFromWallsAngles() {
        val pts = ProjectCodec.pointsFromWallsAngles(listOf(3000, 2000), listOf(90.0))
        assertEquals(listOf(0, 0, 0), pts[0])
        assertEquals(listOf(3000, 0, 0), pts[1])
        assertEquals(3000, pts[2][0])
        assertEquals(2000, pts[2][2])
    }

    @Test fun polishDecimalAngleAndCeilingCm() {
        val p = ProjectCodec.parseProject(
            "KM1|typ=kuchnia|wA=3000|wB=2000|h=2600|d=600|ang=90,5|sufit=263|korekt=A:305|krzyw=A:12@1500,A:12@1500,A:9@9999"
        )
        assertEquals(90.5, p.anglesDeg.single(), 0.001)
        assertEquals(2630, p.ceilingMm)
        assertEquals(mapOf(0 to 3050), p.manualWallsMm)
        // Duplikat i punkt poza ścianą odrzucone, procent policzony z długości.
        assertEquals(1, p.curvatures.size)
        assertEquals(50, p.curvatures.single().percent)
        assertTrue(p.warnings.any { it.contains("centymetr") })
    }

    @Test fun jsonStrictAndDeepNestingRejected() {
        for (bad in listOf(
            """{"scianyMm":[3000,],"wysokoscMm":2600}""",
            """{"scianyMm":[01,2000]}""",
            """{"scianyMm":[1e999,2000]}""",
            "[".repeat(200) + "]".repeat(200)
        )) {
            try {
                ProjectCodec.parseProject(bad)
                fail("Powinien odrzucić błędny JSON")
            } catch (e: ProjectCodec.ImportException) {
                assertTrue(e.message!!.isNotBlank())
            }
        }
    }

    @Test fun invalidInputsGivePolishErrors() {
        for (bad in listOf("", "hello", "{nie json", """{"scianyMm":[10]}""", """{"scianyMm":[3000,2000,1000,500]}""")) {
            try {
                ProjectCodec.parseProject(bad)
                fail("Powinien odrzucić: $bad")
            } catch (e: ProjectCodec.ImportException) {
                assertTrue(e.message!!.isNotBlank())
            }
        }
    }
}
