-- 업로드 이미지의 업로더와, 이미지를 쓰는 교인 전용(MEMBERS) 게시글을 기록한다.
-- 인증 서빙(GET /api/media/members/{name})이 "어느 글의 이미지인지"를 알아야 글 열람 규칙을 그대로 적용할 수 있고,
-- 남이 올린 공개 이미지를 자기 글에 끌어다 써서 members/ 로 옮겨 버리는 것도 업로더로 막는다.
CREATE TABLE `uploaded_media` (
    -- 저장 파일명의 UUID 부분. 원본({id}.png)과 썸네일({id}.thumb.jpg)이 한 row 를 공유한다.
    `id` varchar(36) NOT NULL,
    -- 업로더. 참조만, FK 제약 없음(탈퇴 후에도 row 유지).
    `uploader_user_id` bigint DEFAULT NULL,
    -- 이 이미지를 쓰는 교인 전용 글. NULL = 교인 전용으로 묶인 적 없음.
    `members_post_id` varchar(64) DEFAULT NULL,
    `created_at` datetime(6) NOT NULL,
    PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
