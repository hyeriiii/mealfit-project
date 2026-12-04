export type ReviewStatus = 'PENDING_REVIEW' | 'APPROVED' | 'REJECTED';

export interface NutritionCandidate {
  foodCode: string;
  foodName: string;
  exactMatch: boolean;
  reviewStatus: ReviewStatus;
  servingSize: string | null;
  energyKcal: number | null;
  carbohydrateG: number | null;
  proteinG: number | null;
  fatG: number | null;
  sodiumMg: number | null;
  source: string;
  provenance?: { manufacturer: string | null; sourceUrl: string | null };
  searchTerm?: string | null;
  unsuitable?: boolean;
  suitabilityReason?: string | null;
  compositionWarning?: string | null;
  confirmationRequired?: boolean;
  evidenceRequired?: boolean;
  referenceOnly?: boolean;
  approvalEvidence?: { relationship: string; reason: string };
}

export interface SearchPage {
  totalCount: number | null;
  pageNo: number;
  numOfRows: number;
  returnedCount: number;
  searchTerm: string;
  candidates: NutritionCandidate[];
}

export interface IngredientPage {
  ingredient: string;
  searchTerm: string;
  pageNo: number;
  totalCount: number | null;
  candidates: NutritionCandidate[];
}

export interface NutritionEstimate {
  ingredients: { role: string; product: string; grams: number; source: NutritionCandidate }[];
  servingGrams: number;
  energyKcal: number | null;
  carbohydrateG: number | null;
  proteinG: number | null;
  fatG: number | null;
  sodiumMg: number | null;
}

export type PortionValues = Pick<NutritionCandidate, 'energyKcal' | 'carbohydrateG' | 'proteinG' | 'fatG' | 'sodiumMg'>;
export interface MealPortion {
  grams: number | null;
  basis: 'OFFICIAL' | 'ESTIMATED' | 'INGREDIENT_ESTIMATE' | 'UNKNOWN';
  scope: string | null;
  source: string | null;
  sourceUrl: string | null;
  comparable: boolean;
  componentOnly: boolean;
  note: string | null;
  values: PortionValues | null;
}

export interface MealNutrition { original: NutritionCandidate | null; portion: MealPortion }

export async function mealNutrition(menuId: string, signal: AbortSignal): Promise<MealNutrition> {
  const response = await fetch(base + '/menus/' + encodeURIComponent(menuId) + '/portion', { signal });
  if (!response.ok) throw new Error('영양정보를 불러오지 못했어요.');
  return response.json();
}

export async function estimatedNutrition(menuId: string, signal: AbortSignal): Promise<NutritionEstimate | null> {
  const response = await fetch('/api/tools/campusmeal/menus/' + encodeURIComponent(menuId) + '/estimate', { signal });
  return response.status === 200 ? response.json() : null;
}

export interface ApprovalReplacement {
  replacedAt: string;
  previous: NutritionCandidate;
  next: NutritionCandidate;
}

const base = '/api/tools/campusmeal';

export interface ReviewProgress {
  running: boolean;
  rows: {
    menuId: string; name: string; price: number; extra: boolean;
    state: 'UNSEARCHED' | 'SEARCHING' | 'COMPLETE' | 'FAILED';
    match: 'EXACT_MATCH' | 'SIMILAR_MATCH' | 'NO_MATCH' | 'REVIEW_REQUIRED' | null;
    candidateCount: number; approvedFoodCode: string | null; error: string | null;
    searchTerms: string[];
    foodGroup: 'SAUCE' | 'TOPPING' | 'DAIRY_CHEESE' | 'RICE' | 'PREPARED_DISH' | 'SIDE_DISH';
    suitableCount: number;
    targetedTerms: string[];
  }[];
}

export async function approvedNutrition(menuId: string, signal: AbortSignal): Promise<NutritionCandidate | null> {
  const response = await fetch(base + '/menus/' + encodeURIComponent(menuId) + '/nutrition', { signal });
  if (response.status === 204) return null;
  if (!response.ok) throw new Error('영양정보를 불러오지 못했어요.');
  const candidate: NutritionCandidate = await response.json();
  return candidate.reviewStatus === 'APPROVED' ? candidate : null;
}

export async function reviewRequest<T>(menuId: string, token: string, suffix = '', options: RequestInit = {}): Promise<T> {
  return adminRequest(encodeURIComponent(menuId) + suffix, token, options);
}

export async function batchReviewRequest<T>(token: string, suffix: string, options: RequestInit = {}): Promise<T> {
  return adminRequest('batch' + suffix, token, options);
}

async function adminRequest<T>(path: string, token: string, options: RequestInit): Promise<T> {
  const headers = new Headers(options.headers);
  headers.set('Authorization', 'Bearer ' + token);
  const response = await fetch(base + '/admin/nutrition/' + path, { ...options, headers });
  if (response.status === 401) throw new Error('관리자 토큰을 확인해 주세요.');
  if (response.status === 403 || response.status === 404) throw new Error('로컬 검토 모드 또는 선택한 항목을 확인해 주세요.');
  if (response.status === 409) throw new Error('현재 승인값을 다시 불러온 뒤 승인 변경을 진행해 주세요.');
  if (response.status === 422) throw new Error('이 후보는 개별 승인에서 경고를 확인하고 필요한 근거를 입력해 주세요.');
  if (!response.ok) throw new Error('요청을 처리하지 못했어요. 백엔드 설정이나 연결 상태를 확인해 주세요.');
  return response.json();
}
