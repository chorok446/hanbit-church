package com.hanbit.api.auth

import com.hanbit.api.cellgroup.CellGroup
import com.hanbit.api.cellgroup.CellGroupMeeting
import com.hanbit.api.cellgroup.CellGroupMeetingRepository
import com.hanbit.api.cellgroup.CellGroupMember
import com.hanbit.api.cellgroup.CellGroupMemberRepository
import com.hanbit.api.cellgroup.CellGroupRepository
import com.hanbit.api.cellgroup.CellMeetingAttendance
import com.hanbit.api.devotion.Devotion
import com.hanbit.api.devotion.DevotionComment
import com.hanbit.api.devotion.DevotionCommentRepository
import com.hanbit.api.devotion.DevotionRepository
import com.hanbit.api.event.Event
import com.hanbit.api.event.EventBody
import com.hanbit.api.event.EventComment
import com.hanbit.api.event.EventCommentRepository
import com.hanbit.api.event.EventParticipant
import com.hanbit.api.event.EventParticipantRepository
import com.hanbit.api.event.EventRepository
import com.hanbit.api.notification.Notification
import com.hanbit.api.notification.NotificationRepository
import com.hanbit.api.notification.NotificationType
import com.hanbit.api.post.Author
import com.hanbit.api.post.Post
import com.hanbit.api.post.PostBookmark
import com.hanbit.api.post.PostBookmarkRepository
import com.hanbit.api.post.PostComment
import com.hanbit.api.post.PostCommentRepository
import com.hanbit.api.post.PostLike
import com.hanbit.api.post.PostLikeRepository
import com.hanbit.api.post.PostRepository
import com.hanbit.api.praise.PraiseAssignment
import com.hanbit.api.praise.PraiseAssignmentRepository
import com.hanbit.api.security.JwtService
import jakarta.persistence.EntityManager
import tools.jackson.databind.json.JsonMapper
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AccountDeletionTest(
    @param:Autowired private val mvc: MockMvc,
    @param:Autowired private val mapper: JsonMapper,
    @param:Autowired private val users: UserRepository,
    @param:Autowired private val encoder: PasswordEncoder,
    @param:Autowired private val jwt: JwtService,
    @param:Autowired private val posts: PostRepository,
    @param:Autowired private val postComments: PostCommentRepository,
    @param:Autowired private val likes: PostLikeRepository,
    @param:Autowired private val bookmarks: PostBookmarkRepository,
    @param:Autowired private val events: EventRepository,
    @param:Autowired private val eventComments: EventCommentRepository,
    @param:Autowired private val participants: EventParticipantRepository,
    @param:Autowired private val notifications: NotificationRepository,
    @param:Autowired private val devotions: DevotionRepository,
    @param:Autowired private val devotionComments: DevotionCommentRepository,
    @param:Autowired private val assignments: PraiseAssignmentRepository,
    @param:Autowired private val cellGroups: CellGroupRepository,
    @param:Autowired private val cellGroupMembers: CellGroupMemberRepository,
    @param:Autowired private val cellGroupMeetings: CellGroupMeetingRepository,
    @param:Autowired private val entityManager: EntityManager,
) {
    private fun saveUser(
        email: String,
        password: String = "Current1!",
        deletedAt: Instant? = null,
    ): User = users.saveAndFlush(
        User(
            email = email,
            passwordHash = encoder.encode(password)!!,
            name = "탈퇴 전 사용자",
            verified = true,
            deletedAt = deletedAt,
        ),
    )

    private fun token(user: User) = jwt.issue(user)

    private fun deleteAccount(
        user: User,
        currentPassword: String,
        confirmText: String,
        authenticated: Boolean = true,
    ) = mvc.delete("/api/auth/me") {
        if (authenticated) headers { add("Authorization", "Bearer ${token(user)}") }
        contentType = MediaType.APPLICATION_JSON
        content = mapper.writeValueAsString(DeleteAccountRequest(currentPassword, confirmText))
    }

    private fun login(email: String, password: String) = mvc.post("/api/auth/login") {
        contentType = MediaType.APPLICATION_JSON
        content = mapper.writeValueAsString(LoginRequest(email, password))
    }

    @Test
    fun `비로그인 계정 탈퇴는 401`() {
        val user = saveUser("delete-unauthorized@hanbit.com")

        deleteAccount(user, "Current1!", "탈퇴합니다", authenticated = false)
            .andExpect { status { isUnauthorized() } }
    }

    @Test
    fun `탈퇴 요청은 비밀번호와 확인 문구를 검증하고 실패하면 계정을 유지한다`() {
        val email = "delete-validation@hanbit.com"
        val user = saveUser(email)
        val originalHash = user.passwordHash
        val invalidRequests = listOf(
            "" to "탈퇴합니다",
            "Current1!" to "",
            "Current1!" to "탈퇴할게요",
            "Wrong1!x" to "탈퇴합니다",
        )

        invalidRequests.forEach { (password, confirmation) ->
            deleteAccount(user, password, confirmation)
                .andExpect { status { isBadRequest() } }
        }

        val active = users.findById(requireNotNull(user.id)).orElseThrow()
        assertThat(active.deletedAt).isNull()
        assertThat(active.email).isEqualTo(email)
        assertThat(active.passwordHash).isEqualTo(originalHash)
        login(email, "Current1!").andExpect { status { isOk() } }
    }

    @Test
    fun `탈퇴하면 계정과 작성자만 익명화하고 관련 데이터와 딥링크를 유지한다`() {
        val originalEmail = "delete-success@hanbit.com"
        val user = saveUser(originalEmail)
        val userId = requireNotNull(user.id)
        val oldHash = user.passwordHash
        val oldToken = token(user)
        val suffix = UUID.randomUUID().toString()

        val postId = "delete-post-$suffix"
        posts.saveAndFlush(
            Post(
                id = postId,
                author = Author("탈퇴 전 사용자", true),
                time = "방금",
                text = "탈퇴 후에도 유지되는 게시글 $suffix",
                tags = emptyList(),
                images = emptyList(),
                likes = 2,
                comments = 1,
                seq = 10,
                authorUserId = userId,
            ),
        )
        val legacyPostId = "delete-legacy-post-$suffix"
        posts.saveAndFlush(
            Post(
                legacyPostId, Author("동명이인", false), "방금", "legacy", emptyList(), emptyList(), 0, 0,
                authorUserId = null,
            ),
        )
        val postCommentId = "delete-post-comment-$suffix"
        postComments.saveAndFlush(
            PostComment(
                postCommentId, postId, Author("탈퇴 전 사용자", true), "게시글 댓글 유지", "방금",
                seq = 20, authorUserId = userId,
            ),
        )
        likes.saveAndFlush(PostLike("delete-like-me-$suffix", postId, userId))
        likes.saveAndFlush(PostLike("delete-like-other-$suffix", postId, 2L))
        bookmarks.saveAndFlush(PostBookmark("delete-bookmark-me-$suffix", postId, userId))
        bookmarks.saveAndFlush(PostBookmark("delete-bookmark-other-$suffix", postId, 2L))

        val eventId = "delete-event-$suffix"
        events.saveAndFlush(
            Event(
                id = eventId,
                status = "open",
                title = "탈퇴 후에도 유지되는 행사 $suffix",
                summary = "요약",
                thumb = "https://example.com/thumb.png",
                recruitStart = "2026-06-01",
                recruitEnd = "2026-07-31",
                runStart = "2026-08-01",
                runEnd = "2026-08-31",
                capacity = 10,
                joined = 2,
                daysLeftLabel = "모집 중",
                author = Author("탈퇴 전 사용자", true),
                body = EventBody("소개", listOf("본문 유지"), emptyList()),
                seq = 10,
                authorUserId = userId,
            ),
        )
        val eventCommentId = "delete-event-comment-$suffix"
        eventComments.saveAndFlush(
            EventComment(
                eventCommentId, eventId, Author("탈퇴 전 사용자", true), "행사 댓글 유지",
                Instant.parse("2026-06-30T00:00:00Z"), authorUserId = userId,
            ),
        )
        participants.saveAndFlush(EventParticipant("delete-participant-me-$suffix", eventId, userId))
        participants.saveAndFlush(EventParticipant("delete-participant-other-$suffix", eventId, 2L))
        val notificationId = "delete-notification-$suffix"
        notifications.saveAndFlush(
            Notification(
                id = notificationId,
                userId = userId,
                type = NotificationType.POST_COMMENT_CREATED,
                title = "알림 유지",
                body = "본문",
                href = "/posts/$postId?commentId=$postCommentId",
                readAt = null,
                createdAt = Instant.parse("2026-06-30T00:00:00Z"),
                time = "방금",
                seq = 1,
            ),
        )

        deleteAccount(user, "Current1!", "탈퇴합니다").andExpect {
            status { isOk() }
            jsonPath("$.deleted") { value(true) }
            jsonPath("$.token") { doesNotExist() }
            jsonPath("$.passwordHash") { doesNotExist() }
            jsonPath("$.currentPassword") { doesNotExist() }
        }

        val deleted = users.findById(userId).orElseThrow()
        assertThat(deleted.deletedAt).isNotNull()
        assertThat(deleted.email).isNotEqualTo(originalEmail).endsWith("@deleted.local")
        assertThat(deleted.name).isEqualTo("탈퇴한 사용자")
        assertThat(deleted.passwordHash).isNotEqualTo(oldHash).doesNotContain("Current1!")
        assertThat(encoder.matches("Current1!", deleted.passwordHash)).isFalse()

        assertThat(posts.findById(postId).orElseThrow().author.name).isEqualTo("탈퇴한 사용자")
        assertThat(posts.findById(postId).orElseThrow().author.verified).isFalse()
        assertThat(posts.findById(postId).orElseThrow().text).contains("유지되는 게시글")
        assertThat(posts.findById(legacyPostId).orElseThrow().author.name).isEqualTo("동명이인")
        assertThat(postComments.findById(postCommentId).orElseThrow().author.name).isEqualTo("탈퇴한 사용자")
        assertThat(postComments.findById(postCommentId).orElseThrow().author.verified).isFalse()
        assertThat(postComments.findById(postCommentId).orElseThrow().text).isEqualTo("게시글 댓글 유지")
        assertThat(events.findById(eventId).orElseThrow().author.name).isEqualTo("탈퇴한 사용자")
        assertThat(events.findById(eventId).orElseThrow().author.verified).isFalse()
        assertThat(events.findById(eventId).orElseThrow().body.paragraphs).containsExactly("본문 유지")
        assertThat(eventComments.findById(eventCommentId).orElseThrow().author.name).isEqualTo("탈퇴한 사용자")
        assertThat(eventComments.findById(eventCommentId).orElseThrow().author.verified).isFalse()
        assertThat(eventComments.findById(eventCommentId).orElseThrow().text).isEqualTo("행사 댓글 유지")
        assertThat(likes.countByPostId(postId)).isEqualTo(2)
        assertThat(bookmarks.countByPostId(postId)).isEqualTo(2)
        assertThat(participants.countByEventId(eventId)).isEqualTo(2)
        assertThat(notifications.existsById(notificationId)).isTrue()

        mvc.get("/api/auth/me") { headers { add("Authorization", "Bearer $oldToken") } }
            .andExpect { status { isUnauthorized() } }
        mvc.post("/api/posts") {
            headers { add("Authorization", "Bearer $oldToken") }
            contentType = MediaType.APPLICATION_JSON
            content = """{"text":"사용 불가"}"""
        }.andExpect { status { isUnauthorized() } }
        mvc.get("/api/posts/$postId") { headers { add("Authorization", "Bearer $oldToken") } }
            .andExpect { status { isUnauthorized() } }
        login(originalEmail, "Current1!").andExpect { status { isUnauthorized() } }

        mvc.get("/api/posts/$postId").andExpect {
            status { isOk() }
            jsonPath("$.author.name") { value("탈퇴한 사용자") }
        }
        mvc.get("/api/posts/$postId/comments/page").andExpect {
            status { isOk() }
            jsonPath("$.content[0].author.name") { value("탈퇴한 사용자") }
            jsonPath("$.content[0].ownedByMe") { value(false) }
        }
        mvc.get("/api/posts/$postId/comments/$postCommentId/page").andExpect { status { isOk() } }
        mvc.get("/api/events/$eventId").andExpect {
            status { isOk() }
            jsonPath("$.author.name") { value("탈퇴한 사용자") }
        }
        mvc.get("/api/events/$eventId/comments").andExpect {
            status { isOk() }
            jsonPath("$.content[0].author.name") { value("탈퇴한 사용자") }
            jsonPath("$.content[0].ownedByMe") { value(false) }
        }
        mvc.get("/api/events/$eventId/comments/$eventCommentId/page")
            .andExpect { status { isOk() } }
        mvc.get("/api/posts/search") { param("q", suffix) }.andExpect {
            status { isOk() }
            jsonPath("$.content[0].author.name") { value("탈퇴한 사용자") }
        }
        mvc.get("/api/events/search") { param("q", suffix) }.andExpect {
            status { isOk() }
            jsonPath("$.content[0].author.name") { value("탈퇴한 사용자") }
        }

        val signup = mvc.post("/api/auth/signup") {
            contentType = MediaType.APPLICATION_JSON
            content = mapper.writeValueAsString(SignupRequest(originalEmail, "NewPassword2@", "새 사용자"))
        }.andExpect { status { isCreated() } }.andReturn().response
        val newToken = mapper.readTree(signup.contentAsString).get("token").asString()
        val newUser = users.findByEmail(originalEmail) ?: error("re-created user missing")
        assertThat(newUser.id).isNotEqualTo(userId)

        mvc.get("/api/posts/$postId") { headers { add("Authorization", "Bearer $newToken") } }.andExpect {
            status { isOk() }
            jsonPath("$.ownedByMe") { value(false) }
        }
        mvc.get("/api/events/$eventId") { headers { add("Authorization", "Bearer $newToken") } }.andExpect {
            status { isOk() }
            jsonPath("$.ownedByMe") { value(false) }
        }
    }

    @Test
    fun `deletedAt이 있는 사용자는 익명화 이메일을 알아도 로그인할 수 없다`() {
        val email = "already-deleted@deleted.local"
        saveUser(email, password = "Known1!x", deletedAt = Instant.parse("2026-06-30T00:00:00Z"))

        login(email, "Known1!x").andExpect { status { isUnauthorized() } }
    }

    @Test
    fun `탈퇴하면 큐티·찬양팀·목장에 남은 이름과 계정 부가 정보도 정리한다`() {
        val user = saveUser("delete-everywhere@hanbit.com")
        val userId = requireNotNull(user.id)
        user.profileImageUrl = "https://example.com/me.png"
        user.totpSecret = "SECRET"
        user.praiseRole = PraiseRole.MEMBER.name
        user.praiseParts = listOf(PraisePart.VOCAL.name)
        users.saveAndFlush(user)
        val suffix = UUID.randomUUID().toString()
        val now = Instant.parse("2026-06-30T00:00:00Z")

        val devotionId = "delete-dv-$suffix"
        devotions.saveAndFlush(
            Devotion(
                id = devotionId, devotionDate = LocalDate.of(2001, 1, 2), verseRef = "시편 1:1", verseText = "본문",
                meditation = "묵상", authorName = "초청 설교자", authorUserId = userId, createdAt = now, updatedAt = now,
            ),
        )
        val commentId = "delete-dvc-$suffix"
        devotionComments.saveAndFlush(DevotionComment(commentId, devotionId, user.name, userId, "은혜", now))
        val assignmentId = "delete-pa-$suffix"
        assignments.saveAndFlush(PraiseAssignment(assignmentId, "ps-$suffix", userId, user.name, PraisePart.VOCAL.name))
        val groupId = "delete-cg-$suffix"
        cellGroups.saveAndFlush(CellGroup(groupId, "목장", leaderUserId = userId, createdAt = now, updatedAt = now))
        cellGroupMembers.saveAndFlush(CellGroupMember("delete-cgm-$suffix", groupId, userId, user.name, joinedAt = now))
        val meetingId = "delete-cgmt-$suffix"
        cellGroupMeetings.saveAndFlush(
            CellGroupMeeting(
                id = meetingId, cellGroupId = groupId, title = "모임", meetAt = now,
                attendance = listOf(
                    CellMeetingAttendance(userId, user.name),
                    CellMeetingAttendance(2L, "다른 교인"),
                ),
                createdAt = now, updatedAt = now,
            ),
        )

        deleteAccount(user, "Current1!", "탈퇴합니다").andExpect { status { isOk() } }
        entityManager.flush()
        entityManager.clear()

        val deleted = users.findById(userId).orElseThrow()
        assertThat(deleted.profileImageUrl).isNull()
        assertThat(deleted.totpSecret).isNull()
        assertThat(deleted.praiseRole).isNull()
        assertThat(deleted.praiseParts).isNull()
        // 본인 이름이 아닌 표시 이름(초청 설교자)은 그대로 둔다.
        assertThat(devotions.findById(devotionId).orElseThrow().authorName).isEqualTo("초청 설교자")
        assertThat(devotionComments.findById(commentId).orElseThrow().authorName).isEqualTo("탈퇴한 사용자")
        assertThat(assignments.findById(assignmentId).orElseThrow().displayName).isEqualTo("탈퇴한 사용자")
        assertThat(cellGroups.findById(groupId).orElseThrow().leaderUserId).isNull()
        assertThat(cellGroupMembers.findByUserId(userId)).isEmpty()
        assertThat(cellGroupMeetings.findById(meetingId).orElseThrow().attendance?.map { it.displayName })
            .containsExactly("탈퇴한 사용자", "다른 교인")
    }
}
