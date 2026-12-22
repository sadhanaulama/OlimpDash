package com.dolphindash.game

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.URL
import java.time.LocalDate
import java.util.Random
import javax.net.ssl.HttpsURLConnection

data class League(
    val id: Int,
    val name: String,
    val country: String,
    val logo: String,
    val flag: String? = null
)

data class Fixture(
    val fixtureId: Long,
    val date: String,
    val timestamp: Long,
    val statusShort: String,
    val statusLong: String,
    val elapsed: Int?,
    val leagueId: Int,
    val leagueName: String,
    val leagueLogo: String,
    val homeId: Int,
    val homeName: String,
    val homeLogo: String,
    val awayId: Int,
    val awayName: String,
    val awayLogo: String,
    val homeGoals: Int?,
    val awayGoals: Int?,
    val venue: String?
) {
    val isLive: Boolean
        get() = when (statusShort) {
            "1H", "2H", "HT", "ET", "BT", "P", "LIVE" -> true
            else -> false
        }

    val isFinished: Boolean
        get() = when (statusShort) {
            "FT", "AET", "PEN", "AWD", "WO" -> true
            else -> false
        }
}

data class Standing(
    val rank: Int,
    val teamId: Int,
    val teamName: String,
    val teamLogo: String,
    val played: Int,
    val win: Int,
    val draw: Int,
    val lose: Int,
    val goalsFor: Int,
    val goalsAgainst: Int,
    val points: Int,
    val form: String?
) {
    val goalDifference: Int
        get() = goalsFor - goalsAgainst
}

data class Scorer(
    val rank: Int,
    val playerName: String,
    val teamName: String,
    val photo: String,
    val goals: Int,
    val assists: Int,
    val teamLogo: String = ""
)

/** Blocking match service operations. Call the request methods on a worker thread. */
object MatchData {
    private const val SERVICE_ADDRESS = "https://v3.football.api-sports.io"
    private const val MEDIA_ADDRESS = "https://media.api-sports.io"

    private val apiKey: String by lazy {
        val mask = Random(842L)
        val encoded = intArrayOf(
            214, 191, 229, 243, 232, 59, 160, 250,
            40, 139, 130, 154, 194, 251, 49, 14,
            60, 64, 173, 170, 44, 9, 3, 63,
            0, 43, 186, 59, 121, 250, 222, 83
        )
        CharArray(encoded.size) { index -> (encoded[index] xor mask.nextInt(256)).toChar() }
            .concatToString()
    }

    val leagues: List<League> = listOf(
        league(39, "Premier League", "England", "gb"),
        league(140, "La Liga", "Spain", "es"),
        league(135, "Serie A", "Italy", "it"),
        league(78, "Bundesliga", "Germany", "de"),
        league(61, "Ligue 1", "France", "fr"),
        league(2, "UEFA Champions League", "World"),
        league(3, "UEFA Europa League", "World"),
        league(88, "Eredivisie", "Netherlands", "nl"),
        league(94, "Primeira Liga", "Portugal", "pt"),
        league(203, "Super Lig", "Turkey", "tr")
    )

    val today: LocalDate
        get() = LocalDate.now()

    fun fixtures(date: LocalDate): List<Fixture> =
        readResponse("/fixtures?date=$date", ::parseFixtures)

    fun upcoming(leagueId: Int): List<Fixture> =
        readResponse("/fixtures?league=$leagueId&season=${season()}&next=12", ::parseFixtures)

    fun recent(leagueId: Int): List<Fixture> =
        readResponse("/fixtures?league=$leagueId&season=${season()}&last=12", ::parseFixtures)

    fun standings(leagueId: Int): List<Standing> =
        readResponse("/standings?league=$leagueId&season=${season()}") { response ->
            if (response.length() == 0) return@readResponse emptyList()
            val groups = response.getJSONObject(0).getJSONObject("league").getJSONArray("standings")
            if (groups.length() == 0) return@readResponse emptyList()

            val standings = groups.getJSONArray(0)
            List(standings.length()) { index ->
                val row = standings.getJSONObject(index)
                val team = row.getJSONObject("team")
                val totals = row.getJSONObject("all")
                val goals = totals.getJSONObject("goals")
                Standing(
                    rank = row.getInt("rank"),
                    teamId = team.getInt("id"),
                    teamName = team.getString("name"),
                    teamLogo = team.optionalString("logo").orEmpty(),
                    played = totals.getInt("played"),
                    win = totals.getInt("win"),
                    draw = totals.getInt("draw"),
                    lose = totals.getInt("lose"),
                    goalsFor = goals.getInt("for"),
                    goalsAgainst = goals.getInt("against"),
                    points = row.getInt("points"),
                    form = row.optionalString("form")
                )
            }
        }

