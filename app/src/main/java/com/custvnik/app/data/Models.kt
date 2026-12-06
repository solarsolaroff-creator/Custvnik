package com.custvnik.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class Profile(
    val id: Long? = null,
    @SerialName("student_id") val studentId: Long? = null,
    @SerialName("student_profile_id") val studentProfileId: Long? = null,
    @SerialName("user_id") val userId: Long? = null,
    @SerialName("contract_id") val contractId: Long? = null,
    @SerialName("contingent_guid") val contingentGuid: String? = null,
    @SerialName("first_name") val firstName: String? = null,
    @SerialName("last_name") val lastName: String? = null,
    @SerialName("middle_name") val middleName: String? = null,
    val name: String? = null,
    @SerialName("short_name") val shortName: String? = null,
    val email: String? = null,
    val phone: String? = null,
    val school: School? = null,
    @SerialName("school_name") val schoolName: String? = null,
    @SerialName("class_name") val className: String? = null,
    @SerialName("class_unit_name") val classUnitName: String? = null,
    val children: List<Profile> = emptyList(),
    val profiles: List<Profile> = emptyList()
) {
    fun displayName(): String {
        val parts = listOfNotNull(lastName, firstName, middleName).filter { it.isNotBlank() }
        if (parts.isNotEmpty()) return parts.joinToString(" ")
        return name ?: shortName ?: "Ученик"
    }
    fun bestStudentId(): String? = (studentProfileId ?: studentId ?: contractId ?: id)?.toString()
    fun initials(): String {
        val p = displayName().trim().split(" ").filter { it.isNotBlank() }
        return when { p.size >= 2 -> "${p[0].first()}${p[1].first()}".uppercase(); p.isNotEmpty() -> p[0].take(2).uppercase(); else -> "У" }
    }
}

@Serializable
data class School(val id: Long? = null, val name: String? = null, @SerialName("short_name") val shortName: String? = null)

@Serializable
data class ScheduleResponse(
    val activities: List<Activity> = emptyList(),
    val response: List<Activity> = emptyList(),
    val lessons: List<Activity> = emptyList(),
    val days: List<DaySchedule> = emptyList()
) {
    fun allActivities(): List<Activity> = when {
        activities.isNotEmpty() -> activities
        response.isNotEmpty() -> response
        lessons.isNotEmpty() -> lessons
        days.isNotEmpty() -> days.flatMap { it.activities + it.lessons + it.events }
        else -> emptyList()
    }
}

@Serializable
data class DaySchedule(
    val date: String? = null,
    val activities: List<Activity> = emptyList(),
    val lessons: List<Activity> = emptyList(),
    val events: List<Activity> = emptyList()
)

@Serializable
data class Activity(
    val id: Long? = null,
    @SerialName("begin_utc") val beginUtc: String? = null,
    @SerialName("end_utc") val endUtc: String? = null,
    @SerialName("begin_time") val beginTime: String? = null,
    @SerialName("end_time") val endTime: String? = null,
    @SerialName("subject_name") val subjectName: String? = null,
    val subject: SubjectRef? = null,
    @SerialName("room_number") val roomNumber: String? = null,
    @SerialName("room_name") val roomName: String? = null,
    val room: String? = null,
    @SerialName("lesson_number") val lessonNumber: Int? = null,
    val number: Int? = null,
    val teacher: PersonRef? = null,
    val teachers: List<PersonRef> = emptyList(),
    @SerialName("homework") val homework: String? = null,
    val marks: List<MarkRef> = emptyList()
) {
    fun title(): String = subjectName ?: subject?.name ?: "Урок"
    fun roomLabel(): String = roomNumber ?: roomName ?: room ?: ""
    fun timeStart(): String = beginTime ?: extractTime(beginUtc) ?: ""
    fun timeEnd(): String = endTime ?: extractTime(endUtc) ?: ""
    fun teacherName(): String = teacher?.displayName() ?: teachers.firstOrNull()?.displayName() ?: ""
    fun lessonNum(): Int? = lessonNumber ?: number
}

@Serializable
data class SubjectRef(val id: Long? = null, val name: String? = null)

@Serializable
data class PersonRef(
    @SerialName("first_name") val firstName: String? = null,
    @SerialName("last_name") val lastName: String? = null,
    @SerialName("middle_name") val middleName: String? = null,
    val name: String? = null
) {
    fun displayName(): String {
        val parts = listOfNotNull(lastName, firstName, middleName).filter { it.isNotBlank() }
        return if (parts.isNotEmpty()) parts.joinToString(" ") else name ?: ""
    }
}

