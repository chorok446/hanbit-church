package com.hanbit.api.common

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.safety.Cleaner
import org.jsoup.safety.Safelist
import java.net.URI

/** HTML 에서 `<` 뒤에 이 글자가 와야 태그·주석이 열린다. 제어문자와 글 끝도 안전하게 포함한다. */
private val tagOpenerPattern = Regex("""<(?:[a-zA-Z/!?\p{Cntrl}]|\z)""")

/**
 * 저장용 본문 HTML 허용 목록. 프론트 sanitize-rich-html.ts 의 DOMPurify 허용 태그를 미러링한다
 * (img 는 splitRichBodyHtml 에서 별도 배열로 분리되므로 여기선 제외). a[href] 는 http/https 만 허용.
 */
private val richBodySafelist: Safelist = Safelist()
    .addTags("p", "br", "strong", "b", "em", "i", "ul", "ol", "li", "a")
    .addAttributes("a", "href")
    .addProtocols("a", "href", "http", "https")

private val richBodyOutputSettings: Document.OutputSettings =
    Document.OutputSettings().prettyPrint(false)

/**
 * 저장 전 본문 HTML 을 서버측에서 정화한다(script·on* 핸들러·javascript: 등 제거).
 * XSS 방어의 1차 책임은 프론트 DOMPurify 지만, SSR·모바일·외부 연동 등 다른 소비자를 위한 이중 방어로
 * 저장 값 자체를 안전하게 만든다.
 */
fun sanitizeRichBodyHtml(html: String): String =
    Jsoup.clean(html, "", richBodySafelist, richBodyOutputSettings)

/** img 제거 후 남는 빈 문단을 정리한다. */
fun cleanEmptyRichParagraphs(html: String): String {
    val document = Jsoup.parseBodyFragment(html).outputSettings(richBodyOutputSettings)
    removeEmptyParagraphs(document)
    return document.body().html().trim()
}

/** 공백(&nbsp; 포함)과 br 만 있는 p 를 지운다. */
private fun removeEmptyParagraphs(document: Document) {
    document.select("p")
        .filter { p -> p.children().all { it.normalName() == "br" } && p.wholeText().isBlank() }
        .forEach { it.remove() }
}

/**
 * 게시글·행사 이미지로 허용할 URL 인지. https 만 허용해 추적 픽셀·mixed content 를 막고,
 * http 는 로컬 개발(localhost·127.0.0.1 업로드 서빙)만 예외 — 프론트 lib/image-url.ts 의
 * isAllowedImageUrl 과 동일 규칙(정책 단일 출처). 서버가 이미지를 fetch 하진 않으므로 SSRF 는 범위 밖.
 * 스킴·호스트 비교는 소문자로(HTTPS://·LOCALHOST 등 대문자 표기도 동일 판정, 프론트 new URL 과 정합).
 */
fun isAllowedImageUrl(url: String): Boolean {
    val scheme = url.lowercase()
    if (scheme.startsWith("https://")) return true
    if (!scheme.startsWith("http://")) return false
    return try {
        URI(url).host?.lowercase()?.let { it == "localhost" || it == "127.0.0.1" } ?: false
    } catch (_: Exception) {
        false
    }
}

/**
 * 본문 HTML 에서 갤러리용 이미지 URL 을 분리한다. 추적 픽셀 방어로 https(로컬 http 예외) 만 남긴다.
 * 정규식 대신 정화와 같은 파서로 img 를 찾아, 따옴표·엔티티·속성 순서에 따라 결과가 어긋나지 않게 한다.
 *
 * 태그가 열릴 수 없는 글은 그대로 돌려준다. 프론트 PostText 는 태그 없는 본문을 HTML 이 아니라 글자로 그리므로,
 * 정화하면서 이스케이프하면 "Q&A" 가 "Q&amp;A" 로 보인다. 이런 글은 HTML 에 그대로 넣어도 실행되지 않는다.
 */
fun splitRichBodyHtml(body: String): Pair<String, List<String>> {
    if (!tagOpenerPattern.containsMatchIn(body)) return body.trim() to emptyList()

    val document = Jsoup.parseBodyFragment(body)
    val imageElements = document.select("img")
    val images = imageElements
        .map { it.attr("src").trim() }
        .filter { isAllowedImageUrl(it) }
        .distinct()
    imageElements.remove()

    // img 제거 후 남은 서식 HTML 을 서버측에서 정화한다(저장 값 자체를 안전하게).
    val cleaned = Cleaner(richBodySafelist).clean(document).outputSettings(richBodyOutputSettings)
    removeEmptyParagraphs(cleaned)
    return cleaned.body().html().trim() to images
}
