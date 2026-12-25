import { apiFetch } from "@/lib/api";
import { getSessionId } from "@/lib/auth";

/** 교인 전용 인증 서빙 이미지(`/api/media/members/<name>.<ext>`)인지. */
const MEMBERS_IMAGE_RE = /\/api\/media\/members\/[^/?#]+$/i;

export function isMembersImageUrl(url: string): boolean {
  return MEMBERS_IMAGE_RE.test(url);
}

let inFlight: Promise<void> | null = null;

/**
 * `<img>` 요청은 apiFetch 를 거치지 않아 access 쿠키(30분)가 만료되면 401 로 깨진 채 남는다.
 * 인증 필수인 /api/auth/me 를 apiFetch 로 한 번 불러 기존 single-flight refresh 를 태운다.
 * 성공 여부는 돌려주지 않는다 — 호출부가 이미지를 한 번 더 요청해 보면 서버가 판정한다.
 * 한 화면의 여러 이미지가 함께 실패해도 확인 요청은 한 번만 나간다.
 */
export function recoverMembersImageSession(): Promise<void> {
  if (!getSessionId()) return Promise.resolve();
  inFlight ??= apiFetch("/api/auth/me")
    .then(
      () => undefined,
      () => undefined,
    )
    .finally(() => {
      inFlight = null;
    });
  return inFlight;
}
