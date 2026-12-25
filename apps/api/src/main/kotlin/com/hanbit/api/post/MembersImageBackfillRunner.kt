package com.hanbit.api.post

import org.slf4j.LoggerFactory
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.stereotype.Component

/**
 * 기동 시 기존 교인 전용 글의 이미지를 정리한다([MembersImageService.backfill]).
 * 글-이미지 연결이 없는 이미지는 서빙되지 않으므로, 이 작업이 돌아야 배포 전 글의 이미지가 계속 보인다.
 * 멱등해서 매 기동에 돌아도 된다. 한 건이 실패해도 기동과 나머지 글은 계속한다.
 */
@Component
class MembersImageBackfillRunner(
    private val posts: PostRepository,
    private val membersImages: MembersImageService,
) : ApplicationRunner {
    override fun run(args: ApplicationArguments) {
        var linked = 0
        posts.findMembersPostIds().forEach { postId ->
            try {
                if (membersImages.backfill(postId)) linked++
            } catch (e: Exception) {
                log.error("members image backfill failed: post={}", postId, e)
            }
        }
        if (linked > 0) log.info("members image backfill: {} posts linked", linked)
    }

    private companion object {
        private val log = LoggerFactory.getLogger(MembersImageBackfillRunner::class.java)
    }
}
