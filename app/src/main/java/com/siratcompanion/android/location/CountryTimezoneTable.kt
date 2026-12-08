package com.siratcompanion.android.location

/**
 * One row of the coarse country bounding-box table.
 *
 * Ported 1:1 from `location/CountryTimezoneTable.ets`. `standardOffset` is in **hours**
 * (fractional where the zone is: +5.5 India, +5.75 Nepal, +9.5 South Australia,
 * −3.5 Newfoundland), and `dstRule` is applied by date in [TimezoneResolver].
 *
 * Field names match the ArkTS `CountryZone` interface.
 */
data class CountryZone(
    val code: String,
    val minLat: Double,
    val maxLat: Double,
    val minLng: Double,
    val maxLng: Double,
    val standardOffset: Double,
    val dstRule: DstRule
)

/**
 * Coarse bounding-box table, one entry per country or distinct timezone region.
 *
 * Only used as a fallback when the nearest-city lookup misses — so precision is not
 * critical, coverage is. Tested in list order; the **first** containing box wins, so
 * smaller / more-specific boxes sit before the wider ones for the same country.
 *
 * Multi-zone splits included: US (4), CA (6), RU (11), AU (5), BR (2), MX (3), ID (3).
 *
 * All 80 rows below are transcribed verbatim (values and ordering) from
 * `entry/src/main/ets/location/CountryTimezoneTable.ets`.
 */
