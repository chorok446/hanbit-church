"use client";
/* eslint-disable @next/next/no-img-element */

import { useEffect, useId, useState } from "react";
import { ChevronDown, ChevronUp, Image as ImageIcon, Link2, Loader2, Plus, X } from "lucide-react";
import { RichTextEditor } from "@/components/rich-text-editor-dynamic";
import { ImageFileUploadButton } from "@/components/image-file-upload-button";
import { useMembersImageRetry } from "@/lib/use-members-image-retry";
import { toast } from "sonner";
import {
  isValidPostImageUrl,
  normalizePostTags,
  POST_MAX_IMAGES,
  POST_MAX_TAG_LENGTH,
  POST_MAX_TAGS,
  POST_MAX_TEXT_LENGTH,
  type PostComposeField,
  type PostComposeValues,
} from "@/data/posts";

export const POST_COMPOSE_DRAFT_KEY = "hanbit:post-compose-draft";

type PostComposeFormProps = {
  values: PostComposeValues;
  onChange: (values: PostComposeValues) => void;
  events: { id: string; title: string }[];
  fieldErrors?: Partial<Record<PostComposeField, string>>;
  onFieldErrorClear?: (field: PostComposeField) => void;
  textInputId?: string;
  eventInputId?: string;
  showDraftSaved?: boolean;
};

function ImagePreview({ src, index }: { src: string; index: number }) {
  const [failed, setFailed] = useState(false);
  const { imgKey, onError } = useMembersImageRetry(src, () => setFailed(true));

  if (failed) {
    return (
      <div
        className="flex h-full w-full flex-col items-center justify-center gap-1 px-1 text-center text-[10px]"
        style={{ background: "var(--border)" }}
        role="img"
        aria-label="이미지를 불러올 수 없어요"
      >
        <ImageIcon size={18} style={{ color: "var(--foreground-muted)" }} aria-hidden />
        <span style={{ color: "var(--foreground-muted)" }}>이미지를 불러올 수 없어요</span>
      </div>
    );
  }

  return (
    <img
      key={imgKey}
      src={src}
      alt={`첨부 이미지 미리보기 ${index + 1}`}
      className="h-full w-full object-cover"
      referrerPolicy="no-referrer"
      onError={onError}
    />
  );
}

