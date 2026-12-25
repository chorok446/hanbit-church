"use client";

import { useState } from "react";
import { CalendarClock, CalendarX } from "lucide-react";
import { toast } from "sonner";
import { useConfirm } from "@/components/ui/confirm-dialog";
import { cancelPostSchedule, reschedulePost } from "@/data/posts";
import { ApiError, apiErrorMessage } from "@/lib/api";
import { toLocalInputValue } from "@/lib/datetime-local";

/** 예약 게시 대기 글의 예약 변경·취소. 409(이미 게시됨)도 목록을 새로 읽어야 하므로 onChanged 를 부른다. */
export function PostScheduleActions({
  postId,
  publishAt,
  actionClassName,
  onChanged,
}: {
  postId: string;
  publishAt: string;
  actionClassName: string;
  onChanged: () => void;
}) {
  const confirm = useConfirm();
  const [editing, setEditing] = useState(false);
  const [value, setValue] = useState("");
  const [busy, setBusy] = useState(false);
  const inputId = `reschedule-${postId}`;

  const run = async (request: () => Promise<unknown>, success: string, failure: string) => {
    setBusy(true);
    try {
      await request();
      toast.success(success);
      setEditing(false);
      onChanged();
    } catch (error) {
      toast.error(error instanceof ApiError ? apiErrorMessage(error, failure) : failure);
      if (error instanceof ApiError && error.status === 409) onChanged();
    } finally {
      setBusy(false);
    }
  };

  const save = async () => {
    const next = new Date(value);
    if (Number.isNaN(next.getTime()) || next.getTime() <= Date.now()) {
      toast.error("예약 게시 시각은 미래여야 합니다.");
      return;
    }
    await run(() => reschedulePost(postId, next.toISOString()), "예약 시각을 바꿨습니다.", "예약 시각을 바꾸지 못했습니다.");
  };

  const cancel = async () => {
    const ok = await confirm({
      title: "예약을 취소할까요?",
      message: "글은 공개되지 않고 숨김 상태로 남습니다. 다시 공개하려면 관리자가 숨김을 해제해야 합니다.",
      confirmLabel: "예약 취소",
      cancelLabel: "닫기",
      destructive: true,
    });
    if (!ok) return;
    await run(() => cancelPostSchedule(postId), "예약을 취소했습니다.", "예약을 취소하지 못했습니다.");
  };

  if (editing) {
    return (
      <form
        className="flex w-full flex-wrap items-center gap-2"
        onSubmit={(event) => {
          event.preventDefault();
          void save();
        }}
      >
        <label htmlFor={inputId} className="sr-only">
          새 예약 게시 시각
        </label>
        <input
          id={inputId}
          type="datetime-local"
          required
          value={value}
          onChange={(event) => setValue(event.target.value)}
          disabled={busy}
          className="ui-control min-w-0 flex-1 rounded-xl px-3 py-1.5 text-[12px]"
          style={{ background: "var(--card)", border: "1px solid var(--border)", color: "var(--foreground)" }}
        />
        <button type="submit" disabled={busy} className={actionClassName}>
          저장
        </button>
        <button type="button" disabled={busy} onClick={() => setEditing(false)} className={actionClassName}>
          닫기
        </button>
      </form>
    );
  }

  return (
    <>
      <button
        type="button"
        disabled={busy}
        onClick={() => {
          setValue(toLocalInputValue(publishAt));
          setEditing(true);
        }}
        className={actionClassName}
      >
        <CalendarClock size={12} aria-hidden /> 예약 변경
      </button>
      <button type="button" disabled={busy} onClick={() => void cancel()} className={actionClassName}>
        <CalendarX size={12} aria-hidden /> 예약 취소
      </button>
    </>
  );
}
