/**
 * 화면 표시용 개인정보 마스킹 유틸.
 * 마스킹은 표시 전용이다 — tel: 링크 등 실제 동작에는 원본 값을 그대로 쓴다.
 */

/**
 * 전화번호 표시 마스킹: "010-1234-5678" → "010-1234-****".
 * 하이픈 유무와 무관하게 숫자만 뽑아 3-중간-4 형태로 재조립하고 끝 4자리를 가린다.
 * 형식을 알 수 없을 만큼 짧으면 전체를 가린다.
 */
export function maskPhone(phone: string): string {
  const digits = phone.replace(/\D/g, "");
  if (digits.length >= 9) {
    const head = digits.slice(0, 3);
    const mid = digits.slice(3, -4);
    return `${head}-${mid}-****`;
  }
  if (digits.length > 4) return `${digits.slice(0, -4)}****`;
  return "****";
}
