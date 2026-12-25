import { act, render, screen, fireEvent } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { FallbackImage } from "./fallback-image";

const { recover } = vi.hoisted(() => ({ recover: vi.fn(() => Promise.resolve()) }));
vi.mock("@/lib/members-image", async (importOriginal) => ({
  ...(await importOriginal<typeof import("@/lib/members-image")>()),
  recoverMembersImageSession: recover,
}));

describe("FallbackImage", () => {
  it("이미지를 alt와 함께 렌더한다", () => {
    render(<FallbackImage src="https://example.com/a.jpg" alt="행사 이미지" />);
    const img = screen.getByRole("img", { name: "행사 이미지" });
    expect(img).toHaveProperty("src", "https://example.com/a.jpg");
  });

  it("빈/공백 src 는 <img> 대신 폴백 요소로 렌더한다(빈 src 재요청 방지)", () => {
    const { rerender } = render(<FallbackImage src="" alt="행사 이미지" />);
    // <img> 를 만들지 않는다 — src="" 는 브라우저가 현재 페이지를 재다운로드하게 만든다.
    expect(document.querySelector("img")).toBeNull();
    expect(screen.queryByRole("img", { name: "행사 이미지" })).toBeTruthy();

    rerender(<FallbackImage src="   " alt="행사 이미지" />);
    expect(document.querySelector("img")).toBeNull();

    rerender(<FallbackImage src="   " alt="행사 이미지" thumbnail />);
    expect(document.querySelector("img")).toBeNull();
  });

  it("로드 실패 시 같은 이름의 대체 요소로 전환된다", () => {
    render(<FallbackImage src="https://example.com/broken.jpg" alt="행사 이미지" />);
    fireEvent.error(screen.getByRole("img"));

    expect(screen.queryByRole("img", { name: "행사 이미지" })).toBeTruthy();
    expect(document.querySelector("img")).toBeNull();
  });

  it("errorText가 있으면 실패 시 안내 문구를 보여준다", () => {
    render(
      <FallbackImage src="https://example.com/broken.jpg" alt="첨부 이미지" errorText="이미지를 불러올 수 없어요" />,
    );
    fireEvent.error(screen.getByRole("img"));
    expect(screen.getByText("이미지를 불러올 수 없어요")).toBeTruthy();
  });

  it("thumbnail이면 업로드 이미지는 썸네일 URL을 먼저 시도한다", () => {
    render(<FallbackImage src="http://localhost:8080/uploads/a.jpg" alt="게시글 이미지" thumbnail />);
    expect(screen.getByRole("img")).toHaveProperty("src", "http://localhost:8080/uploads/a.thumb.jpg");
  });

  it("thumbnail 로드 실패 시 원본으로, 원본도 실패하면 대체 요소로 전환된다", () => {
    render(<FallbackImage src="http://localhost:8080/uploads/a.webp" alt="게시글 이미지" thumbnail />);
    fireEvent.error(screen.getByRole("img"));
    expect(screen.getByRole("img")).toHaveProperty("src", "http://localhost:8080/uploads/a.webp");

    fireEvent.error(screen.getByRole("img"));
    expect(document.querySelector("img")).toBeNull();
    expect(screen.queryByRole("img", { name: "게시글 이미지" })).toBeTruthy();
  });

  it("thumbnail이어도 업로드 경로가 아니면 원본을 그대로 쓴다", () => {
    render(<FallbackImage src="https://images.unsplash.com/photo-1" alt="외부 이미지" thumbnail />);
    expect(screen.getByRole("img")).toHaveProperty("src", "https://images.unsplash.com/photo-1");
  });

  it("decorative면 실패한 대체 요소가 보조기기에 노출되지 않는다", () => {
    render(<FallbackImage src="https://example.com/broken.jpg" alt="" decorative />);
    fireEvent.error(document.querySelector("img")!);
    expect(document.querySelector('[aria-hidden="true"]')).toBeTruthy();
  });

  describe("교인 전용 이미지", () => {
    const src = "https://api.example.com/api/media/members/a.jpg";
    beforeEach(() => recover.mockClear());

    it("로드 실패 시 세션을 확인하고 같은 주소를 한 번 더 요청한다", async () => {
      render(<FallbackImage src={src} alt="기도 이미지" />);
      const first = screen.getByRole("img");
      await act(async () => {
        fireEvent.error(first);
      });

      expect(recover).toHaveBeenCalledTimes(1);
      const second = screen.getByRole("img");
      expect(second).toHaveProperty("src", src);
      // 같은 src 라도 새 요소여야 브라우저가 다시 요청한다.
      expect(second).not.toBe(first);
    });

    it("재시도도 실패하면 대체 요소로 바뀌고 반복 요청하지 않는다", async () => {
      render(<FallbackImage src={src} alt="기도 이미지" />);
      await act(async () => {
        fireEvent.error(screen.getByRole("img"));
      });
      await act(async () => {
        fireEvent.error(screen.getByRole("img"));
      });

      expect(document.querySelector("img")).toBeNull();
      expect(recover).toHaveBeenCalledTimes(1);
    });

    it("공개 이미지는 세션 확인 없이 바로 대체 요소로 바뀐다", () => {
      render(<FallbackImage src="https://api.example.com/uploads/a.jpg" alt="공지 이미지" />);
      fireEvent.error(screen.getByRole("img"));

      expect(document.querySelector("img")).toBeNull();
      expect(recover).not.toHaveBeenCalled();
    });
  });
});
