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
    fun log(s: String) {
        synchronized(lines) {
            lines.addLast(s)
            while (lines.size > 60) lines.removeFirst()
        }
    }
    fun dump(): String = synchronized(lines) { lines.joinToString("\n") }
}

class Api(
    var host: String = "https://ms-edu.tatar.ru",
    var token: String = "",
    var cookieHeader: String = "",
    var webFetch: (suspend (String) -> Result<String>)? = null,
    var cookieProvider: (() -> String)? = null
) {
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
            if (r.isSuccess) return r
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val url = if (path.startsWith("http")) path else "$host$path"
                val resp = client.newCall(reqBuilder(url).get().build()).execute()
                resp.use {
                    val body = it.body?.string() ?: ""
                    ApiDebug.log("${it.code} $path")
                    val location = it.header("Location") ?: ""
                    val isLoginRedirect = location.contains("login") || location.contains("esia") || location.contains("auth")
                    if (it.code == 401 || it.code == 403 || (it.code in 300..399 && isLoginRedirect)) {
                        throw SessionExpiredException("Сессия истекла (HTTP ${it.code}). Нужно войти снова.")
                    }
                    if (!it.isSuccessful) error("HTTP ${it.code}: ${body.take(180)}")
                    val lower = body.take(200).lowercase()
                    if (lower.contains("<!doctype html") && lower.contains("login")) {
                        throw SessionExpiredException("Сессия истекла. Нужно войти снова.")
                    }
                    body
                }
            }.onFailure { ApiDebug.log("ERR $path -> ${it.message}") }
        }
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
                runCatching { json.decodeFromString<Profile>(body) }.onSuccess { return@withContext Result.success(it) }
                runCatching {
                    val obj = json.parseToJsonElement(body).jsonObject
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

    suspend fun getSchedule(studentId: String, date: LocalDate): Result<List<Activity>> = withContext(Dispatchers.IO) {
        val d = date.format(DateTimeFormatter.ISO_LOCAL_DATE)
        val candidates = listOf(
            "/api/family/web/v1/schedule?student_id=$studentId&date=$d",
            "/api/family/web/v1/schedule?student_profile_id=$studentId&date=$d",
            "/api/family/web/v1/schedule?student_id=$studentId&date_from=$d&date_to=$d",
            "/api/family/web/v1/schedule?student_profile_id=$studentId&date_from=$d&date_to=$d",
            "/api/family/web/v1/schedule/short?student_id=$studentId&dates=$d",
            "/api/family/web/v1/schedule/short?student_profile_id=$studentId&dates=$d"
        )
        var lastErr: Throwable? = null
        for (p in candidates) {
            val r = getRaw(p)
            if (r.isSuccess) {
                parseActivities(r.getOrNull()!!).onSuccess { return@withContext Result.success(it) }.onFailure { lastErr = it }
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
        val f = from.format(DateTimeFormatter.ISO_LOCAL_DATE)
        val t = to.format(DateTimeFormatter.ISO_LOCAL_DATE)
        val candidates = listOf(
            "/api/family/web/v1/homeworks?from=$f&to=$t&student_id=$studentId",
            "/api/family/web/v1/homeworks?from=$f&to=$t&student_profile_id=$studentId",
            "/api/family/web/v1/homeworks?student_id=$studentId&date_from=$f&date_to=$t",
            "/api/family/web/v1/homeworks?student_profile_id=$studentId&date_from=$f&date_to=$t",
            "/api/family/web/v1/homeworks/short?student_id=$studentId&from=$f&to=$t"
        )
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
        when (el) {
            is JsonArray -> el.map { json.decodeFromJsonElement(HomeworkItem.serializer(), it) }
            is JsonObject -> {
                val resp = json.decodeFromJsonElement(HomeworkResponse.serializer(), el)
                val list = resp.all()
                if (list.isNotEmpty()) list else {
                    val payload = el["payload"]
                    if (payload is JsonArray) payload.map { json.decodeFromJsonElement(HomeworkItem.serializer(), it) } else emptyList()
                }
            }
            else -> emptyList()
        }
    }

    suspend fun getMarks(studentId: String, from: LocalDate, to: LocalDate): Result<List<MarksSubject>> = withContext(Dispatchers.IO) {
        val f = from.format(DateTimeFormatter.ISO_LOCAL_DATE)
        val t = to.format(DateTimeFormatter.ISO_LOCAL_DATE)
        val candidates = listOf(
            "/api/family/web/v1/marks?student_id=$studentId&from=$f&to=$t",
            "/api/family/web/v1/marks?student_profile_id=$studentId&from=$f&to=$t",
            "/api/ej/report/family/v1/progress/grades?student_profile_id=$studentId&from=$f&to=$t",
            "/api/ej/report/family/v1/progress/json?student_profile_id=$studentId&from=$f&to=$t",
            "/api/family/web/v1/programs/parallel_curriculum/grades?student_id=$studentId",
            "/api/ej/mark/family/v1/marks?student_profile_id=$studentId&from=$f&to=$t",
            "/api/mark/family/v1/marks?student_profile_id=$studentId&from=$f&to=$t"
        )
        var lastErr: Throwable? = null
        for (p in candidates) {
            val r = getRaw(p)
            if (r.isSuccess) {
                parseMarks(r.getOrNull()!!).onSuccess { return@withContext Result.success(it) }.onFailure { lastErr = it }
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
        val candidates = listOf(
            "/api/ej/rating/v1/rank?student_id=$studentId",
            "/api/ej/rating/v1/rank/ranks?student_profile_id=$studentId",
            "/api/family/web/v1/rating?student_id=$studentId",
            "/api/family/web/v1/rating?student_profile_id=$studentId",
            "/api/ej/rating/v1/contest?student_profile_id=$studentId",
            "/api/ej/rating/v1/contest/my?student_profile_id=$studentId"
        )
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
