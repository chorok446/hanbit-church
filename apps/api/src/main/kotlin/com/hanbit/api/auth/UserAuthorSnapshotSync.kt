package com.hanbit.api.auth

import com.hanbit.api.cellgroup.CellGroupMeetingRepository
import com.hanbit.api.cellgroup.CellGroupMemberRepository
import com.hanbit.api.cellgroup.CellGroupRepository
import com.hanbit.api.devotion.DevotionCommentRepository
import com.hanbit.api.devotion.DevotionRepository
import com.hanbit.api.event.EventCommentRepository
import com.hanbit.api.event.EventProofRepository
import com.hanbit.api.event.EventRepository
import com.hanbit.api.post.PostCommentRepository
import com.hanbit.api.post.PostRepository
import com.hanbit.api.praise.PraiseAssignmentRepository
import org.springframework.stereotype.Service

/**
 * 사용자 작성물(게시글·댓글·행사·후기)에 박제된 author snapshot(이름·프로필 이미지) 전파를 전담한다.
 * 프로필 수정(syncProfile)과 탈퇴 익명화(anonymize)가 여러 저장소에 반복하던 것을 한곳에 모아,
 * AccountService 는 이 컴포넌트만 의존한다.
 *
 * 큐티 댓글·콘티 배정·목장 명단의 이름은 작성·배정 시점 기록이라 프로필 수정으로는 바꾸지 않지만,
 * 탈퇴 때는 개인정보처리방침대로 함께 지우거나 익명화한다. 이름을 저장하는 테이블을 늘리면 anonymize 에도 추가한다.
 */
@Service
class UserAuthorSnapshotSync(
    private val posts: PostRepository,
    private val postComments: PostCommentRepository,
    private val events: EventRepository,
    private val eventComments: EventCommentRepository,
    private val eventProofs: EventProofRepository,
    private val devotions: DevotionRepository,
    private val devotionComments: DevotionCommentRepository,
    private val praiseAssignments: PraiseAssignmentRepository,
    private val cellGroups: CellGroupRepository,
    private val cellGroupMembers: CellGroupMemberRepository,
    private val cellGroupMeetings: CellGroupMeetingRepository,
) {
    /** 프로필 수정 시 기존 작성물의 author 이름·이미지를 최신값으로 맞춘다. */
    fun syncProfile(userId: Long, name: String, profileImageUrl: String?) {
        posts.syncAuthorProfile(userId, name, profileImageUrl)
        postComments.syncAuthorProfile(userId, name, profileImageUrl)
        events.syncAuthorProfile(userId, name, profileImageUrl)
        eventComments.syncAuthorProfile(userId, name, profileImageUrl)
        eventProofs.syncAuthorProfile(userId, name, profileImageUrl)
    }

    /** 탈퇴 시 기존 작성물의 author 를 익명 이름으로 치환한다(이미지는 각 anonymizeAuthor 가 비운다). */
    fun anonymize(userId: Long, currentName: String, anonymizedName: String) {
        posts.anonymizeAuthor(userId, anonymizedName)
        postComments.anonymizeAuthor(userId, anonymizedName)
        events.anonymizeAuthor(userId, anonymizedName)
        eventComments.anonymizeAuthor(userId, anonymizedName)
        eventProofs.anonymizeAuthor(userId, anonymizedName)
        devotions.anonymizeAuthor(userId, currentName, anonymizedName)
        devotionComments.anonymizeAuthor(userId, anonymizedName)
        praiseAssignments.anonymizeMember(userId, anonymizedName)
        leaveCellGroups(userId, anonymizedName)
    }

    /** 목장 명단·리더 지정에서는 빼고, 지난 모임의 참석 기록은 인원수가 맞도록 이름만 바꾼다. */
    private fun leaveCellGroups(userId: Long, anonymizedName: String) {
        // 명단에서 먼저 빠진 뒤 탈퇴할 수도 있어 현재 소속 목장으로 좁히지 않고 참석 기록 전체에서 찾는다.
        // 참석은 JSON 문서라 bulk update 로 바꿀 수 없다.
        cellGroupMeetings.findByAttendanceIsNotNull().forEach { meeting ->
            val attendance = meeting.attendance.orEmpty()
            if (attendance.any { it.userId == userId }) {
                meeting.attendance = attendance.map {
                    if (it.userId == userId) it.copy(displayName = anonymizedName) else it
                }
            }
        }
        cellGroupMembers.deleteByUserId(userId)
        cellGroups.clearLeader(userId)
    }
}
