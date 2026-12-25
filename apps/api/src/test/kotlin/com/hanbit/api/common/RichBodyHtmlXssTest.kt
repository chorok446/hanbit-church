package com.hanbit.api.common

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

/**
 * 게시글 본문 정화기의 XSS 우회 사례 회귀 테스트.
 *
 * 특정 단어가 없는지 보는 대신 "출력에는 허용한 태그 모양만 있다"를 문자열 문법으로 검사한다.
 * jsoup 으로 다시 파싱해 검사하면 jsoup 과 브라우저의 해석 차이를 놓칠 수 있어 파서를 쓰지 않는다.
 */
class RichBodyHtmlXssTest {
    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("payloads")
    fun `우회 입력을 정화하면 허용한 태그와 http(s) 링크만 남는다`(payload: String) {
        assertOnlyAllowedMarkup(sanitizeRichBodyHtml(payload), payload)
        assertOnlyAllowedMarkup(splitRichBodyHtml(payload).first, payload)
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("payloads")
    fun `정화 결과를 다시 정화해도 바뀌지 않는다`(payload: String) {
        val once = splitRichBodyHtml(payload).first
        assertEquals(once, splitRichBodyHtml(once).first)
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("payloads")
    fun `우회 입력에서 뽑은 이미지는 허용한 주소만 남는다`(payload: String) {
        splitRichBodyHtml(payload).second.forEach { assertTrue(isAllowedImageUrl(it), "허용하지 않은 이미지: $it") }
    }

    @Test
    fun `에디터가 내보내는 허용 서식은 그대로 저장한다`() {
        val html = "<p><strong>굵게</strong> <em>기울임</em><br>다음 줄</p>" +
            "<ul><li><p>하나</p></li></ul><ol><li><p>둘</p></li></ol>" +
            """<p><a href="https://example.com/a?x=1&amp;y=2">링크</a></p>"""
        assertEquals(html, splitRichBodyHtml(html).first)
    }

    @Test
    fun `링크의 target·rel·class 는 저장하지 않는다`() {
        assertEquals(
            """<p><a href="https://example.com">링크</a></p>""",
            splitRichBodyHtml(
                """<p><a target="_blank" rel="noopener noreferrer" class="x" href="https://example.com">링크</a></p>""",
            ).first,
        )
    }

    @Test
    fun `위험한 태그 안의 글자는 실행되지 않는 글자로만 남는다`() {
        assertEquals("<p>앞뒤</p>", splitRichBodyHtml("<p>앞<script>alert(1)</script>뒤</p>").first)
        assertEquals("<p>제목</p>", splitRichBodyHtml("<p><font color=red onclick=x()>제목</font></p>").first)
    }

    companion object {
        /** 허용 태그의 직렬화 모양. 속성은 a[href] 하나이고 값은 http(s) 로 시작한다. */
        private val allowedTag = Regex(
            """</?(?:p|br|strong|b|em|i|ul|ol|li)>|<a(?: href="https?:[^"<>\u0000-\u0020]*")?>|</a>""",
        )

        /** 글자로 남은 `<` 는 태그를 열 수 없는 글자(공백·숫자 등) 앞에서만 허용한다. */
        private val tagOpener = Regex("""<(?:[a-zA-Z/!?]|$)""")

        fun assertOnlyAllowedMarkup(html: String, payload: String) {
            val rest = allowedTag.replace(html, "")
            assertTrue(!tagOpener.containsMatchIn(rest), "허용하지 않은 마크업이 남음\n입력: $payload\n출력: $html")
        }

        private const val NUL = "\u0000"

        @JvmStatic
        fun payloads(): List<String> = listOf(
            // 스크립트 태그 변형
            "<script>alert(1)</script>",
            "<ScRiPt>alert(1)</sCrIpT>",
            "<script/src=https://evil.example/x.js></script>",
            "<scr<script>ipt>alert(1)</scr</script>ipt>",
            "<<script>alert(1)//<</script>",
            "<script>alert(1)",
            "</script><script>alert(1)</script>",
            // 이벤트 속성
            """<p onclick="alert(1)">x</p>""",
            "<p/onmouseover=alert(1)>x</p>",
            "<p onclick\n=\nalert(1)>x</p>",
            """<a href="https://ok.example" onfocus=alert(1) autofocus>x</a>""",
            """<img src=x onerror=alert(1)>""",
            """<img src="https://ok.example/a.png" onerror="alert(1)">""",
            """<img alt="a>b" src="https://ok.example/a.png" onerror="alert(1)">""",
            """<img src="x" alt="><script>alert(1)</script>">""",
            "<body onload=alert(1)>",
            "<details open ontoggle=alert(1)>x</details>",
            "<video><source onerror=alert(1)></video>",
            "<input autofocus onfocus=alert(1)>",
            // javascript: 와 다른 스킴
            """<a href="javascript:alert(1)">x</a>""",
            """<a href="JaVaScRiPt:alert(1)">x</a>""",
            """<a href=" javascript:alert(1)">x</a>""",
            "<a href=\"java\tscript:alert(1)\">x</a>",
            "<a href=\"java\nscript:alert(1)\">x</a>",
            "<a href=\"\u0001javascript:alert(1)\">x</a>",
            """<a href="data:text/html,<script>alert(1)</script>">x</a>""",
            """<a href="data:text/html;base64,PHNjcmlwdD5hbGVydCgxKTwvc2NyaXB0Pg==">x</a>""",
            """<a href="vbscript:msgbox(1)">x</a>""",
            """<a href="//evil.example">x</a>""",
            """<a href="/api/auth/logout">x</a>""",
            """<a xlink:href="javascript:alert(1)">x</a>""",
            // 인코딩 우회
            """<a href="&#106;avascript:alert(1)">x</a>""",
            """<a href="&#x6A;avascript&colon;alert(1)">x</a>""",
            """<a href="jav&#x09;ascript:alert(1)">x</a>""",
            """<a href="java&NewLine;script:alert(1)">x</a>""",
            """<a href="javascript&#0000058alert(1)">x</a>""",
            "&lt;script&gt;alert(1)&lt;/script&gt;",
            "&amp;lt;script&amp;gt;alert(1)&amp;lt;/script&amp;gt;",
            "&lt;img src=x onerror=alert(1)&gt;",
            "&#60;script&#62;alert(1)&#60;/script&#62;",
            "\uFF1Cscript\uFF1Ealert(1)\uFF1C/script\uFF1E",
            // SVG·MathML·네임스페이스 혼동
            "<svg onload=alert(1)>",
            "<svg><script>alert(1)</script></svg>",
            """<svg><a xlink:href="javascript:alert(1)"><text>x</text></a></svg>""",
            """<svg><animate onbegin=alert(1) attributeName=x dur=1s>""",
            """<svg></p><style><a id="</style><img src=1 onerror=alert(1)>">""",
            """<math><mtext><table><mglyph><style><!--</style><img title="--&gt;&lt;img src=1 onerror=alert(1)&gt;">""",
            """<math><mi><img src=x onerror=alert(1)></mi></math>""",
            """<form><math><mtext></form><form><mglyph><style></math><img src onerror=alert(1)>""",
            "<svg><![CDATA[><img src=x onerror=alert(1)>]]></svg>",
            // raw-text 요소와 주석 (CVE-2026-71497 과 같은 계열 포함)
            """<noscript><p title="</noscript><img src=x onerror=alert(1)>"></noscript>""",
            "<style><img src=x onerror=alert(1)></style>",
            "<textarea><img src=x onerror=alert(1)></textarea>",
            "<title><img src=x onerror=alert(1)></title>",
            "<xmp><img src=x onerror=alert(1)></xmp>",
            "<xmp\u0001><img src=x onerror=alert(1)></xmp\u0001>",
            "<noembed><img src=x onerror=alert(1)></noembed>",
            "<plaintext><img src=x onerror=alert(1)>",
            "<!--><img src=x onerror=alert(1)>-->",
            "<!--x--!><img src=x onerror=alert(1)>-->",
            "<?xml ?><img src=x onerror=alert(1)>",
            // 끼워 넣기·주소 바꾸기·깨진 마크업
            """<iframe src="javascript:alert(1)"></iframe>""",
            """<iframe srcdoc="<script>alert(1)</script>"></iframe>""",
            """<object data="javascript:alert(1)"></object><embed src="javascript:alert(1)">""",
            """<base href="javascript:alert(1)//"><a href="x">x</a>""",
            """<meta http-equiv="refresh" content="0;url=javascript:alert(1)">""",
            """<form action="javascript:alert(1)"><button formaction="javascript:alert(1)">x</button></form>""",
            """<p style="background:url(javascript:alert(1))">x</p>""",
            "<p${NUL} onclick=alert(1)>x</p>",
            "<img${NUL} src=x onerror=alert(1)>",
            "<<img src=x onerror=alert(1)>",
            "<img src=x onerror=alert(1) ",
            "<p><img src=x onerror=alert(1)//",
            """<a href="https://ok.example"><a href="javascript:alert(1)">x</a></a>""",
            // 태그 제거 뒤 조각이 다시 이어지는지
            "<scr<img>ipt>alert(1)</scr<img>ipt>",
            "<<img>script>alert(1)<<img>/script>",
            "<scr<p></p>ipt>alert(1)</script>",
            "&lt;<p></p>script>alert(1)",
            "<template><img src=x onerror=alert(1)></template>",
            "<custom-tag onclick=alert(1)>x</custom-tag>",
        )
    }
}
