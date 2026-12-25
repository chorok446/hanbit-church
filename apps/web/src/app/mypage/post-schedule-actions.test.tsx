import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { toast } from "sonner";
import { toLocalInputValue } from "@/lib/datetime-local";
import { PostScheduleActions } from "./post-schedule-actions";

const confirm = vi.hoisted(() => vi.fn());
vi.mock("@/components/ui/confirm-dialog", () => ({ useConfirm: () => confirm }));
vi.mock("sonner", () => ({ toast: { success: vi.fn(), error: vi.fn() } }));

const request = vi.fn<(method: string | undefined, body: unknown) => Response>();
const onChanged = vi.fn();
const HOUR = 60 * 60 * 1000;
const at = (offset: number) => toLocalInputValue(new Date(Date.now() + offset).toISOString());

beforeEach(() => {
  vi.clearAllMocks();
  confirm.mockResolvedValue(true);
  request.mockReturnValue(Response.json({}));
  vi.stubGlobal("fetch", vi.fn((url: string, init?: RequestInit) => {
    expect(url).toMatch(/\/api\/posts\/post-1\/schedule$/);
    return Promise.resolve(request(init?.method, init?.body ? JSON.parse(String(init.body)) : undefined));
  }));
  render(
    <PostScheduleActions
      postId="post-1"
      publishAt={new Date(Date.now() + HOUR).toISOString()}
      actionClassName=""
      onChanged={onChanged}
    />,
  );
});

afterEach(() => vi.unstubAllGlobals());

function reschedule(value: string) {
  fireEvent.click(screen.getByRole("button", { name: "예약 변경" }));
  fireEvent.change(screen.getByLabelText("새 예약 게시 시각"), { target: { value } });
  fireEvent.click(screen.getByRole("button", { name: "저장" }));
}

describe("예약 게시 변경·취소", () => {
  it("새 시각을 UTC 로 보내고 목록을 다시 읽는다", async () => {
    const next = at(3 * HOUR);
    reschedule(next);
    await waitFor(() => expect(onChanged).toHaveBeenCalledOnce());
    expect(request).toHaveBeenCalledExactlyOnceWith("PATCH", { publishAt: new Date(next).toISOString() });
  });

  it("지난 시각이면 요청하지 않는다", () => {
    reschedule(at(-HOUR));
    expect(toast.error).toHaveBeenCalledWith("예약 게시 시각은 미래여야 합니다.");
    expect(request).not.toHaveBeenCalled();
  });

  it("확인해야만 예약을 취소한다", async () => {
    confirm.mockResolvedValueOnce(false);
    fireEvent.click(screen.getByRole("button", { name: "예약 취소" }));
    await waitFor(() => expect(confirm).toHaveBeenCalledOnce());
    expect(request).not.toHaveBeenCalled();

    fireEvent.click(screen.getByRole("button", { name: "예약 취소" }));
    await waitFor(() => expect(onChanged).toHaveBeenCalledOnce());
    expect(request).toHaveBeenCalledExactlyOnceWith("DELETE", undefined);
  });

  it("그사이 게시된 글(409)이면 오류를 알리고 목록을 다시 읽는다", async () => {
    request.mockReturnValue(Response.json({ detail: "예약 게시 대기 중인 글이 아닙니다" }, { status: 409 }));
    reschedule(at(3 * HOUR));
    await waitFor(() => expect(onChanged).toHaveBeenCalledOnce());
    expect(toast.error).toHaveBeenCalledWith("예약 게시 대기 중인 글이 아닙니다");
  });
});