val COUNTRY_ZONES: List<CountryZone> = listOf(
    CountryZone("GE-W", 41.50, 43.6, 40.0, 42.5, 4.0, DstRule.NONE),
    CountryZone("GE-E", 41.40, 43.6, 42.5, 46.8, 4.0, DstRule.NONE),
    CountryZone("AM", 38.8, 41.3, 43.4, 46.7, 4.0, DstRule.NONE),
    CountryZone("AZ", 38.4, 41.9, 44.8, 50.4, 4.0, DstRule.NONE),

    // ---- Middle East / Anatolia ----
    // Now reached only for points that didn't match GE / AM / AZ
    // above — i.e. genuine Turkish territory, plus the rest of
    // the Middle East.
    CountryZone("TR", 35.8, 42.1, 25.6, 44.8, 3.0, DstRule.NONE),

    CountryZone("AF", 29.3, 38.5, 60.5, 74.9, 4.5, DstRule.NONE),

    // ---- South Asia ----
    CountryZone("PK", 23.6, 37.1, 60.8, 77.9, 5.0, DstRule.NONE),
    CountryZone("NP", 26.3, 30.5, 80.0, 88.2, 5.75, DstRule.NONE),
    CountryZone("IN", 6.7, 35.5, 68.1, 97.4, 5.5, DstRule.NONE),

    CountryZone("BD", 20.6, 26.6, 88.0, 92.7, 6.0, DstRule.NONE),
    CountryZone("LK", 5.9, 9.9, 79.6, 81.9, 5.5, DstRule.NONE),

    // ---- Gulf / Arabia ----
    CountryZone("SA", 16.3, 32.2, 34.5, 55.7, 3.0, DstRule.NONE),
    CountryZone("AE", 22.6, 26.1, 51.5, 56.4, 4.0, DstRule.NONE),
    CountryZone("QA", 24.4, 26.2, 50.7, 51.7, 3.0, DstRule.NONE),
    CountryZone("KW", 28.5, 30.1, 46.5, 48.4, 3.0, DstRule.NONE),
    CountryZone("OM", 16.6, 26.4, 52.0, 59.9, 4.0, DstRule.NONE),
    CountryZone("IR", 25.0, 39.8, 44.0, 63.3, 3.5, DstRule.NONE),

    // ---- Europe ----
    CountryZone("GB", 49.9, 60.9, -8.6, 1.8, 0.0, DstRule.EU),
    CountryZone("FR", 41.3, 51.1, -5.2, 9.6, 1.0, DstRule.EU),
    CountryZone("DE", 47.2, 55.1, 5.8, 15.1, 1.0, DstRule.EU),
    CountryZone("ES", 36.0, 43.8, -9.3, 4.4, 1.0, DstRule.EU),
    CountryZone("IT", 36.6, 47.1, 6.6, 18.6, 1.0, DstRule.EU),

    // ---- Africa ----
    CountryZone("EG", 22.0, 31.7, 24.7, 36.9, 2.0, DstRule.EGYPT),
    CountryZone("MA-WS", 22.5, 28.0, -17.0, -11.5, 0.0, DstRule.MOROCCO),
    // Morocco proper
    CountryZone("MA", 20.7, 36.0, -17.2, -1.0, 1.0, DstRule.MOROCCO),
    CountryZone("NG", 4.2, 13.9, 2.6, 14.7, 1.0, DstRule.NONE),
    CountryZone("KE", -4.7, 5.1, 33.8, 41.9, 3.0, DstRule.NONE),
    CountryZone("ZA", -34.9, -22.1, 16.4, 32.9, 2.0, DstRule.NONE),

    // ---- Kazakhstan — two zones ----
    // West Kazakhstan (Aktobe, Atyrau, Oral) — UTC+5, no DST.
    // East Kazakhstan (Almaty, Astana, Shymkent, most of country) —
    // UTC+6, no DST. The split at 61°E tracks the actual boundary
    // between the two zones.
    CountryZone("KZ-W", 45.0, 55.4, 46.5, 61.0, 5.0, DstRule.NONE),
    CountryZone("KZ-E", 40.5, 55.4, 61.0, 87.3, 6.0, DstRule.NONE),

    // ---- Russia — eleven zones, west → east ----
    // Kaliningrad is the only +2 zone; small box, put it first.
    CountryZone("RU-KGD", 54.3, 55.3, 19.5, 23.0, 2.0, DstRule.NONE),
    // Moscow Time (European Russia)
    CountryZone("RU-MSK", 41.0, 82.0, 26.0, 46.0, 3.0, DstRule.NONE),
    // Samara Time (Samara, Udmurtia, Ulyanovsk)
    CountryZone("RU-SAM", 50.0, 60.0, 46.0, 56.0, 4.0, DstRule.NONE),
    // Yekaterinburg Time (Sverdlovsk, Chelyabinsk, Bashkortostan)
    CountryZone("RU-YEK", 50.0, 70.0, 56.0, 68.0, 5.0, DstRule.NONE),
    // Omsk Time
    CountryZone("RU-OMS", 53.0, 60.0, 68.0, 79.0, 6.0, DstRule.NONE),
    // Krasnoyarsk Time (Novosibirsk, Krasnoyarsk, Tomsk)
    CountryZone("RU-NOV", 50.0, 80.0, 79.0, 96.0, 7.0, DstRule.NONE),
    // Irkutsk Time
    CountryZone("RU-IRK", 50.0, 60.0, 96.0, 116.0, 8.0, DstRule.NONE),
    // Yakutsk Time (Yakutia west, Amur, Zabaykalsky)
    CountryZone("RU-YAK", 50.0, 73.0, 116.0, 140.0, 9.0, DstRule.NONE),
    // Vladivostok Time (Primorsky, Khabarovsk south)
    CountryZone("RU-VLA", 42.0, 50.0, 130.0, 142.0, 10.0, DstRule.NONE),
    // Magadan Time (Magadan, Sakhalin, Kuril)
    CountryZone("RU-MAG", 43.0, 73.0, 140.0, 160.0, 11.0, DstRule.NONE),
    // Kamchatka Time (Kamchatka, Chukotka)
    CountryZone("RU-KAM", 50.0, 72.0, 158.0, 180.0, 12.0, DstRule.NONE),

    // ---- East / Southeast Asia ----
    CountryZone("CN", 18.1, 53.6, 73.5, 134.8, 8.0, DstRule.NONE),
    CountryZone("JP", 24.0, 45.6, 122.9, 153.9, 9.0, DstRule.NONE),
    CountryZone("KR", 33.1, 38.7, 124.6, 131.9, 9.0, DstRule.NONE),

    // ---- Indonesia — three zones ----
    // WIB (Java, Sumatra) — +7
    CountryZone("ID-WIB", -11.0, 6.1, 95.0, 115.0, 7.0, DstRule.NONE),
    // WITA (Bali, Lombok, Sulawesi, Kalimantan south/east) — +8
    CountryZone("ID-WITA", -11.0, 6.1, 115.0, 127.5, 8.0, DstRule.NONE),
    // WIT (Papua, Maluku) — +9
    CountryZone("ID-WIT", -11.0, 6.1, 127.5, 141.1, 9.0, DstRule.NONE),

    CountryZone("MY", 0.8, 7.4, 99.6, 119.3, 8.0, DstRule.NONE),
    CountryZone("SG", 1.1, 1.5, 103.6, 104.1, 8.0, DstRule.NONE),
    CountryZone("TH", 5.6, 20.5, 97.3, 105.6, 7.0, DstRule.NONE),
    CountryZone("VN", 8.1, 23.4, 102.1, 109.5, 7.0, DstRule.NONE),
    CountryZone("PH", 4.5, 21.2, 116.9, 126.6, 8.0, DstRule.NONE),

    // ---- Americas — multiple zones ----
    CountryZone("US-E", 24.4, 49.4, -82.0, -66.9, -5.0, DstRule.US),
    CountryZone("US-C", 24.4, 49.4, -104.0, -82.0, -6.0, DstRule.US),
    CountryZone("US-M", 24.4, 49.4, -115.0, -104.0, -7.0, DstRule.US),
    CountryZone("US-P", 24.4, 49.4, -125.0, -115.0, -8.0, DstRule.US),

    // ---- Canada — six zones, smallest / most-specific first ----
    // Newfoundland — the only half-hour offset in North America.
    CountryZone("CA-NL", 46.5, 60.5, -60.0, -52.6, -3.5, DstRule.US),
    // Atlantic (Nova Scotia, New Brunswick, PEI)
    CountryZone("CA-ATL", 43.0, 48.5, -69.1, -59.9, -4.0, DstRule.US),
    // Eastern (Ontario, Quebec)
    CountryZone("CA-E", 41.7, 53.0, -90.0, -59.9, -5.0, DstRule.US),
    // Central (Manitoba, Saskatchewan, Nunavut east)
    CountryZone("CA-C", 48.0, 70.0, -102.0, -90.0, -6.0, DstRule.US),
    // Mountain (Alberta, Northwest Territories)
    CountryZone("CA-M", 48.0, 70.0, -120.0, -102.0, -7.0, DstRule.US),
    // Pacific (British Columbia, Yukon)
    CountryZone("CA-P", 48.0, 70.0, -141.0, -120.0, -8.0, DstRule.US),

    // ---- Mexico — five zones ----
    // Quintana Roo (Cancún) — the only -5 area
    CountryZone("MX-CUN", 18.0, 21.7, -88.5, -86.7, -5.0, DstRule.NONE),
    // Baja California (norte) — Tijuana / Mexicali / Ensenada.
    // UTC−8 with US DST, synced with California. MUST be listed
    // before MX-BCS and MX so that points >300 km from the LA city
    // entry (e.g. Mexicali, ~340 km) do not fall through to the -6
    // mainland zone. Fixes the 2-hour error for Baja California
    // users outside the nearest-city table's reach.
    CountryZone("MX-BC", 28.0, 32.72, -117.13, -114.5, -8.0, DstRule.US),
    // Baja California Sur — La Paz / Cabo San Lucas / Loreto.
    // UTC−7 (Mountain Standard) year-round, no DST. Fixes the
    // 1-hour error for the entire peninsula below the BC border.
    CountryZone("MX-BCS", 22.85, 28.0, -115.08, -109.3, -7.0, DstRule.NONE),
    // Sonora — the only -7 area on the mainland
    CountryZone("MX-SON", 26.0, 32.5, -115.0, -108.4, -7.0, DstRule.NONE),
    // Rest of mainland Mexico — -6
    CountryZone("MX", 14.5, 32.7, -118.4, -86.7, -6.0, DstRule.NONE),

    // ---- Brazil — UTC−4 zone (5 states) ----
    // Amazonas — most of the state (Manaus, Tefé, Tabatinga).
    CountryZone("BR-AM", -10.0, 2.3, -73.9, -56.1, -4.0, DstRule.NONE),
    // Roraima — Boa Vista and the northern savanna.
    CountryZone("BR-RR", -1.2, 5.3, -64.3, -59.7, -4.0, DstRule.NONE),
    // Rondônia — Porto Velho, Ji-Paraná.
    CountryZone("BR-RO", -13.7, -7.9, -66.8, -59.8, -4.0, DstRule.NONE),
    // Mato Grosso — Cuiabá, Rondonópolis. East edge stops before
    // Goiás (which is -3) at lng -50.2.
    CountryZone("BR-MT", -18.0, -7.3, -61.6, -50.2, -4.0, DstRule.NONE),
    // Mato Grosso do Sul — Campo Grande, Corumbá, Dourados.
    CountryZone("BR-MS", -24.1, -17.9, -58.2, -50.9, -4.0, DstRule.NONE),
    // Rest of Brazil — UTC−3 (Brasília, São Paulo, Rio, Salvador,
    // Recife, Fortaleza, Belo Horizonte).
    CountryZone("BR", -33.7, 5.3, -73.9, -34.8, -3.0, DstRule.NONE),

    // ---- Oceania — split by state ----
    // Western Australia (Perth) — +8, no DST
    CountryZone("AU-WA", -35.0, -13.0, 112.9, 129.0, 8.0, DstRule.NONE),
    // Northern Territory (Darwin) — +9:30, no DST
    CountryZone("AU-NT", -26.0, -11.0, 129.0, 138.0, 9.5, DstRule.NONE),
    // South Australia (Adelaide) — +9:30, DST
    CountryZone("AU-SA", -38.0, -26.0, 129.0, 141.0, 9.5, DstRule.AU),

    // Broken Hill (far-western NSW) — observes South Australia
    // time (−9:30 + AU DST) rather than NSW's −10. Listed before
    // AU-E so the small box wins on containment. Population
    // ~17,000; ignored by every other Australian DST data source.
    CountryZone("AU-BH", -32.5, -31.5, 141.0, 142.0, 9.5, DstRule.AU),
    // Eastern states (NSW, VIC, TAS, ACT) — +10, DST
    // Listed before QLD so the Gold Coast / Tweed Heads
    // border region falls to DST (NSW) rather than no-DST.
    CountryZone("AU-E", -44.0, -28.0, 140.0, 154.0, 10.0, DstRule.AU),
    // Queensland (Brisbane) — +10, no DST
    CountryZone("AU-QLD", -29.0, -10.0, 138.0, 154.0, 10.0, DstRule.NONE),

    // New Zealand — +12, DST
    CountryZone("NZ", -47.3, -34.4, 166.4, 178.6, 12.0, DstRule.NZ),
)

/**
 * Bounding-box country lookup, ported from `CountryTimezoneLookup` in
 * `location/CountryTimezoneTable.ets` (`class` with static members → `object`).
 */
object CountryTimezoneLookup {

    /**
     * Return the zone whose bounding box contains the point, or null.
     * Zones are tested in list order; the first match wins.
     */
    fun zoneFor(latitude: Double, longitude: Double): CountryZone? {
        for (zone in COUNTRY_ZONES) {
            if (latitude >= zone.minLat && latitude <= zone.maxLat &&
                longitude >= zone.minLng && longitude <= zone.maxLng
            ) {
                return zone
            }
        }
        return null
    }
}