export function PostComposeForm({
  values,
  onChange,
  events,
  fieldErrors = {},
  onFieldErrorClear,
  textInputId = "post-text",
  eventInputId = "post-event",
  showDraftSaved = false,
}: PostComposeFormProps) {
  const tagInputId = useId();
  const imageInputId = useId();
  const [tagInput, setTagInput] = useState("");
  const [imageInput, setImageInput] = useState("");
  const [imageInputError, setImageInputError] = useState("");

  const labelStyle = { color: "var(--foreground-muted)" };
  const controlStyle = {
    background: "var(--card)",
    border: "1px solid var(--border)",
    color: "var(--foreground)",
  };

  const patch = (partial: Partial<PostComposeValues>) => onChange({ ...values, ...partial });

  /** 이미지 순서 이동. 첫 번째 이미지가 목록 썸네일이라 순서가 표현을 결정한다. */
  const moveImage = (index: number, delta: number) => {
    const target = index + delta;
    if (target < 0 || target >= values.images.length) return;
    const next = [...values.images];
    [next[index], next[target]] = [next[target], next[index]];
    patch({ images: next });
  };

  const addTag = () => {
    const raw = tagInput.trim();
    if (!raw) return;

    const next = raw.startsWith("#") ? raw : `#${raw}`;
    if (next.length > POST_MAX_TAG_LENGTH) {
      toast.error(`태그는 ${POST_MAX_TAG_LENGTH}자 이하여야 합니다.`);
      return;
    }
    const normalized = normalizePostTags([...values.tags, next]);
    if (normalized.length > POST_MAX_TAGS) {
      toast.error(`태그는 최대 ${POST_MAX_TAGS}개까지 가능합니다.`);
      return;
    }
    if (normalized.length === values.tags.length) {
      toast.error("이미 추가된 태그입니다.");
      return;
    }

    patch({ tags: normalized });
    setTagInput("");
    onFieldErrorClear?.("tags");
  };

  const addImage = () => {
    const raw = imageInput.trim();
    if (!raw) return;

    if (!isValidPostImageUrl(raw)) {
      const message = "https:// 로 시작하는 이미지 URL을 입력해주세요.";
      setImageInputError(message);
      toast.error(message);
      return;
    }

    const normalized = Array.from(new Set([...values.images, raw]));
    if (normalized.length > POST_MAX_IMAGES) {
      toast.error(`이미지는 최대 ${POST_MAX_IMAGES}개까지 가능합니다.`);
      return;
    }
    if (normalized.length === values.images.length) {
      toast.error("이미 추가된 이미지 URL입니다.");
      return;
    }

    patch({ images: normalized });
    setImageInput("");
    setImageInputError("");
    onFieldErrorClear?.("images");
  };

  const addUploadedImages = (urls: string[]) => {
    const normalized = Array.from(new Set([...values.images, ...urls]));
    if (normalized.length === values.images.length) {
      toast.error("이미 추가된 이미지입니다.");
      return;
    }
    if (normalized.length > POST_MAX_IMAGES) {
      toast.error(`이미지는 최대 ${POST_MAX_IMAGES}개까지 가능합니다.`);
    }
    patch({ images: normalized.slice(0, POST_MAX_IMAGES) });
    onFieldErrorClear?.("images");
  };

  const textErrorId = `${textInputId}-error`;
  const imageErrorId = `${imageInputId}-error`;
  const tagErrorId = `${tagInputId}-error`;

  return (
    <div className="space-y-6">
      {showDraftSaved ? (
        <p className="text-[12px]" style={{ color: "var(--accent-secondary)" }} role="status" aria-live="polite">
          임시 저장됨
        </p>
      ) : null}

      <div>
        <label htmlFor={textInputId} className="mb-2 block text-[12px] tracking-[0.2em] uppercase" style={labelStyle}>
          내용 <span className="sr-only">(필수)</span>
        </label>
        <RichTextEditor
          id={textInputId}
          value={values.text}
          onChange={(text) => {
            patch({ text });
            onFieldErrorClear?.("text");
          }}
          placeholder="나누고 싶은 이야기나 기도 제목을 적어주세요"
          required
          aria-invalid={Boolean(fieldErrors.text)}
          aria-describedby={fieldErrors.text ? textErrorId : undefined}
          maxLength={POST_MAX_TEXT_LENGTH}
        />
        {fieldErrors.text ? (
          <p id={textErrorId} className="mt-1.5 text-[12px]" style={{ color: "var(--danger)" }} role="alert">
            {fieldErrors.text}
          </p>
        ) : null}
      </div>

      <div>
        <label htmlFor={imageInputId} className="mb-2 block text-[12px] tracking-[0.2em] uppercase" style={labelStyle}>
          이미지 <span className="normal-case tracking-normal opacity-70">(URL 또는 파일, 최대 {POST_MAX_IMAGES}개)</span>
        </label>
        <div className="flex flex-col gap-2 sm:flex-row">
          <div className="relative min-w-0 flex-1">
            <Link2
              size={14}
              className="pointer-events-none absolute left-3 top-1/2 -translate-y-1/2 opacity-50"
              aria-hidden
            />
            <input
              id={imageInputId}
              type="url"
              inputMode="url"
              value={imageInput}
              onChange={(e) => {
                setImageInput(e.target.value);
                if (imageInputError) setImageInputError("");
                onFieldErrorClear?.("images");
              }}
              onKeyDown={(e) => {
                if (e.key === "Enter") {
                  e.preventDefault();
                  addImage();
                }
              }}
              placeholder="https://example.com/image.jpg"
              aria-invalid={Boolean(fieldErrors.images || imageInputError)}
              aria-describedby={fieldErrors.images || imageInputError ? imageErrorId : undefined}
              className="ui-control w-full rounded-xl text-[13px] placeholder:opacity-50"
              // .ui-control 의 padding shorthand(레이어 밖이라 유틸리티보다 우선)가 pl-9 를 덮어써 아이콘과
              // placeholder 가 겹쳤다. 인라인 padding 으로 아이콘 자리(왼쪽)를 확실히 비운다(인라인이 클래스보다 우선).
              style={{ ...controlStyle, paddingLeft: "2.25rem", paddingRight: "0.75rem", paddingTop: "0.625rem", paddingBottom: "0.625rem" }}
            />
          </div>
          <button
            type="button"
            onClick={addImage}
            disabled={values.images.length >= POST_MAX_IMAGES}
            className="cta-solid inline-flex items-center justify-center gap-1.5 rounded-xl px-4 py-2.5 text-[13px] font-medium disabled:opacity-40"
            aria-label="이미지 URL 추가"
          >
            <Plus size={14} aria-hidden />
            URL 추가
          </button>
          <ImageFileUploadButton
            disabled={values.images.length >= POST_MAX_IMAGES}
            maxFiles={Math.max(1, POST_MAX_IMAGES - values.images.length)}
            onUploadedMany={addUploadedImages}
          />
        </div>
        {(fieldErrors.images || imageInputError) ? (
          <p id={imageErrorId} className="mt-1.5 text-[12px]" style={{ color: "var(--danger)" }} role="alert">
            {fieldErrors.images ?? imageInputError}
          </p>
        ) : null}

        {values.images.length > 0 ? (
          <>
            <p className="mt-2 text-[11px] opacity-55" style={{ color: "var(--foreground)" }}>
              첫 번째 이미지가 목록 썸네일로 노출됩니다. 화살표로 순서를 바꿀 수 있어요.
            </p>
            <ul className="mt-2 space-y-2" aria-label="추가된 이미지 목록">
              {values.images.map((url, index) => (
                <li
                  key={url}
                  className="rounded-xl p-2"
                  style={{
                    background: "var(--border)",
                    border: "1px solid var(--border)",
                  }}
                >
                  {/* 윗줄: 썸네일 + 조작 버튼(44px), 아랫줄: URL 전체 폭 — 버튼 확대로 줄어든 가독 폭 회복. */}
                  <div className="flex items-center gap-3">
                    <div className="h-14 w-14 shrink-0 overflow-hidden rounded-lg">
                      <ImagePreview src={url} index={index} />
                    </div>
                    <div className="ml-auto flex shrink-0 items-center gap-2">
                    <button
                      type="button"
                      onClick={() => moveImage(index, -1)}
                      disabled={index === 0}
                      className="inline-flex h-11 w-11 items-center justify-center rounded-lg opacity-70 transition-opacity hover:opacity-100 disabled:opacity-25"
                      aria-label={`이미지 순서 위로: ${url}`}
                    >
                      <ChevronUp size={14} aria-hidden />
                    </button>
                    <button
                      type="button"
                      onClick={() => moveImage(index, 1)}
                      disabled={index === values.images.length - 1}
                      className="inline-flex h-11 w-11 items-center justify-center rounded-lg opacity-70 transition-opacity hover:opacity-100 disabled:opacity-25"
                      aria-label={`이미지 순서 아래로: ${url}`}
                    >
                      <ChevronDown size={14} aria-hidden />
                    </button>
                    <button
                      type="button"
                      onClick={() => patch({ images: values.images.filter((item) => item !== url) })}
                      className="ml-1 inline-flex h-11 w-11 items-center justify-center rounded-lg transition-colors hover:bg-[var(--danger-soft)]"
                      style={{ color: "var(--danger)" }}
                      aria-label={`이미지 URL 제거: ${url}`}
                    >
                      <X size={14} aria-hidden />
                    </button>
                    </div>
                  </div>
                  <p className="mt-1 min-w-0 truncate text-[12px]" style={{ color: "var(--foreground)" }} title={url}>
                    {url}
                  </p>
                </li>
              ))}
            </ul>
          </>
        ) : null}
      </div>

      <div>
        <label htmlFor={eventInputId} className="mb-2 block text-[12px] tracking-[0.2em] uppercase" style={labelStyle}>
          행사 연결
        </label>
        <select
          id={eventInputId}
          value={values.event}
          onChange={(e) => patch({ event: e.target.value })}
          className="ui-control px-3 py-2.5"
          style={controlStyle}
        >
          <option value="">없음</option>
          {events.map((event) => (
            <option key={event.id} value={event.id}>
              {event.title}
            </option>
          ))}
        </select>
      </div>

      <div>
        <label htmlFor={tagInputId} className="mb-2 block text-[12px] tracking-[0.2em] uppercase" style={labelStyle}>
          태그 <span className="normal-case tracking-normal opacity-70">(선택, 최대 {POST_MAX_TAGS}개)</span>
        </label>
        <div
          className="flex flex-wrap items-center gap-2 rounded-xl p-2"
          style={controlStyle}
          aria-describedby={fieldErrors.tags ? tagErrorId : undefined}
        >
          {values.tags.map((tag) => (
            <span
              key={tag}
              className="inline-flex items-center gap-1 rounded-full px-2.5 py-1 text-[12px]"
              style={{
                background: "var(--accent-soft)",
                color: "var(--accent-secondary)",
              }}
            >
              {tag}
              <button
                type="button"
                onClick={() => patch({ tags: values.tags.filter((item) => item !== tag) })}
                aria-label={`${tag} 태그 제거`}
              >
                <X size={10} aria-hidden />
              </button>
            </span>
          ))}
          <input
            id={tagInputId}
            value={tagInput}
            onChange={(e) => {
              setTagInput(e.target.value);
              onFieldErrorClear?.("tags");
            }}
            onKeyDown={(e) => {
              if (e.key === "Enter") {
                e.preventDefault();
                addTag();
              }
            }}
            placeholder="태그 입력 후 Enter"
            disabled={values.tags.length >= POST_MAX_TAGS}
            aria-invalid={Boolean(fieldErrors.tags)}
            className="min-w-[120px] flex-1 bg-transparent px-2 text-[13px] outline-none placeholder:opacity-50 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--accent)]"
            style={{ color: "var(--foreground)" }}
          />
        </div>
        {fieldErrors.tags ? (
          <p id={tagErrorId} className="mt-1.5 text-[12px]" style={{ color: "var(--danger)" }} role="alert">
            {fieldErrors.tags}
          </p>
        ) : null}
      </div>
    </div>
  );
}