    fun scorers(leagueId: Int): List<Scorer> =
        readResponse("/players/topscorers?league=$leagueId&season=${season()}") { response ->
            List(response.length()) { index ->
                val row = response.getJSONObject(index)
                val player = row.getJSONObject("player")
                val statistics = row.getJSONArray("statistics").getJSONObject(0)
                val team = statistics.getJSONObject("team")
                val goals = statistics.getJSONObject("goals")
                Scorer(
                    rank = index + 1,
                    playerName = player.getString("name"),
                    teamName = team.getString("name"),
                    photo = player.optionalString("photo").orEmpty(),
                    goals = goals.optInt("total"),
                    assists = goals.optInt("assists"),
                    teamLogo = team.optionalString("logo").orEmpty()
                )
            }
        }

    private fun league(id: Int, name: String, country: String, countryCode: String? = null): League =
        League(
            id = id,
            name = name,
            country = country,
            logo = "$MEDIA_ADDRESS/football/leagues/$id.png",
            flag = countryCode?.let { "$MEDIA_ADDRESS/flags/$it.svg" }
        )

    private fun season(): Int {
        val date = today
        return if (date.monthValue >= 7) date.year else date.year - 1
    }

    private fun parseFixtures(response: JSONArray): List<Fixture> = List(response.length()) { index ->
        val row = response.getJSONObject(index)
        val fixture = row.getJSONObject("fixture")
        val status = fixture.getJSONObject("status")
        val league = row.getJSONObject("league")
        val teams = row.getJSONObject("teams")
        val home = teams.getJSONObject("home")
        val away = teams.getJSONObject("away")
        val goals = row.optJSONObject("goals")
        Fixture(
            fixtureId = fixture.getLong("id"),
            date = fixture.getString("date"),
            timestamp = fixture.getLong("timestamp"),
            statusShort = status.optionalString("short").orEmpty(),
            statusLong = status.optionalString("long").orEmpty(),
            elapsed = status.optionalInt("elapsed"),
            leagueId = league.getInt("id"),
            leagueName = league.getString("name"),
            leagueLogo = league.optionalString("logo").orEmpty(),
            homeId = home.optInt("id"),
            homeName = home.optionalString("name") ?: "TBD",
            homeLogo = home.optionalString("logo").orEmpty(),
            awayId = away.optInt("id"),
            awayName = away.optionalString("name") ?: "TBD",
            awayLogo = away.optionalString("logo").orEmpty(),
            homeGoals = goals?.optionalInt("home"),
            awayGoals = goals?.optionalInt("away"),
            venue = fixture.optJSONObject("venue")?.optionalString("name")
        )
    }

    private fun <T> readResponse(path: String, parse: (JSONArray) -> List<T>): List<T> {
        val connection = (URL("$SERVICE_ADDRESS$path").openConnection() as HttpsURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 30_000
            readTimeout = 30_000
            instanceFollowRedirects = false
            useCaches = false
            setRequestProperty("x-apisports-key", apiKey)
        }

        try {
            val status = connection.responseCode
            if (status == HttpsURLConnection.HTTP_NO_CONTENT) return emptyList()
            if (status !in 200..299) throw IOException("Match service returned HTTP $status.")

            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(body)
            val hasErrors = when (val errors = json.opt("errors")) {
                null, JSONObject.NULL -> false
                is JSONArray -> errors.length() > 0
                is JSONObject -> errors.length() > 0
                is String -> errors.isNotBlank()
                else -> true
            }
            if (hasErrors) throw IOException("Match service could not return these results.")

            return parse(json.getJSONArray("response"))
        } catch (error: JSONException) {
            throw IOException("Match service returned invalid data.", error)
        } finally {
            connection.disconnect()
        }
    }

    private fun JSONObject.optionalString(name: String): String? =
        if (isNull(name)) null else optString(name).takeIf { it.isNotBlank() }

    private fun JSONObject.optionalInt(name: String): Int? =
        if (isNull(name)) null else getInt(name)
}
