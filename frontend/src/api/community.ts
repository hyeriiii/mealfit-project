export interface CommunityStats { hearts: number; reviewCount: number; average: number | null }
export interface Review { rating: number; comment: string }
export interface CommunityDetail {
  stats: CommunityStats;
  mine: Review | null;
  reviews: (Review & { nickname: string; badge: string | null })[];
}
export interface CommunityProfile { hearts: string[]; earned: string[]; badge: string | null; nickname: string }

export const badges = [
  ['first', '첫 리뷰', '첫 리뷰 작성'],
  ['explorer', '학식 탐험가', '서로 다른 메뉴 5개 리뷰'],
  ['collector', '찜 컬렉터', '서로 다른 메뉴 10개 찜'],
] as const;

function visitor() {
  const key = 'mealfit-community-visitor-v1';
  const existing = localStorage.getItem(key);
  if (existing && /^[a-f0-9]{64}$/.test(existing)) return existing;
  const secret = Array.from(crypto.getRandomValues(new Uint8Array(32)), byte => byte.toString(16).padStart(2, '0')).join('');
  localStorage.setItem(key, secret);
  return secret;
}

export async function communityRequest<T>(path: string, method = 'GET', body?: unknown): Promise<T> {
  const headers: Record<string, string> = { 'Content-Type': 'application/json' };
  if (path !== '/stats') headers['X-Mealfit-Visitor'] = visitor();
  const response = await fetch('/api/tools/campusmeal/community' + path, {
    method, headers, body: body === undefined ? undefined : JSON.stringify(body),
    cache: 'no-store', signal: AbortSignal.timeout(8000),
  });
  if (!response.ok) throw new Error('활동 정보를 불러오거나 저장하지 못했어요.');
  return response.json();
}
