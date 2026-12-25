package com.hanbit.api.post

import com.hanbit.api.common.badRequest
import com.hanbit.api.media.MediaUploadService
import com.hanbit.api.media.PraiseFileContent
import com.hanbit.api.media.UploadedImageUsage
import com.hanbit.api.media.UploadedMedia
import com.hanbit.api.media.UploadedMediaRepository
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.server.ResponseStatusException
import java.time.Clock
import java.time.Instant

/**
 * 교인 전용(MEMBERS) 게시글 이미지의 접근 정책. 파일 읽기·이동은 [MediaUploadService], 여기서는
 * "이 이미지가 어느 글의 것이고, 요청자가 그 글을 볼 수 있는가"만 판단한다.
 */
@Service
class MembersImageService(
    private val posts: PostRepository,
    private val media: UploadedMediaRepository,
    private val files: MediaUploadService,
    private val usage: UploadedImageUsage,
    private val clock: Clock,
) {
    /** 업로드 직후 업로더를 기록한다. 이 기록이 있어야 교인 전용 글에 쓸 수 있다. */
    @Transactional
    fun registerUpload(url: String, uploaderUserId: Long) {
        val ref = files.parseUploadedImageUrl(url) ?: return
        media.save(UploadedMedia(id = ref.mediaId, uploaderUserId = uploaderUserId, createdAt = Instant.now(clock)))
    }

    /**
     * 교인 전용 글에 실릴 이미지를 그 글에 묶고, 공개 폴더에서 members/ 로 옮긴 뒤 인증 서빙 URL 로 바꾼다.
     * 글 생성·수정 트랜잭션 안에서만 부른다. 외부 URL 은 그대로 두고, 같은 글의 재저장에는 멱등하다.
     *
     * 남이 올렸거나, 다른 교인 전용 글에 묶였거나, 공개 글·행사·프로필 등에서도 쓰는 이미지는 400 — 허용하면
     * (1) 그 화면의 이미지를 members/ 로 옮겨 깨뜨리거나 (2) 숨김·삭제된 글의 이미지를 새 글로 되살릴 수 있다.
     * 파일 이동은 롤백되지 않지만 "공개 → 비공개" 방향이라 실패해도 노출되지 않고, 같은 URL 로 다시 저장하면 이어진다.
     *
     * [currentImages] 수정 전 글의 이미지. 백필이 건너뛴 기존 이미지 때문에 글 수정 자체가 막히지 않게 한다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    fun protectForPost(
        images: List<String>,
        postId: String,
        authorUserId: Long,
        currentImages: List<String> = emptyList(),
    ): List<String> = images.map { url ->
        val ref = files.parseUploadedImageUrl(url) ?: return@map url
        val row = media.findByIdForUpdate(ref.mediaId)
        if (row == null) {
            if (url in currentImages) return@map url
            // 경로 모양만 같은 외부 이미지는 우리 파일이 아니므로 건드리지 않는다.
            if (!ref.ownHost && !files.hasUploadedImage(ref.mediaId)) return@map url
            badRequest(REUPLOAD_MESSAGE)
        }
        if (row.membersPostId != postId) {
            if (row.membersPostId != null || row.uploaderUserId != authorUserId) badRequest(REUPLOAD_MESSAGE)
            if (usage.isUsedOutsideMembersPosts(ref.mediaId)) badRequest(REUPLOAD_MESSAGE)
            row.membersPostId = postId
        }
        files.moveToMembers(ref.mediaId)
        files.membersImageUrl(ref)
    }

    /**
     * 인증 서빙용 로드. 글 상세와 같은 규칙([Post.isViewableBy])으로 판정하므로 숨김·삭제된 글의 이미지는
     * 주소를 알아도 404 다. 글에서 뺀 이미지도 404. 이유를 구분해 알려 주지 않는다.
     */
    fun load(filename: String, viewerId: Long): PraiseFileContent {
        val mediaId = files.membersMediaId(filename) ?: notFound()
        val postId = media.findById(mediaId).orElse(null)?.membersPostId ?: notFound()
        val post = posts.findById(postId).orElse(null) ?: notFound()
        val stillUsed = post.images.any { files.parseUploadedImageUrl(it)?.mediaId == mediaId }
        if (!stillUsed || !post.isViewableBy(viewerId)) notFound()
        return files.readMembersFile(filename)
    }

    /**
     * 기능 도입 전 교인 전용 글을 한 건 정리한다: 공개 폴더에 남은 이미지를 옮기고, 글-이미지 연결을 채운다.
     * 공개 글·행사·프로필 등에서도 쓰는 이미지는 옮기면 거기서 깨지므로 건너뛰고 경고만 남긴다(주소는 공개로 남는다).
     * 멱등하다. 내용 수정이 아니므로 updatedAt 은 건드리지 않는다.
     */
    @Transactional
    fun backfill(postId: String): Boolean {
        val post = posts.findByIdForUpdate(postId) ?: return false
        if (post.visibility != PostVisibility.MEMBERS) return false
        var linked = false
        val images = post.images.map { url ->
            val ref = files.parseUploadedImageUrl(url) ?: return@map url
            if (!files.hasUploadedImage(ref.mediaId)) return@map url
            val row = media.findByIdForUpdate(ref.mediaId)
            if (row?.membersPostId != post.id) {
                // 이미 옮겨진(members 주소) 이미지는 다른 화면이 쓰더라도 공개 폴더에 없으므로 연결만 채운다.
                val conflict = row?.membersPostId != null ||
                    (!ref.membersOnly && usage.isUsedOutsideMembersPosts(ref.mediaId))
                if (conflict) {
                    log.warn("members image backfill skipped: post={} media={} is used elsewhere", post.id, ref.mediaId)
                    return@map url
                }
                if (row != null) {
                    row.membersPostId = post.id
                } else {
                    media.save(UploadedMedia(ref.mediaId, post.authorUserId, post.id, Instant.now(clock)))
                }
                linked = true
            }
            files.moveToMembers(ref.mediaId)
            files.membersImageUrl(ref)
        }
        if (images != post.images) post.images = images
        return linked
    }

    private fun notFound(): Nothing = throw ResponseStatusException(HttpStatus.NOT_FOUND, "file not found")

    private companion object {
        private val log = LoggerFactory.getLogger(MembersImageService::class.java)
        const val REUPLOAD_MESSAGE = "이 이미지는 교인만 공개 글에 쓸 수 없습니다. 이미지를 다시 올려 주세요."
    }
}
