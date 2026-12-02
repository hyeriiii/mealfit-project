import type { Taste } from '../pages/TasteReport';
import type { NutritionCandidate } from './nutrition';

export const goals = [
  ['BALANCED', '균형 잡힌 식사'],
  ['WEIGHT_MANAGEMENT', '체중 관리'],
  ['HIGH_PROTEIN', '고단백 식사'],
  ['LOW_SODIUM', '저나트륨 식사'],
] as const;

export interface RecommendationCriteria {
  maxBudget: number | null;
  goal: (typeof goals)[number][0];
  preferredMenuIds: string[];
  favoriteMenuIds: readonly string[];
  prioritizeFavorites: boolean;
  taste?: Taste;
}

export interface Recommendation {
  menuId: string;
  price: number;
  reasons: string[];
  nutrition: NutritionCandidate | null;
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
