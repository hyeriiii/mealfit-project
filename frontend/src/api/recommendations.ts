import type { Taste } from '../pages/TasteReport';
import type { MealPortion, NutritionCandidate } from './nutrition';

export const goals = [
  ['BALANCED', '균형 잡힌 식사'],
  ['HIGH_PROTEIN', '고단백 식사'],
  ['LOW_SODIUM', '저나트륨 식사'],
  ['WEIGHT_MANAGEMENT', '체중 관리'],
  ['HEARTY', '든든한 한 끼'],
  ['NONE', '목표 없음'],
] as const;

export interface RecommendationCriteria {
  maxBudget: number | null;
  minBudget?: number | null;
  goal: (typeof goals)[number][0];
  preferredMenuIds: string[];
  favoriteMenuIds: readonly string[];
  prioritizeFavorites: boolean;
  useCommunitySignals?: boolean;
  eatenMenuIds?: string[];
  prioritizeNew?: boolean;
  personalRatings?: Record<string, number>;
  excludeUnknownAllergens?: boolean;
  resultLimit?: number;
  portionRanking?: boolean;
  useKnn?: boolean;
  taste?: Omit<Taste, 'reflection'>;
}

export interface Recommendation {
  menuId: string;
  price: number;
  reasons: string[];
  nutrition: NutritionCandidate | null;
  portion: MealPortion | null;
  ai?: { model: string; neighbors: number; reason: string };
}

export interface RecommendationGroup {
  basis: string | null;
  items: Recommendation[];
}

export const recommendationError = '추천 결과를 불러오지 못했습니다. 다시 시도해 주세요.';

export async function getRecommendations(criteria: RecommendationCriteria, timeoutMs = 8000): Promise<RecommendationGroup[]> {
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const response = await fetch('/api/tools/campusmeal/recommendations', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(criteria),
      signal: controller.signal,
    });
    if (!response.ok) throw new Error(recommendationError);
    const groups = await response.json();
    if (!Array.isArray(groups)) throw new Error(recommendationError);
    return groups;
  } finally {
    clearTimeout(timeout);
  }
}
