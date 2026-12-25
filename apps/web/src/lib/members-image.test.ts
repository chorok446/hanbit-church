import { beforeEach, describe, expect, it, vi } from "vitest";
import { isMembersImageUrl, recoverMembersImageSession } from "./members-image";

const { apiFetch, getSessionId } = vi.hoisted(() => ({ apiFetch: vi.fn(), getSessionId: vi.fn() }));
vi.mock("@/lib/api", () => ({ apiFetch }));
vi.mock("@/lib/auth", () => ({ getSessionId }));

describe("isMembersImageUrl", () => {
  it("인증 서빙 경로만 true", () => {
    expect(isMembersImageUrl("https://api.example.com/api/media/members/a.thumb.jpg")).toBe(true);
    expect(isMembersImageUrl("https://api.example.com/uploads/a.jpg")).toBe(false);
    expect(isMembersImageUrl("https://images.unsplash.com/photo-1")).toBe(false);
  });
});

describe("recoverMembersImageSession", () => {
  beforeEach(() => {
    apiFetch.mockReset();
    getSessionId.mockReset().mockReturnValue("session");
  });

  it("여러 이미지가 함께 실패해도 확인 요청은 한 번만 보낸다", async () => {
    apiFetch.mockResolvedValue({ ok: true });
    await Promise.all([recoverMembersImageSession(), recoverMembersImageSession()]);
    expect(apiFetch).toHaveBeenCalledTimes(1);
    expect(apiFetch).toHaveBeenCalledWith("/api/auth/me");

    await recoverMembersImageSession();
    expect(apiFetch).toHaveBeenCalledTimes(2);
  });

  it("로그인한 적이 없으면 요청하지 않는다", async () => {
    getSessionId.mockReturnValue(null);
    await recoverMembersImageSession();
    expect(apiFetch).not.toHaveBeenCalled();
  });

  it("네트워크 오류에도 거부되지 않는다", async () => {
    apiFetch.mockRejectedValue(new Error("offline"));
    await expect(recoverMembersImageSession()).resolves.toBeUndefined();
  });
});
