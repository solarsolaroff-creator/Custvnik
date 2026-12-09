package com.custvnik.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.logging.HttpLoggingInterceptor
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

object ApiDebug {
    val lines = ArrayDeque<String>()
    val captured = java.util.concurrent.ConcurrentHashMap<String, String>()
    fun log(s: String) {
        synchronized(lines) {
            lines.addLast(s)
            while (lines.size > 500) lines.removeFirst()
        }
    }
    fun putCapture(url: String, body: String) {
        val key = when {
            url.contains("schedule") -> "schedule"
            url.contains("homework") -> "homework"
            url.contains("mark") || url.contains("progress") || url.contains("grade") -> "marks"
            url.contains("rating") || url.contains("rank") -> "rating"
            url.contains("avatar") -> "avatar"
            else -> return
        }
        val preview = body.take(180).replace("\n"," ").replace("\r","")
        log("CAPTURE $key <- ${url.take(140)} (${body.length}) :: $preview")
        // don't overwrite a good-looking capture with an obvious error/empty
        val bad = body.length < 10 || preview.contains("\"http_status_code\":4") || preview.contains("\"status\":4") || preview.contains("Bad Request") || preview == "[]" || preview == "{}"
        val prev = captured[key]
        if (bad && prev != null && prev.length > body.length) return
        if (body.length > 20) captured[key] = body.take(200000)
    }
    fun dump(): String = synchronized(lines) {
        val body = lines.joinToString("\n")
        val hi = lines.filter {
            it.startsWith("WEB OK") || it.startsWith("WEB ERR") || it.startsWith("WF OK") || it.startsWith("WF ERR") ||
            it.startsWith("PROBE ") || it.startsWith("ALL FAILED") || it.startsWith("ERR /") || it.startsWith("OK /") ||
            (it.startsWith("CAPTURE") && !it.contains("yandex") && (it.contains("schedule") || it.contains("homework") || it.contains("mark") || it.contains("eventcalendar") || it.contains("HDR:"))) ||
            it.startsWith("TOKEN") || it.startsWith("ids=")
        }.distinct().takeLast(120)
        val hi2 = lines.filter { it.startsWith("CAPTURE rating") && it.contains("HDR:") }.distinct().takeLast(10)
        val lo = lines.filter {
            it.startsWith("LS_IDS") || it.startsWith("SPA_URL") || it.startsWith("SPA_KEYS") || it.startsWith("LS ")
        }.distinct().takeLast(20)
        val important = (hi + hi2 + lo).joinToString("\n")
        if (important.isBlank()) body else "=== SUMMARY (важное сверху) ===\n" + important + "\n=== FULL LOG ===\n" + body
    }
}

