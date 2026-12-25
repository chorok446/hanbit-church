"use client";

import { useState } from "react";
import { isMembersImageUrl, recoverMembersImageSession } from "@/lib/members-image";

/**
 * 교인 전용 이미지의 로드 실패를 세션 갱신 후 1회 재시도한다. 그 외 이미지는 바로 onFail.
 * 반환한 imgKey 를 <img key> 에 넣어야 같은 주소를 다시 요청한다.
 * 재시도 여부는 주소별로 기억해, 같은 컴포넌트가 다른 이미지로 바뀌면 새로 한 번 시도한다.
 */
export function useMembersImageRetry(src: string, onFail: () => void) {
  const [triedSrc, setTriedSrc] = useState<string | null>(null);
  const [retriedSrc, setRetriedSrc] = useState<string | null>(null);

  const onError = () => {
    if (!isMembersImageUrl(src) || triedSrc === src) {
      onFail();
      return;
    }
    setTriedSrc(src);
    // 갱신이 실패했어도 재요청에 맡긴다. 여기서 onFail 을 부르면 그사이 다른 이미지로 넘어간 화면을
    // 실패로 표시할 수 있다 — 재요청이 또 실패하면 그 이미지의 onError 가 위 분기로 처리한다.
    void recoverMembersImageSession().then(() => setRetriedSrc(src));
  };

  return { imgKey: retriedSrc === src ? `${src}#retry` : src, onError };
}
