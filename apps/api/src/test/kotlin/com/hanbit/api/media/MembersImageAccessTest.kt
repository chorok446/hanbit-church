package com.hanbit.api.media

import com.hanbit.api.auth.User
import com.hanbit.api.auth.UserRepository
import com.hanbit.api.event.Event
import com.hanbit.api.event.EventBody
import com.hanbit.api.event.EventProof
import com.hanbit.api.event.EventProofRepository
import com.hanbit.api.event.EventRepository
import com.hanbit.api.post.Author
import com.hanbit.api.post.MembersImageBackfillRunner
import com.hanbit.api.post.Post
import com.hanbit.api.post.PostCategory
import com.hanbit.api.post.PostRepository
import com.hanbit.api.post.PostVisibility
import com.hanbit.api.security.JwtService
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.DefaultApplicationArguments
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import org.springframework.test.web.servlet.put
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.net.URI
import java.time.Instant
import java.util.UUID
import javax.imageio.ImageIO

/** 교인 전용 이미지를 "그 글을 볼 수 있는 사람"만 보는지 — 글 상세와 같은 규칙을 따르는지 검증한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MembersImageAccessTest(
    @param:Autowired private val mvc: MockMvc,
    @param:Autowired private val jwt: JwtService,
    @param:Autowired private val mapper: JsonMapper,
    @param:Autowired private val posts: PostRepository,
    @param:Autowired private val media: UploadedMediaRepository,
    @param:Autowired private val users: UserRepository,
    @param:Autowired private val events: EventRepository,
    @param:Autowired private val proofs: EventProofRepository,
    @param:Autowired private val backfill: MembersImageBackfillRunner,
) {
    private val author = token(1)
    private val member = token(2)

    private fun token(id: Long) =
        jwt.issue(User(id = id, email = "u$id@t.com", passwordHash = "x", name = "사용자$id"))

    // ---- 누가 볼 수 있나 ----

    @Test
    fun `비로그인은 이미지가 있든 없든 401`() {
        val path = membersPost().path
        statusOf(path, null, 401)
        statusOf("/api/media/members/${UUID.randomUUID()}.png", null, 401)
    }

    @Test
    fun `회원이 아닌 사용자의 토큰은 401`() {
        statusOf(membersPost().path, token(999_999), 401)
    }

    @Test
    fun `교인은 이미지와 썸네일을 본다`() {
        val path = membersPost().path
        statusOf(path, member, 200)
        statusOf(path.replace(".png", ".thumb.jpg"), member, 200)
    }

    @Test
    fun `공개 글의 이미지는 비로그인도 본다`() {
        val url = upload(author)
        createPost(author, url, PostVisibility.PUBLIC)
        statusOf(pathOf(url), null, 200)
    }

    @Test
    fun `없는 이미지는 교인에게도 404`() {
        statusOf("/api/media/members/${UUID.randomUUID()}.png", member, 404)
    }

    @Test
    fun `숨김 처리된 글의 이미지는 작성자만 본다`() {
        val created = membersPost()
        posts.findById(created.postId).orElseThrow().hiddenAt = Instant.now()
        posts.flush()

        statusOf(created.path, member, 404)
        statusOf(created.path, author, 200)
    }

    @Test
    fun `삭제된 글의 이미지는 작성자도 보지 못한다`() {
        val created = membersPost()
        mvc.delete("/api/posts/${created.postId}") { headers { add("Authorization", "Bearer $author") } }
            .andExpect { status { is2xxSuccessful() } }

        statusOf(created.path, member, 404)
        statusOf(created.path, author, 404)
    }

    @Test
    fun `글에서 뺀 이미지는 더 이상 열리지 않는다`() {
        val created = membersPost()
        mvc.put("/api/posts/${created.postId}") {
            headers { add("Authorization", "Bearer $author") }
            contentType = MediaType.APPLICATION_JSON
            content = """{"text":"이미지 뺌","category":"PRAYER","tags":[],"images":[]}"""
        }.andExpect { status { isOk() } }

        statusOf(created.path, member, 404)
    }

    // ---- 우회 시도 ----

    @Test
    fun `정적 경로를 다르게 적어도 members 폴더는 열리지 않는다`() {
        val name = membersPost().path.substringAfterLast('/')
        listOf(
            "/uploads/members/$name",
            "/uploads/%6dembers/$name",
            "/uploads//members/$name",
            "/uploads/x/../members/$name",
            "/uploads/x/%2e%2e/members/$name",
        ).forEach { path ->
            val status = mvc.get(URI.create(path)) { headers { add("Authorization", "Bearer $member") } }
                .andReturn().response.status
            assertThat(status).describedAs(path).isBetween(400, 499)
        }
    }

    @Test
    fun `쿼리스트링과 호스트 대소문자를 바꿔 적은 주소도 비공개로 옮긴다`() {
        val url = upload(author)
        val saved = createPost(author, url.replace("localhost", "LOCALHOST") + "?v=1")
        assertThat(saved["images"][0].asString()).isEqualTo(url.replace("/uploads/", "/api/media/members/"))
        statusOf(pathOf(url), null, 404)
    }

    @Test
    fun `남이 올린 이미지는 교인 전용 글에 쓸 수 없고 원래 자리에 남는다`() {
        val others = upload(member)
        createPostRaw(author, others).andExpect { status { isBadRequest() } }
        statusOf(pathOf(others), null, 200)
    }

    @Test
    fun `다른 교인 전용 글의 이미지는 새 글로 가져올 수 없다`() {
        val created = membersPost()
        createPostRaw(member, "http://localhost:8080${created.path}").andExpect { status { isBadRequest() } }
    }

    @Test
    fun `본인이 공개 글이나 프로필에 쓰는 이미지도 교인 전용 글로 옮기지 않는다`() {
        val inPublicPost = upload(author)
        createPost(author, inPublicPost, PostVisibility.PUBLIC)
        val inProfile = upload(author)
        users.findById(1).orElseThrow().profileImageUrl = inProfile
        users.flush()

        listOf(inPublicPost, inProfile).forEach { url ->
            createPostRaw(author, url).andExpect { status { isBadRequest() } }
            statusOf(pathOf(url), null, 200)
        }
    }

    @Test
    fun `같은 글을 다시 저장해도 이미지가 유지된다`() {
        val created = membersPost()
        mvc.put("/api/posts/${created.postId}") {
            headers { add("Authorization", "Bearer $author") }
            contentType = MediaType.APPLICATION_JSON
            content = """{"text":"수정","category":"PRAYER","tags":[],"images":["http://localhost:8080${created.path}"]}"""
        }.andExpect { status { isOk() } }
        statusOf(created.path, member, 200)
    }

    @Test
    fun `SVG 는 이미지로 올릴 수 없다`() {
        val svg = """<svg xmlns="http://www.w3.org/2000/svg"><script>alert(1)</script></svg>""".toByteArray()
        val status = mvc.perform(
            multipart("/api/media")
                .file(MockMultipartFile("file", "a.png", "image/png", svg))
                .header("Authorization", "Bearer $author"),
        ).andReturn().response.status
        assertThat(status).isEqualTo(400)
    }

    // ---- 캐시 ----

    @Test
    fun `캐시된 이미지도 매번 권한을 다시 확인한다`() {
        val path = membersPost().path
        val response = mvc.get(path) { headers { add("Authorization", "Bearer $member") } }
            .andExpect {
                status { isOk() }
                header { string("Cache-Control", "private, no-cache") }
                header { string("X-Content-Type-Options", "nosniff") }
            }.andReturn().response
        val etag = response.getHeader("ETag")!!

        mvc.get(path) {
            headers {
                add("Authorization", "Bearer $member")
                add("If-None-Match", etag)
            }
        }.andExpect { status { isNotModified() } }
        mvc.get(path) { headers { add("If-None-Match", etag) } }.andExpect { status { isUnauthorized() } }
    }

    // ---- 배포 전 글 백필 ----

    @Test
    fun `배포 전 교인 전용 글의 공개 이미지를 비공개로 옮긴다`() {
        val url = legacyUpload()
        val post = legacyPost(url, PostVisibility.MEMBERS)
        statusOf(pathOf(url), null, 200)

        repeat(2) { backfill.run(DefaultApplicationArguments()) }

        val moved = posts.findById(post.id).orElseThrow().images.single()
        assertThat(moved).isEqualTo(url.replace("/uploads/", "/api/media/members/"))
        statusOf(pathOf(url), null, 404)
        statusOf(pathOf(moved), member, 200)
    }

    @Test
    fun `공개 글이 쓰는 이미지는 백필이 건드리지 않는다`() = assertBackfillKeeps { url ->
        legacyPost(url, PostVisibility.PUBLIC)
    }

    @Test
    fun `숨긴 글이 쓰는 이미지는 백필이 건드리지 않는다`() = assertBackfillKeeps { url ->
        legacyPost(url, PostVisibility.PUBLIC).hiddenAt = Instant.now()
        posts.flush()
    }

    @Test
    fun `행사 대표 이미지와 본문 이미지는 백필이 건드리지 않는다`() {
        assertBackfillKeeps { url -> events.saveAndFlush(event(thumb = url)) }
        assertBackfillKeeps { url -> events.saveAndFlush(event(bodyImages = listOf(url))) }
    }

    @Test
    fun `행사 인증 이미지는 백필이 건드리지 않는다`() = assertBackfillKeeps { url ->
        proofs.saveAndFlush(
            EventProof("ep-${UUID.randomUUID()}", "e-${UUID.randomUUID()}", Author("사용자1"), "인증", listOf(url), Instant.now(), 1),
        )
    }

    @Test
    fun `프로필 사진은 백필이 건드리지 않는다`() = assertBackfillKeeps { url ->
        users.findById(1).orElseThrow().profileImageUrl = url
        users.flush()
    }

    @Test
    fun `삭제된 글만 쓰던 이미지는 백필이 옮긴다`() {
        val url = legacyUpload()
        legacyPost(url, PostVisibility.PUBLIC).apply { deletedAt = Instant.now(); hiddenAt = deletedAt }
        val post = legacyPost(url, PostVisibility.MEMBERS)

        backfill.run(DefaultApplicationArguments())

        statusOf(pathOf(url), null, 404)
        statusOf(pathOf(posts.findById(post.id).orElseThrow().images.single()), member, 200)
    }

    // ---- 도우미 ----

    /** [useElsewhere] 가 같은 이미지를 다른 곳에 쓴 상태에서 백필이 파일과 주소를 그대로 두는지. */
    private fun assertBackfillKeeps(useElsewhere: (String) -> Unit) {
        val url = legacyUpload()
        useElsewhere(url)
        val post = legacyPost(url, PostVisibility.MEMBERS)

        backfill.run(DefaultApplicationArguments())

        assertThat(posts.findById(post.id).orElseThrow().images).containsExactly(url)
        statusOf(pathOf(url), null, 200)
    }

    private fun event(thumb: String = "", bodyImages: List<String> = emptyList()) = Event(
        "e-${UUID.randomUUID()}", "open", "행사", "요약", thumb,
        "2026-07-01", "2026-07-10", "2026-07-11", "2026-07-12", 10, 0, "",
        Author("사용자1"), EventBody("행사 소개", emptyList(), bodyImages), seq = System.currentTimeMillis(),
    )

    private data class Created(val postId: String, val path: String)

    private fun membersPost(): Created {
        val saved = createPost(author, upload(author))
        return Created(saved["id"].asString(), pathOf(saved["images"][0].asString()))
    }

    private fun pathOf(url: String) = URI.create(url).path

    private fun statusOf(path: String, bearer: String?, expected: Int) {
        val status = mvc.get(path) { if (bearer != null) headers { add("Authorization", "Bearer $bearer") } }
            .andReturn().response.status
        assertThat(status).describedAs(path).isEqualTo(expected)
    }

    private fun upload(bearer: String): String {
        val png = ByteArrayOutputStream()
            .also { ImageIO.write(BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()
        val response = mvc.perform(
            multipart("/api/media")
                .file(MockMultipartFile("file", "a.png", "image/png", png))
                .header("Authorization", "Bearer $bearer"),
        ).andReturn().response
        assertThat(response.status).isEqualTo(200)
        return mapper.readTree(response.contentAsString)["url"].asString()
    }

    private fun createPostRaw(bearer: String, imageUrl: String, visibility: String = PostVisibility.MEMBERS) =
        mvc.post("/api/posts") {
            headers { add("Authorization", "Bearer $bearer") }
            contentType = MediaType.APPLICATION_JSON
            content = """{"text":"기도","category":"PRAYER","visibility":"$visibility","images":["$imageUrl"]}"""
        }

    private fun createPost(bearer: String, imageUrl: String, visibility: String = PostVisibility.MEMBERS): JsonNode =
        mapper.readTree(
            createPostRaw(bearer, imageUrl, visibility).andExpect { status { isCreated() } }
                .andReturn().response.contentAsString,
        )

    /** 업로더 기록이 없던 시절의 업로드. */
    private fun legacyUpload(): String = upload(author).also { url ->
        media.deleteById(URI.create(url).path.substringAfterLast('/').substringBefore('.'))
        media.flush()
    }

    private fun legacyPost(url: String, visibility: String): Post = posts.saveAndFlush(
        Post(
            "p-${UUID.randomUUID()}", Author("사용자1"), "방금 전", "예전 기도", emptyList(), listOf(url), 0, 0,
            seq = System.currentTimeMillis(), authorUserId = 1, category = PostCategory.PRAYER, visibility = visibility,
        ),
    )
}
