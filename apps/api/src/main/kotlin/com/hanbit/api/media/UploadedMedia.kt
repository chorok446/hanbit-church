package com.hanbit.api.media

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.LockModeType
import jakarta.persistence.Table
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.Instant

/** 업로드 이미지 한 장(원본+썸네일)의 업로더와, 이 이미지를 쓰는 교인 전용 글. */
@Entity
@Table(name = "uploaded_media")
class UploadedMedia(
    /** 저장 파일명의 UUID 부분. */
    @Id @Column(length = 36) val id: String,
    @Column(name = "uploader_user_id") val uploaderUserId: Long? = null,
    @Column(name = "members_post_id", length = 64) var membersPostId: String? = null,
    @Column(name = "created_at", nullable = false) val createdAt: Instant = Instant.EPOCH,
)

interface UploadedMediaRepository : JpaRepository<UploadedMedia, String> {
    /** 같은 이미지를 두 글이 동시에 가져가지 못하게 row 를 잠그고 읽는다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from UploadedMedia m where m.id = :id")
    fun findByIdForUpdate(@Param("id") id: String): UploadedMedia?
}
