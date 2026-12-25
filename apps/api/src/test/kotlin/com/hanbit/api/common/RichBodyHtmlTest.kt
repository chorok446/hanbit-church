package com.hanbit.api.common

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTimeoutPreemptively
import org.junit.jupiter.api.Test
import java.time.Duration

class RichBodyHtmlTest {
    @Test
    fun `splitRichBodyHtml 은 img 를 본문과 갤러리로 분리한다`() {
        val (html, images) = splitRichBodyHtml(
            """<p>소개</p><p><img src="https://a.com/1.jpg" alt="" /></p>""",
        )
        assertEquals("""<p>소개</p>""", html)
        assertEquals(listOf("https://a.com/1.jpg"), images)
    }

    @Test
    fun `cleanEmptyRichParagraphs 는 빈 p 를 제거한다`() {
        assertEquals(
            """<p>본문</p>""",
            cleanEmptyRichParagraphs("""<p>본문</p><p></p><p>&nbsp;</p>"""),
        )
    }

    @Test
    fun `splitRichBodyHtml 은 script·이벤트핸들러·javascript 링크를 제거한다`() {
        val (html, _) = splitRichBodyHtml(
            """<p>안녕<script>alert(1)</script></p><p onclick="x()">클릭</p><a href="javascript:alert(1)">링크</a>""",
        )
        assert("script" !in html.lowercase()) { "script 태그가 남음: $html" }
        assert("onclick" !in html.lowercase()) { "onclick 핸들러가 남음: $html" }
        assert("javascript:" !in html.lowercase()) { "javascript: href 가 남음: $html" }
    }

    @Test
    fun `splitRichBodyHtml 은 http 외부 이미지를 추적 픽셀 방어로 드롭한다`() {
        val (_, images) = splitRichBodyHtml(
            """<p><img src="http://tracker.example/pixel.gif"></p><p><img src="https://a.com/ok.jpg"></p>""",
        )
        assertEquals(listOf("https://a.com/ok.jpg"), images)
    }

    @Test
    fun `isAllowedImageUrl 은 https 와 로컬 http 만 허용한다`() {
        assert(isAllowedImageUrl("https://cdn.example/x.jpg"))
        assert(isAllowedImageUrl("http://localhost:8080/uploads/x.jpg"))
        assert(isAllowedImageUrl("http://127.0.0.1:8080/uploads/x.jpg"))
        assert(isAllowedImageUrl("HTTPS://cdn.example/x.jpg")) // 대문자 스킴도 동일 판정
        assert(isAllowedImageUrl("http://LOCALHOST:8080/uploads/x.jpg")) // 대문자 호스트도 로컬 예외
        assert(!isAllowedImageUrl("http://tracker.example/pixel.gif"))
        assert(!isAllowedImageUrl("ftp://x/y.jpg"))
        assert(!isAllowedImageUrl("not a url"))
    }

    @Test
    fun `sanitizeRichBodyHtml 은 허용 서식 태그는 유지한다`() {
        val out = sanitizeRichBodyHtml("""<p><strong>굵게</strong> <em>기울임</em></p><ul><li>항목</li></ul>""")
        assertEquals("""<p><strong>굵게</strong> <em>기울임</em></p><ul><li>항목</li></ul>""", out)
    }

    @Test
    fun `태그 없는 글의 앰퍼샌드와 부등호는 사람이 쓴 그대로 저장한다`() {
        assertEquals("사랑 & 믿음\nQ&A 1 < 2 > 0", splitRichBodyHtml("사랑 & 믿음\nQ&A 1 < 2 > 0").first)
    }

    @Test
    fun `한글을 꺾쇠로 감싼 제목은 태그가 아니므로 그대로 저장한다`() {
        assertEquals("<감사절> 안내 & 준비", splitRichBodyHtml("<감사절> 안내 & 준비").first)
    }

    @Test
    fun `이미 이스케이프된 글은 태그로 되돌리지 않는다`() {
        assertEquals("&lt;script&gt;alert(1)&lt;/script&gt;", splitRichBodyHtml("&lt;script&gt;alert(1)&lt;/script&gt;").first)
        assertEquals("&amp;lt;b>", splitRichBodyHtml("&amp;lt;b>").first)
    }

    @Test
    fun `태그를 열 수 있는 부등호가 있으면 글처럼 보여도 정화한다`() {
        assertEquals("1 &lt; 2", splitRichBodyHtml("1 < 2<script>alert(1)</script>").first)
        assertEquals("끝 &lt;", splitRichBodyHtml("끝 <").first)
        assertEquals("&lt;", splitRichBodyHtml("<\u0000img src=x onerror=alert(1)>").first.take(4))
    }

    @Test
    fun `서식 있는 글의 특수문자는 HTML 로 이스케이프해 둔다`() {
        assertEquals("<p>Q&amp;A 1 &lt; 2</p>", splitRichBodyHtml("<p>Q&amp;A 1 &lt; 2</p>").first)
    }

    @Test
    fun `이미지 주소의 HTML 엔티티를 풀어 저장한다`() {
        assertEquals(
            listOf("https://a.com/1.jpg?w=1&h=2"),
            splitRichBodyHtml("""<p><img src="https://a.com/1.jpg?w=1&amp;h=2"></p>""").second,
        )
    }

    @Test
    fun `alt 에 부등호가 있어도 이미지를 찾고 글자 찌꺼기를 남기지 않는다`() {
        val (html, images) = splitRichBodyHtml("""<p>글<img alt="a>b" src="https://a.com/1.jpg"></p>""")
        assertEquals("<p>글</p>", html)
        assertEquals(listOf("https://a.com/1.jpg"), images)
    }

    @Test
    fun `data-src 는 이미지 주소로 보지 않는다`() {
        assertEquals(
            listOf("https://a.com/real.jpg"),
            splitRichBodyHtml("""<img src="https://a.com/real.jpg" data-src="https://b.com/other.jpg">""").second,
        )
    }

    @Test
    fun `공백 엔티티가 아주 많은 빈 문단도 오류 없이 지운다`() {
        assertEquals("", splitRichBodyHtml("<p>" + "&nbsp;".repeat(20_000) + "</p>").first)
    }

    @Test
    fun `닫히지 않은 img 를 반복한 큰 입력도 제한 시간 안에 처리한다`() {
        assertTimeoutPreemptively(Duration.ofSeconds(5)) { splitRichBodyHtml("<img".repeat(100_000)) }
    }
}
