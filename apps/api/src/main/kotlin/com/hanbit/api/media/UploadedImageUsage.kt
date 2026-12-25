package com.hanbit.api.media

import jakarta.persistence.EntityManager
import org.springframework.stereotype.Repository

/**
 * 업로드 이미지를 교인 전용 글이 아닌 곳에서도 쓰는지 찾는다. 쓰고 있으면 members/ 로 옮길 수 없다 — 거기서 깨진다.
 *
 * 숨긴 글·행사도 포함한다(작성자가 보고, 숨김 해제로 다시 공개된다). 삭제된 글·행사는 되살아나지 않으므로 제외한다.
 * 업로드 URL 을 화면에 띄우는 컬럼을 새로 만들면 여기에 추가할 것.
 */
@Repository
class UploadedImageUsage(private val em: EntityManager) {
    fun isUsedOutsideMembersPosts(mediaId: String): Boolean =
        USAGE_QUERIES.any { jpql ->
            em.createQuery(jpql, Long::class.javaObjectType).setParameter("pattern", "%$mediaId%").singleResult > 0
        }

    private companion object {
        /** JSON 컬럼은 문자열로 바꿔 찾는다(PostSearchRepository 의 태그 검색과 같은 방식 — MySQL·H2 공용). */
        val USAGE_QUERIES = listOf(
            """select count(p) from Post p where p.deletedAt is null and p.visibility = 'PUBLIC'
               and (cast(p.images as string) like :pattern or cast(p.attachments as string) like :pattern or p.text like :pattern)""",
            """select count(e) from Event e where e.deletedAt is null
               and (e.thumb like :pattern or cast(e.body as string) like :pattern)""",
            "select count(p) from EventProof p where cast(p.images as string) like :pattern",
            "select count(s) from PraiseSetlist s where cast(s.songs as string) like :pattern",
            // 프로필 사진은 작성물마다 snapshot 으로도 복사된다.
            "select count(u) from User u where u.profileImageUrl like :pattern",
            "select count(p) from Post p where p.deletedAt is null and p.author.profileImageUrl like :pattern",
            "select count(c) from PostComment c where c.author.profileImageUrl like :pattern",
            "select count(e) from Event e where e.deletedAt is null and e.author.profileImageUrl like :pattern",
            "select count(c) from EventComment c where c.author.profileImageUrl like :pattern",
            "select count(p) from EventProof p where p.author.profileImageUrl like :pattern",
        )
    }
}
