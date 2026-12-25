package com.hanbit.api.cellgroup

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface CellGroupRepository : JpaRepository<CellGroup, String> {
    fun findAllByOrderByNameAsc(): List<CellGroup>
    fun findByActiveTrueOrderByNameAsc(): List<CellGroup>

    /** 탈퇴한 리더의 지정을 푼다. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update CellGroup g set g.leaderUserId = null where g.leaderUserId = :userId")
    fun clearLeader(@Param("userId") userId: Long): Int
}

interface CellGroupMemberRepository : JpaRepository<CellGroupMember, String> {
    fun findByCellGroupId(cellGroupId: String): List<CellGroupMember>
    fun findByCellGroupIdIn(cellGroupIds: Collection<String>): List<CellGroupMember>
    fun findByUserId(userId: Long): List<CellGroupMember>
    fun existsByCellGroupIdAndUserId(cellGroupId: String, userId: Long): Boolean
    fun deleteByUserId(userId: Long)
    fun deleteByCellGroupId(cellGroupId: String)
}

interface CellGroupMeetingRepository : JpaRepository<CellGroupMeeting, String> {
    fun findByCellGroupIdOrderByMeetAtDesc(cellGroupId: String): List<CellGroupMeeting>
    fun findByAttendanceIsNotNull(): List<CellGroupMeeting>
    fun deleteByCellGroupId(cellGroupId: String)
}