@Serializable
data class MarkRef(
    val value: String? = null,
    val name: String? = null,
    @SerialName("mark_value") val markValue: String? = null,
    val weight: Int? = null,
    val comment: String? = null
) { fun display(): String = value ?: markValue ?: name ?: "" }

@Serializable
data class HomeworkItem(
    val description: String? = null,
    @SerialName("homework") val homeworkText: String? = null,
    val subject: SubjectRef? = null,
    @SerialName("subject_name") val subjectName: String? = null,
    val date: String? = null,
    @SerialName("date_assigned_on") val dateAssignedOn: String? = null,
    @SerialName("date_prepared_for") val datePreparedFor: String? = null,
    @SerialName("is_done") val isDone: Boolean? = null
) {
    fun subjectTitle(): String = subjectName ?: subject?.name ?: "Предмет"
    fun text(): String = description ?: homeworkText ?: "Без описания"
    fun dueDate(): String = datePreparedFor ?: date ?: ""
}

@Serializable
data class HomeworkResponse(
    val payload: List<HomeworkItem> = emptyList(),
    val items: List<HomeworkItem> = emptyList(),
    val homeworks: List<HomeworkItem> = emptyList(),
    val response: List<HomeworkItem> = emptyList()
) { fun all(): List<HomeworkItem> = listOf(payload, items, homeworks, response).firstOrNull { it.isNotEmpty() } ?: emptyList() }

@Serializable
data class MarksSubject(
    @SerialName("subject_name") val subjectName: String? = null,
    val subject: SubjectRef? = null,
    @SerialName("average") val average: String? = null,
    @SerialName("average_mark") val averageMark: String? = null,
    @SerialName("avg_five") val avgFive: String? = null,
    val marks: List<MarkRef> = emptyList(),
    val periods: List<PeriodMark> = emptyList(),
    @SerialName("final_mark") val finalMark: String? = null
) {
    fun title(): String = subjectName ?: subject?.name ?: "Предмет"
    fun avg(): String = average ?: averageMark ?: avgFive ?: ""
}

@Serializable
data class PeriodMark(val name: String? = null, val value: String? = null, @SerialName("mark_value") val markValue: String? = null)

@Serializable
data class MarksResponse(
    val payload: List<MarksSubject> = emptyList(),
    val subjects: List<MarksSubject> = emptyList(),
    val items: List<MarksSubject> = emptyList(),
    val response: List<MarksSubject> = emptyList()
) { fun all(): List<MarksSubject> = listOf(payload, subjects, items, response).firstOrNull { it.isNotEmpty() } ?: emptyList() }

@Serializable
data class RatingItem(
    @SerialName("student_id") val studentId: Long? = null,
    @SerialName("person_id") val personId: Long? = null,
    val rank: Int? = null,
    val place: Int? = null,
    val position: Int? = null,
    @SerialName("first_name") val firstName: String? = null,
    @SerialName("last_name") val lastName: String? = null,
    @SerialName("middle_name") val middleName: String? = null,
    val name: String? = null,
    @SerialName("short_name") val shortName: String? = null,
    @SerialName("average_mark") val averageMark: String? = null,
    @SerialName("avg_mark") val avgMark: String? = null,
    val score: String? = null,
    val points: String? = null,
    @SerialName("class_name") val className: String? = null
) {
    fun displayName(): String {
        val parts = listOfNotNull(lastName, firstName, middleName).filter { it.isNotBlank() }
        if (parts.isNotEmpty()) return parts.joinToString(" ")
        return name ?: shortName ?: "Ученик"
    }
    fun bestStudentId(): String? = (studentProfileId ?: studentId ?: contractId ?: id)?.toString()
    fun placeValue(): Int = rank ?: place ?: position ?: 0
    fun scoreValue(): String = averageMark ?: avgMark ?: score ?: points ?: "—"
}

@Serializable
data class RatingResponse(
    val payload: List<RatingItem> = emptyList(),
    val items: List<RatingItem> = emptyList(),
    val rating: List<RatingItem> = emptyList(),
    val response: List<RatingItem> = emptyList(),
    val list: List<RatingItem> = emptyList()
) { fun all(): List<RatingItem> = listOf(payload, items, rating, response, list).firstOrNull { it.isNotEmpty() } ?: emptyList() }

fun extractTime(iso: String?): String? {
    if (iso.isNullOrBlank()) return null
    val m = Regex("""T(\d{2}:\d{2})""").find(iso)
    if (m != null) return m.groupValues[1]
    return Regex("""\b(\d{2}:\d{2})\b""").find(iso)?.groupValues?.get(1)
}
