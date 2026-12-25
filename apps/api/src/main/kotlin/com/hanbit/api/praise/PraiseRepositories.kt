package com.hanbit.api.praise

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.Instant

interface PraiseSetlistRepository : JpaRepository<PraiseSetlist, String>

interface PraiseAssignmentRepository : JpaRepository<PraiseAssignment, String> {
    fun findBySetlistId(setlistId: String): List<PraiseAssignment>
    fun findBySetlistIdIn(setlistIds: Collection<String>): List<PraiseAssignment>
    fun findBySetlistIdAndUserId(setlistId: String, userId: Long): List<PraiseAssignment>
    fun deleteBySetlistId(setlistId: String)

    /** 탈퇴 익명화. 지난 콘티의 배정 기록은 남기고 이름만 바꾼다. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update PraiseAssignment a set a.displayName = :name where a.userId = :userId")
    fun anonymizeMember(@Param("userId") userId: Long, @Param("name") name: String): Int
}

interface PraiseScheduleRepository : JpaRepository<PraiseSchedule, String> {
    // 전체(과거 포함) 일정을 DB 정렬로 가져온다 — idx_praise_schedules_start_at 를 탄다.
    fun findAllByOrderByStartAtAsc(): List<PraiseSchedule>
    fun findByStartAtGreaterThanEqualOrderByStartAtAsc(from: Instant): List<PraiseSchedule>
    fun findByVisibilityInAndStartAtGreaterThanEqualOrderByStartAtAsc(
        visibilities: Collection<String>,
        from: Instant,
    ): List<PraiseSchedule>
}
