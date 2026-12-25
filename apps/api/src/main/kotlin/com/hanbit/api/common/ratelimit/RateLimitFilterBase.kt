package com.hanbit.api.common.ratelimit

import com.hanbit.api.common.clientIp
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpStatus
import org.springframework.web.filter.OncePerRequestFilter

abstract class RateLimitFilterBase(
    private val rateLimitService: RateLimitService,
) : OncePerRequestFilter() {
    protected abstract fun ruleFor(request: HttpServletRequest): RateLimitRule?

    /**
     * 규칙 판정용 경로. requestURI 는 퍼센트 인코딩이 풀리지 않은 원문이라 `/api/auth/%6Cogin` 처럼 보내면
     * 라우팅은 되면서 한도만 피해 간다. 컨테이너가 디코딩한 servletPath·pathInfo 로 비교해 막는다.
     */
    protected fun matchablePath(request: HttpServletRequest): String =
        (request.servletPath + request.pathInfo.orEmpty()).removeSuffix("/")

    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        val rule = ruleFor(request)
        if (rule == null) {
            filterChain.doFilter(request, response)
            return
        }

        try {
            rateLimitService.enforce(rule, clientIp(request))
        } catch (ex: RateLimitExceededException) {
            if (ex.retryAfterSeconds > 0) {
                response.setHeader("Retry-After", ex.retryAfterSeconds.toString())
            }
            response.sendError(HttpStatus.TOO_MANY_REQUESTS.value(), ex.reason)
            return
        }

        filterChain.doFilter(request, response)
    }
}
