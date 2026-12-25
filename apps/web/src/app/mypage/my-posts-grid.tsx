"use client";

import { StaggerItem } from "@/components/scroll-reveal";
import { FallbackImage } from "@/components/fallback-image";
import { ListEmptyState } from "@/components/list-empty-state";
import { PostPreview } from "@/components/post-text";
import Link from "next/link";
import { ExternalLink, EyeOff, Heart, MessageCircle, PenLine, Clock } from "lucide-react";
import { fetchMyPostsPage, postTimeLabel, type Post } from "@/data/posts";
import { PaginatedSection } from "./paginated-section";
import { PostScheduleActions } from "./post-schedule-actions";

// 카드 하단 액션 버튼 공통 클래스. 색은 CSS 토큰이 테마를 처리한다.
const cardActionClass =
  "inline-flex items-center gap-1 rounded-full border px-3 py-1.5 text-[12px] transition-colors border-[rgba(var(--ink-rgb),0.12)] bg-[color:var(--glass-strong)] text-[color:var(--heading)] hover:bg-[color:var(--chip-bg)]";

const scheduledFormatter = new Intl.DateTimeFormat("ko-KR", { dateStyle: "medium", timeStyle: "short" });

function scheduledLabel(publishAt: string): string {
  const date = new Date(publishAt);
  return Number.isNaN(date.getTime()) ? publishAt : scheduledFormatter.format(date);
}

function MyPostCard({ post, onChanged }: { post: Post; onChanged: () => void }) {
  const image = post.images[0];

  return (
    <article
      className="overflow-hidden rounded-2xl border shadow-[0_20px_45px_-25px_rgba(0,0,0,0.45)]"
      style={{
        background: "var(--card)",
        borderColor: "var(--border)",
      }}
    >
      <Link href={`/posts/${post.id}`} className="block transition-transform hover:-translate-y-0.5">
        {image ? (
          <div className="aspect-[4/3] overflow-hidden">
            <FallbackImage src={image} alt="게시글 미리보기 이미지" thumbnail className="h-full w-full object-cover" />
          </div>
        ) : (
          <div
            className="flex aspect-[4/3] items-center p-6"
            style={{
              background: "linear-gradient(135deg, var(--accent-soft), var(--chip-bg))",
              color: "var(--foreground)",
            }}
          >
            <PostPreview text={post.text} className="line-clamp-4 text-[15px] leading-7" maxLength={280} />
          </div>
        )}

        <div className="space-y-3 p-4" style={{ color: "var(--foreground)" }}>
          {post.hidden && post.publishAt ? (
            // 예약 게시 대기 — 운영 숨김과 같은 hidden 플래그지만 publishAt 이 있으면 예약 상태다(도래하면 잡이 1분 내 공개).
            <p
              className="inline-flex items-center gap-1.5 rounded-full px-2.5 py-1 text-[11px]"
              style={{ background: "var(--accent-soft)", color: "var(--accent-strong)" }}
            >
              <Clock size={12} aria-hidden /> 예약 게시 대기 · {scheduledLabel(post.publishAt)}
            </p>
          ) : post.hidden ? (
            <p
              className="inline-flex items-center gap-1.5 rounded-full px-2.5 py-1 text-[11px]"
              style={{ background: "var(--danger-soft)", color: "var(--danger)" }}
            >
              <EyeOff size={12} aria-hidden /> 운영 정책에 따라 숨김 처리된 게시글입니다
            </p>
          ) : null}
          <div className="flex items-center justify-between gap-3">
            <span className="truncate text-[13px] font-medium">{post.author.name}</span>
            <span className="shrink-0 text-[11px] opacity-55">{postTimeLabel(post)}</span>
          </div>
          {image ? <PostPreview text={post.text} className="line-clamp-2 text-[13px] leading-6 opacity-80" maxLength={120} /> : null}
          {post.tags.length > 0 ? (
            <div className="flex flex-wrap gap-1.5">
              {post.tags.map((tag) => (
                <span
                  key={tag}
                  className="max-w-full truncate rounded-full px-2 py-0.5 text-[11px]"
                  style={{
                    background: "var(--accent-soft)",
                    color: "var(--accent-secondary)",
                  }}
                >
                  {tag}
                </span>
              ))}
            </div>
          ) : null}
          <div className="flex items-center gap-4 text-[12px] opacity-65">
            <span className="flex items-center gap-1">
              <Heart size={13} fill={post.likedByMe ? "currentColor" : "none"} /> {post.likes}
            </span>
            <span className="flex items-center gap-1">
              <MessageCircle size={13} /> {post.comments}
            </span>
          </div>
        </div>
      </Link>

      <div className="flex flex-wrap gap-2 border-t px-4 py-3" style={{ borderColor: "var(--border)" }}>
        <Link href={`/posts/${post.id}`} className={cardActionClass}>
          <ExternalLink size={12} aria-hidden /> 상세 보기
        </Link>
        {post.ownedByMe ? (
          <Link href={`/posts/${post.id}/edit`} className={cardActionClass}>
            <PenLine size={12} aria-hidden /> 편집
          </Link>
        ) : null}
        {post.ownedByMe && post.hidden && post.publishAt ? (
          <PostScheduleActions
            postId={post.id}
            publishAt={post.publishAt}
            actionClassName={cardActionClass}
            onChanged={onChanged}
          />
        ) : null}
      </div>
    </article>
  );
}

export function MyPostsGrid({ page, onPageChange }: { page: number; onPageChange: (page: number) => void }) {
  return (
    <PaginatedSection<Post>
      identityKey="posts"
      page={page}
      onPageChange={onPageChange}
      fetcher={fetchMyPostsPage}
      loadingLabel="내 게시글을 불러오는 중입니다."
      errorLabel="내 게시글을 불러오지 못했습니다."
      empty={
        <ListEmptyState
          title="아직 작성한 글이 없어요."
          action={
            <Link
              href="/posts/new"
              className="inline-flex items-center gap-1.5 rounded-full cta-solid px-5 py-2 text-[13px] font-medium"
            >
              <PenLine size={14} aria-hidden /> 글 작성하기
            </Link>
          }
        />
      }
      renderItems={(posts, reload) => (
        <div className="grid grid-cols-1 gap-5 sm:grid-cols-2 lg:grid-cols-3">
          {posts.map((post, i) => (
            <StaggerItem key={post.id} index={i}>
              <MyPostCard post={post} onChanged={reload} />
            </StaggerItem>
          ))}
        </div>
      )}
    />
  );
}