class Api(
    var host: String = "https://ms-edu.tatar.ru",
    var token: String = "",
    var cookieHeader: String = "",
    var webFetch: (suspend (String) -> Result<String>)? = null,
    var cookieProvider: (() -> String)? = null
) {
    var extraIds: List<String> = emptyList()
    val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true; explicitNulls = false }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .addInterceptor(HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC })
        .build()

    private fun reqBuilder(url: String): Request.Builder {
        val b = Request.Builder().url(url)
            .header("Accept", "application/json, text/plain, */*")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Mobile Safari/537.36")
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Referer", "$host/")
            .header("Origin", host)
        val liveCookie = cookieProvider?.invoke()?.takeIf { it.isNotBlank() } ?: cookieHeader
        val t = token.ifBlank { Regex("aupd_token=([^;]+)").find(liveCookie)?.groupValues?.get(1) ?: "" }
        if (t.isNotBlank()) {
            b.header("Authorization", "Bearer $t")
            b.header("Aupd-Token", t)
            b.header("aupd-token", t)
            b.header("X-Mes-Subsystem", "familymp")
            b.header("x-mes-subsystem", "familymp")
            b.header("Auth-Token", t)
        }
        if (liveCookie.isNotBlank()) b.header("Cookie", liveCookie)
        return b
    }

    class SessionExpiredException(message: String) : Exception(message)

    private suspend fun getRaw(path: String): Result<String> {
        val wf = webFetch
        if (wf != null) {
            val r = wf(path)
            if (r.isSuccess) { ApiDebug.log("WF OK $path"); return r }
            else ApiDebug.log("WF ERR $path -> ${r.exceptionOrNull()?.message?.take(120)}")
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val url = if (path.startsWith("http")) path else "$host$path"
                fun doReq(withAuth: Boolean, subsystem: String? = "familymp"): Pair<Int, String> {
                    val b = Request.Builder().url(url)
                        .header("Accept", "application/json, text/plain, */*")
                        .header("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Mobile Safari/537.36")
                        .header("X-Requested-With", "XMLHttpRequest")
                        .header("Referer", "$host/")
                        .header("Origin", host)
                        .header("client-type", "diary")
                    val liveCookie = cookieProvider?.invoke()?.takeIf { it.isNotBlank() } ?: cookieHeader
                    val t = token.ifBlank { Regex("aupd_token=([^;]+)").find(liveCookie)?.groupValues?.get(1) ?: "" }
                    if (withAuth && t.isNotBlank()) {
                        b.header("Authorization", "Bearer $t")
                        b.header("Aupd-Token", t)
                        b.header("aupd-token", t)
                        b.header("Auth-Token", t)
                        if (!subsystem.isNullOrBlank()) {
                            b.header("X-Mes-Subsystem", subsystem)
                            b.header("x-mes-subsystem", subsystem)
                        }
                        b.header("X-Mes-Role", "student")
                    }
                    if (liveCookie.isNotBlank()) b.header("Cookie", liveCookie)
                    client.newCall(b.get().build()).execute().use { resp ->
                        val body = resp.body?.string() ?: ""
                        val location = resp.header("Location") ?: ""
                        val isLoginRedirect = location.contains("login") || location.contains("esia") || location.contains("auth")
                        if (resp.code in 300..399 && isLoginRedirect) {
                            throw SessionExpiredException("Сессия истекла (HTTP ${resp.code}). Нужно войти снова.")
                        }
                        if ((resp.code == 401 || resp.code == 403) && (path.contains("/v3/userinfo") || path.contains("/v1/sudir") || path.contains("token/generate"))) {
                            throw SessionExpiredException("Сессия истекла (HTTP ${resp.code}). Нужно войти снова.")
                        }
                        return@doReq resp.code to body
                    }
                }
                var (code, body) = doReq(true, "familymp")
                if (code == 401 || code == 403) {
                    ApiDebug.log("$code $path (auth,familymp) -> retry familyweb")
                    val r2 = doReq(true, "familyweb")
                    code = r2.first; body = r2.second
                }
                if (code == 401 || code == 403) {
                    ApiDebug.log("$code $path (auth,familyweb) -> retry no-subsystem")
                    val r3 = doReq(true, null)
                    code = r3.first; body = r3.second
                }
                if (code == 401 || code == 403) {
                    ApiDebug.log("$code $path (auth) -> retry no-auth")
                    val r4 = doReq(false, null)
                    code = r4.first; body = r4.second
                }
                ApiDebug.log("$code $path")
                if (code !in 200..299) error("HTTP $code: ${body.take(180)}")
                val lower = body.take(200).lowercase()
                if (lower.contains("<!doctype html") && lower.contains("login")) {
                    throw SessionExpiredException("Сессия истекла. Нужно войти снова.")
                }
                body
            }.onFailure { if (it !is SessionExpiredException) ApiDebug.log("ERR $path -> ${it.message}") }
        }
    }

    private fun decodeJwtPayload(token: String): String? {
        return runCatching {
            val parts = token.split(".")
            if (parts.size < 2) return null
            val b = parts[1].replace('-', '+').replace('_', '/')
            val pad = (4 - b.length % 4) % 4
            val decoded = android.util.Base64.decode(b + "=".repeat(pad), android.util.Base64.DEFAULT)
            String(decoded)
        }.getOrNull()
    }

    suspend fun probeSession() {
        var userId: String? = null
        // log token claims (ids/roles only) for debugging
        val liveCookie = cookieProvider?.invoke()?.takeIf { it.isNotBlank() } ?: cookieHeader
        val t = token.ifBlank { Regex("aupd_token=([^;]+)").find(liveCookie)?.groupValues?.get(1) ?: "" }
        if (t.isNotBlank()) {
            val payload = decodeJwtPayload(t)
            if (payload != null) {
                val safe = payload.replace(Regex("\"(email|mail|name|given_name|family_name|middle_name|snils|phone|mobile|birthdate)\"\\s*:\\s*\"[^\"]*\""), "\"REDACTED\"")
                ApiDebug.log("TOKEN " + safe.take(500))
            } else {
                ApiDebug.log("TOKEN present but not JWT (len=${t.length})")
            }
        } else {
            ApiDebug.log("TOKEN missing")
        }
        // first get userinfo to know id
        val info = getRaw("/v3/userinfo")
        if (info.isSuccess) {
            val body = info.getOrNull() ?: ""
            ApiDebug.log("PROBE OK /v3/userinfo -> ${body.take(250).replace("\n"," ")}")
            userId = Regex("\"userId\"\\s*:\\s*(\\d+)").find(body)?.groupValues?.get(1)
        } else {
            ApiDebug.log("PROBE ERR /v3/userinfo -> ${info.exceptionOrNull()?.message}")
        }
        val uid = userId ?: "1834678"
        val ids = linkedSetOf(uid)
        val liveCookieForIds = cookieProvider?.invoke()?.takeIf { it.isNotBlank() } ?: cookieHeader
        val tForIds = token.ifBlank { Regex("aupd_token=([^;]+)").find(liveCookieForIds)?.groupValues?.get(1) ?: "" }
        if (tForIds.isNotBlank()) {
            val payload = decodeJwtPayload(tForIds)
            if (payload != null) {
                Regex("\"(msh|sub|person_id|personId|profile_id|profileId|student_profile_id|studentProfileId)\"\\s*:\\s*\"?([0-9a-fA-F-]{6,})\"?").findAll(payload).forEach { m -> ids.add(m.groupValues[2]) }
            }
        }
        extraIds = ids.toList()
        ApiDebug.log("ids=${extraIds.joinToString(",")}")
        val today = java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ISO_LOCAL_DATE)
        val probes = listOf(
            "/v1/sudir/user/info",
            "/v1/user/childrens?timeout=20",
            "/api/family/web/v1/person-details",
            "/api/family/web/v1/profile",
            "/api/family/web/v1/profile?person_id=$uid",
            "/api/family/web/v1/profile?student_profile_id=$uid",
            "/api/family/web/v1/schedule/short?person_ids=$uid&dates=$today",
            "/api/family/web/v1/homeworks/short?student_profile_id=$uid&from=$today&to=$today",
            "/api/family/web/v1/marks?student_profile_id=$uid&from=${java.time.LocalDate.now().minusMonths(1)}&to=$today",
            "/api/eventcalendar/v1/api/events?person_ids=$uid&begin_date=$today&end_date=$today&expand=homework,marks",
            "/api/ej/partner/v1/schedule?student_profile_id=$uid&date=$today",
            "/api/ej/partner/v1/schedule/short?student_profile_id=$uid&dates=$today",
            "/api/ej/partner/v1/homeworks?student_profile_id=$uid&from=$today&to=$today",
            "/api/ej/partner/v1/marks?student_profile_id=$uid&from=${java.time.LocalDate.now().minusMonths(1)}&to=$today",
            "/api/ej/partner/v1/person-details?person_id=$uid",
            "/api/ej/family/v1/profile",
            "/api/ej/family/v1/schedule?student_profile_id=$uid&date=$today",
            "/api/family/web/v1/school/short?student_profile_id=$uid",
            "/api/family/web/v1/edu-groups?student_profile_id=$uid",
            "/acl/api/users/$uid/roles?system=4"
        )
        for (p in probes) {
            val r = getRaw(p)
            val body = r.getOrNull() ?: ""
            if (r.isSuccess) {
                ApiDebug.log("PROBE OK $p -> ${body.take(220).replace("\n"," ")}")
            } else {
                ApiDebug.log("PROBE ERR $p -> ${r.exceptionOrNull()?.message?.take(140)}")
            }
        }
        val liveCookie2 = cookieProvider?.invoke()?.takeIf { it.isNotBlank() } ?: cookieHeader
        val t2 = token.ifBlank { Regex("aupd_token=([^;]+)").find(liveCookie2)?.groupValues?.get(1) ?: "" }
        if (t2.isNotBlank()) {
            val payload2 = decodeJwtPayload(t2)
            if (payload2 != null) {
                val safe2 = payload2.replace(Regex("\"(email|mail|name|given_name|family_name|middle_name|snils|phone|mobile|birthdate)\"\\s*:\\s*\"[^\"]*\""), "\"REDACTED\"")
                ApiDebug.log("TOKEN_SUMMARY " + safe2.take(500))
            } else {
                ApiDebug.log("TOKEN_SUMMARY present_not_jwt len=${t2.length}")
            }
        } else {
            ApiDebug.log("TOKEN_SUMMARY missing")
        }
        ApiDebug.log("=== PROBE DONE uid=$uid ===")
    }

    suspend fun getProfile(): Result<Profile> = withContext(Dispatchers.IO) {
        val candidates = listOf(
            "/api/family/web/v1/profile",
            "/api/family/web/v1/profile?with_children=true",
            "/v3/userinfo",
            "/v1/sudir/user/info",
            "/api/ej/partner/v1/user/profile"
        )
        var lastErr: Throwable? = null
        for (p in candidates) {
            val r = getRaw(p)
            if (r.isSuccess) {
                val body = r.getOrNull()!!
                runCatching { json.decodeFromString<Profile>(body) }.onSuccess { if (it.displayName() != "Ученик" || it.id != null || it.userId != null) return@withContext Result.success(it) }
                runCatching {
                    val obj = json.parseToJsonElement(body).jsonObject
                    // v3/userinfo shape
                    val info = obj["info"]?.let { if (it is JsonObject) it else null }
                    val userId = obj["userId"]?.toString()?.replace("\"", "")?.toLongOrNull()
                    if (info != null) {
                        val first = info["FirstName"]?.toString()?.trim('"') ?: info["first_name"]?.toString()?.trim('"')
                        val last = info["LastName"]?.toString()?.trim('"') ?: info["last_name"]?.toString()?.trim('"')
                        val middle = info["MiddleName"]?.toString()?.trim('"') ?: info["middle_name"]?.toString()?.trim('"')
                        if (first != null || last != null || userId != null) {
                            return@withContext Result.success(Profile(id=userId, userId=userId, firstName=first, lastName=last, middleName=middle))
                        }
                    }
                    val inner = obj["profile"] ?: obj["data"] ?: obj["user"] ?: obj["student"]
                    if (inner is JsonObject) json.decodeFromJsonElement(Profile.serializer(), inner) else null
                }.onSuccess { if (it != null) return@withContext Result.success(it) }
                runCatching {
                    val arr = json.parseToJsonElement(body).jsonArray
                    if (arr.isNotEmpty()) json.decodeFromJsonElement(Profile.serializer(), arr[0]) else null
                }.onSuccess { if (it != null) return@withContext Result.success(it) }
                lastErr = IllegalStateException("Не удалось разобрать профиль")
            } else lastErr = r.exceptionOrNull()
        }
        Result.failure(lastErr ?: IllegalStateException("Профиль не найден"))
    }

    private fun idsFor(studentId: String): List<String> = (listOf(studentId) + extraIds).filter { it.isNotBlank() && it != "0" }.distinct()

    suspend fun getSchedule(studentId: String, date: LocalDate): Result<List<Activity>> = withContext(Dispatchers.IO) {
        ApiDebug.captured["schedule"]?.let { body ->
            parseActivities(body).onSuccess { if (it.isNotEmpty()) { ApiDebug.log("OK schedule from capture (${it.size})"); return@withContext Result.success(it) } }
        }
        val d = date.format(DateTimeFormatter.ISO_LOCAL_DATE)
        val candidates = mutableListOf<String>()
        for (sid in idsFor(studentId)) {
            candidates += listOf(
                "/api/family/web/v1/schedule/short?student_id=$sid&dates=$d",
                "/api/family/web/v1/schedule?student_id=$sid&date=$d",
                "/api/family/web/v1/schedule?student_id=$sid&date_from=$d&date_to=$d",
                "/api/family/web/v1/schedule/short?student_profile_id=$sid&dates=$d",
                "/api/family/web/v1/schedule?student_profile_id=$sid&date=$d",
                "/api/family/web/v1/schedule?student_profile_id=$sid&date_from=$d&date_to=$d",
                "/api/family/web/v1/schedule/short?person_ids=$sid&dates=$d",
                "/api/eventcalendar/v1/api/events?person_ids=$sid&begin_date=$d&end_date=$d&expand=marks,homeworks,homework,materials",
                "/api/eventcalendar/v1/api/events?person_ids[]=$sid&begin_date=$d&end_date=$d&expand=marks,homeworks,homework,materials",
                "/api/eventcalendar/v1/api/events?person_id=$sid&begin_date=$d&end_date=$d&expand=marks,homeworks,homework,materials",
                "/api/eventcalendar/v1/api/events?student_id=$sid&begin_date=$d&end_date=$d&expand=marks,homeworks,homework,materials",
                "/api/eventcalendar/v1/api/events?person_ids=$sid&start_date=$d&end_date=$d&expand=marks,homeworks,homework,materials",
                "/api/eventcalendar/v1/api/events?person_ids=$sid&from=$d&to=$d&expand=marks,homeworks,homework,materials",
                "/api/ej/partner/v1/schedule?student_profile_id=$sid&date=$d",
                "/api/ej/partner/v1/schedule?person_id=$sid&date=$d",
                "/api/ej/partner/v1/schedule/short?student_profile_id=$sid&dates=$d"
            )
        }
        var lastErr: Throwable? = null
        for (p in candidates) {
            val r = getRaw(p)
            if (r.isSuccess) {
                parseActivities(r.getOrNull()!!).onSuccess { if (it.isNotEmpty() || p.contains("eventcalendar")) return@withContext Result.success(it) }.onFailure { lastErr = it }
            } else lastErr = r.exceptionOrNull()
        }
        Result.failure(lastErr ?: IllegalStateException("Расписание недоступно"))
    }

    private fun parseActivities(body: String): Result<List<Activity>> = runCatching {
        val el = json.parseToJsonElement(body)
        val list: List<Activity> = when (el) {
            is JsonArray -> el.map { json.decodeFromJsonElement(Activity.serializer(), it) }
            is JsonObject -> {
                val resp = json.decodeFromJsonElement(ScheduleResponse.serializer(), el)
                val a = resp.allActivities()
                if (a.isNotEmpty()) a else {
                    val payload = el["payload"]
                    when (payload) {
                        is JsonArray -> payload.map { json.decodeFromJsonElement(Activity.serializer(), it) }
                        is JsonObject -> {
                            val inner = payload["activities"] ?: payload["lessons"]
                            if (inner is JsonArray) inner.map { json.decodeFromJsonElement(Activity.serializer(), it) } else emptyList()
                        }
                        else -> emptyList()
                    }
                }
            }
            else -> emptyList()
        }
        list.sortedWith(compareBy({ it.lessonNum() ?: 999 }, { it.timeStart() }))
    }

    suspend fun getHomework(studentId: String, from: LocalDate, to: LocalDate): Result<List<HomeworkItem>> = withContext(Dispatchers.IO) {
        ApiDebug.captured["homework"]?.let { body ->
            parseHomework(body).onSuccess { if (it.isNotEmpty()) { ApiDebug.log("OK homework from capture (${it.size})"); return@withContext Result.success(it) } }
        }
        val f = from.format(DateTimeFormatter.ISO_LOCAL_DATE)
        val t = to.format(DateTimeFormatter.ISO_LOCAL_DATE)
        val candidates = mutableListOf<String>()
        for (sid in idsFor(studentId)) {
            candidates += listOf(
                "/api/family/web/v1/homeworks?student_id=$sid&start_date=$f&end_date=$t",
                "/api/family/web/v1/homeworks?student_id=$sid&date_begin=$f&date_end=$t",
                "/api/family/web/v1/homeworks?student_id=$sid&from=$f&to=$t",
                "/api/family/web/v1/homeworks?from=$f&to=$t&student_id=$sid",
                "/api/family/web/v1/homeworks?student_id=$sid&date_from=$f&date_to=$t",
                "/api/family/web/v1/homeworks?student_profile_id=$sid&from=$f&to=$t",
                "/api/family/web/v1/homeworks?from=$f&to=$t&student_profile_id=$sid",
                "/api/family/web/v1/homeworks?student_profile_id=$sid&date_from=$f&date_to=$t",
                "/api/family/web/v1/homeworks?person_ids=$sid&begin_prepared_date=$f&end_prepared_date=$t",
                "/api/family/web/v1/homeworks?person_ids=$sid&begin_date=$f&end_date=$t",
                "/api/family/web/v1/homeworks?student_id=$sid",
                "/api/family/web/v1/homeworks/short?student_id=$sid&from=$f&to=$t",
                "/api/family/web/v1/homeworks/short?student_profile_id=$sid&from=$f&to=$t",
                "/api/eventcalendar/v1/api/events?person_ids=$sid&begin_date=$f&end_date=$t&expand=homework,marks",
                "/api/eventcalendar/v1/api/events?person_ids[]=$sid&begin_date=$f&end_date=$t&expand=homework,marks",
                "/api/eventcalendar/v1/api/events?person_id=$sid&begin_date=$f&end_date=$t&expand=homework,marks",
                "/api/eventcalendar/v1/api/events?student_id=$sid&begin_date=$f&end_date=$t&expand=homework,marks",
                "/api/ej/partner/v1/homeworks?student_profile_id=$sid&from=$f&to=$t",
                "/api/ej/partner/v1/homeworks?person_id=$sid&from=$f&to=$t"
            )
        }
        var lastErr: Throwable? = null
        for (p in candidates) {
            val r = getRaw(p)
            if (r.isSuccess) {
                parseHomework(r.getOrNull()!!).onSuccess { return@withContext Result.success(it) }.onFailure { lastErr = it }
            } else lastErr = r.exceptionOrNull()
        }
        Result.failure(lastErr ?: IllegalStateException("Домашние задания недоступны"))
    }

    private fun parseHomework(body: String): Result<List<HomeworkItem>> = runCatching {
        val el = json.parseToJsonElement(body)
        fun fromEvents(arr: JsonArray): List<HomeworkItem> {
            return arr.mapNotNull { ev ->
                runCatching {
                    val obj = ev.jsonObject
                    val subj = obj["subject_name"]?.toString()?.trim('"') ?: obj["subject"]?.jsonObject?.get("name")?.toString()?.trim('"')
                    val hw = obj["homework"]
                    val text = when (hw) {
                        is JsonObject -> hw["description"]?.toString()?.trim('"') ?: hw["text"]?.toString()?.trim('"') ?: hw["homework"]?.toString()?.trim('"')
                        is kotlinx.serialization.json.JsonPrimitive -> hw.content
                        else -> null
                    }
                    val alt = obj["homeworks"]
                    val text2 = text ?: when (alt) {
                        is JsonArray -> alt.mapNotNull { h -> runCatching {
                            val ho = h.jsonObject
                            ho["description"]?.toString()?.trim('"') ?: ho["text"]?.toString()?.trim('"')
                        }.getOrNull() }.filter { it.isNotBlank() }.joinToString("\n").ifBlank { null }
                        is JsonObject -> alt["description"]?.toString()?.trim('"') ?: alt["text"]?.toString()?.trim('"')
                        else -> null
                    }
                    if (text2.isNullOrBlank()) return@mapNotNull null
                    val date = obj["start_utc"]?.toString()?.trim('"') ?: obj["date"]?.toString()?.trim('"') ?: obj["begin_utc"]?.toString()?.trim('"')
                    HomeworkItem(description = text2, subjectName = subj, date = date?.take(10))
                }.getOrNull()
            }
        }
        when (el) {
            is JsonArray -> el.map { json.decodeFromJsonElement(HomeworkItem.serializer(), it) }
            is JsonObject -> {
                val resp = json.decodeFromJsonElement(HomeworkResponse.serializer(), el)
                val list = resp.all()
                if (list.isNotEmpty()) list else {
                    val payload = el["payload"]
                    if (payload is JsonArray) {
                        val direct = payload.mapNotNull { runCatching { json.decodeFromJsonElement(HomeworkItem.serializer(), it) }.getOrNull() }
                        if (direct.any { !it.description.isNullOrBlank() || !it.homeworkText.isNullOrBlank() }) direct else fromEvents(payload)
                    } else {
                        val response = el["response"]
                        if (response is JsonArray) fromEvents(response) else emptyList()
                    }
                }
            }
            else -> emptyList()
        }
    }

    suspend fun getMarks(studentId: String, from: LocalDate, to: LocalDate): Result<List<MarksSubject>> = withContext(Dispatchers.IO) {
        ApiDebug.captured["marks"]?.let { body ->
            parseMarks(body).onSuccess { if (it.isNotEmpty()) { ApiDebug.log("OK marks from capture (${it.size})"); return@withContext Result.success(it) } }
        }
        val f = from.format(DateTimeFormatter.ISO_LOCAL_DATE)
        val t = to.format(DateTimeFormatter.ISO_LOCAL_DATE)
        val candidates = mutableListOf<String>()
        for (sid in idsFor(studentId)) {
            candidates += listOf(
                "/api/family/web/v1/marks?student_id=$sid&from=$f&to=$t",
                "/api/family/web/v1/marks?student_profile_id=$sid&from=$f&to=$t",
                "/api/ej/report/family/v1/progress/grades?student_profile_id=$sid&from=$f&to=$t",
                "/api/ej/report/family/v1/progress/json?student_profile_id=$sid&from=$f&to=$t",
                "/api/family/web/v1/programs/parallel_curriculum/grades?student_id=$sid",
                "/api/ej/mark/family/v1/marks?student_profile_id=$sid&from=$f&to=$t",
                "/api/mark/family/v1/marks?student_profile_id=$sid&from=$f&to=$t",
                "/api/ej/partner/v1/marks?student_profile_id=$sid&from=$f&to=$t",
                "/api/ej/partner/v1/marks?person_id=$sid&from=$f&to=$t",
                "/api/eventcalendar/v1/api/events?person_ids=$sid&begin_date=$f&end_date=$t&expand=marks,homework",
                "/api/eventcalendar/v1/api/events?person_ids[]=$sid&begin_date=$f&end_date=$t&expand=marks,homework",
                "/api/eventcalendar/v1/api/events?person_id=$sid&begin_date=$f&end_date=$t&expand=marks,homework"
            )
        }
        var lastErr: Throwable? = null
        for (p in candidates) {
            val r = getRaw(p)
            if (r.isSuccess) {
                parseMarks(r.getOrNull()!!).onSuccess { if (it.isNotEmpty()) return@withContext Result.success(it) }.onFailure { lastErr = it }
            } else lastErr = r.exceptionOrNull()
        }
        Result.failure(lastErr ?: IllegalStateException("Оценки недоступны"))
    }

    private fun parseMarks(body: String): Result<List<MarksSubject>> = runCatching {
        val el = json.parseToJsonElement(body)
        when (el) {
            is JsonArray -> el.map { json.decodeFromJsonElement(MarksSubject.serializer(), it) }
            is JsonObject -> {
                val resp = json.decodeFromJsonElement(MarksResponse.serializer(), el)
                val list = resp.all()
                if (list.isNotEmpty()) list else {
                    val payload = el["payload"]
                    when (payload) {
                        is JsonArray -> payload.mapNotNull { runCatching { json.decodeFromJsonElement(MarksSubject.serializer(), it) }.getOrNull() }
                        is JsonObject -> {
                            val inner = payload["subjects"] ?: payload["disciplines"] ?: payload["items"]
                            if (inner is JsonArray) inner.mapNotNull { runCatching { json.decodeFromJsonElement(MarksSubject.serializer(), it) }.getOrNull() } else emptyList()
                        }
                        else -> emptyList()
                    }
                }
            }
            else -> emptyList()
        }
    }

    suspend fun getRating(studentId: String): Result<List<RatingItem>> = withContext(Dispatchers.IO) {
        val d = java.time.LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
        val candidates = mutableListOf<String>()
        for (sid in idsFor(studentId)) {
            candidates += listOf(
                "/api/ej/rating/v1/rank/rank?personId=$sid&date=$d",
                "/api/ej/rating/v1/rank/ranks?personId=$sid&date=$d",
                "/api/ej/rating/v1/rank?student_id=$sid&date=$d",
                "/api/ej/rating/v1/rank?person_id=$sid&date=$d",
                "/api/ej/rating/v1/rank/ranks?student_profile_id=$sid&date=$d",
                "/api/family/web/v1/rating?student_id=$sid",
                "/api/family/web/v1/rating?student_profile_id=$sid",
                "/api/ej/rating/v1/contest?student_profile_id=$sid",
                "/api/ej/rating/v1/contest/my?student_profile_id=$sid"
            )
        }
        var lastErr: Throwable? = null
        for (p in candidates) {
            val r = getRaw(p)
            if (r.isSuccess) {
                parseRating(r.getOrNull()!!).onSuccess { if (it.isNotEmpty()) return@withContext Result.success(it) }.onFailure { lastErr = it }
            } else lastErr = r.exceptionOrNull()
        }
        Result.failure(lastErr ?: IllegalStateException("Рейтинг недоступен"))
    }

    private fun parseRating(body: String): Result<List<RatingItem>> = runCatching {
        val el = json.parseToJsonElement(body)
        when (el) {
            is JsonArray -> el.map { json.decodeFromJsonElement(RatingItem.serializer(), it) }
            is JsonObject -> {
                val resp = json.decodeFromJsonElement(RatingResponse.serializer(), el)
                val list = resp.all()
                if (list.isNotEmpty()) list else {
                    val payload = el["payload"]
                    if (payload is JsonArray) payload.map { json.decodeFromJsonElement(RatingItem.serializer(), it) } else emptyList()
                }
            }
            else -> emptyList()
        }
    }
}