export function usePostComposeDraft(
  values: PostComposeValues & { category?: string },
  onRestore: (draft: PostComposeValues & { category?: string }) => void,
) {
  useEffect(() => {
    try {
      const raw = localStorage.getItem(POST_COMPOSE_DRAFT_KEY);
      if (!raw) return;
      const draft = JSON.parse(raw) as Partial<PostComposeValues & { category?: string }>;
      if (!draft || typeof draft !== "object") return;
      onRestore({
        text: typeof draft.text === "string" ? draft.text : "",
        images: Array.isArray(draft.images) ? draft.images.filter((item) => typeof item === "string") : [],
        tags: Array.isArray(draft.tags) ? draft.tags.filter((item) => typeof item === "string") : [],
        event: typeof draft.event === "string" ? draft.event : "",
        category: typeof draft.category === "string" ? draft.category : undefined,
      });
    } catch {
      // ignore corrupt draft
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps -- mount-only restore
  }, []);

  useEffect(() => {
    const hasContent =
      values.text.trim().length > 0 ||
      values.images.length > 0 ||
      values.tags.length > 0 ||
      values.event.trim().length > 0;

    if (!hasContent) {
      localStorage.removeItem(POST_COMPOSE_DRAFT_KEY);
      return;
    }

    localStorage.setItem(POST_COMPOSE_DRAFT_KEY, JSON.stringify(values));
  }, [values]);

  const draftSaved =
    values.text.trim().length > 0 ||
    values.images.length > 0 ||
    values.tags.length > 0 ||
    values.event.trim().length > 0;

  const clearDraft = () => {
    localStorage.removeItem(POST_COMPOSE_DRAFT_KEY);
  };

  return { draftSaved, clearDraft };
}

type SubmitButtonProps = {
  submitting: boolean;
  disabled: boolean;
  onClick: () => void;
  idleLabel: string;
  pendingLabel: string;
};

export function PostComposeSubmitButton({
  submitting,
  disabled,
  onClick,
  idleLabel,
  pendingLabel,
}: SubmitButtonProps) {
  return (
    <button
      type="button"
      onClick={onClick}
      disabled={disabled || submitting}
      aria-busy={submitting}
      className="cta-solid inline-flex flex-1 items-center justify-center gap-2 rounded-xl py-3 font-medium disabled:opacity-40"
    >
      {submitting ? <Loader2 size={14} className="animate-spin" aria-hidden /> : null}
      {submitting ? pendingLabel : idleLabel}
    </button>
  );
}
