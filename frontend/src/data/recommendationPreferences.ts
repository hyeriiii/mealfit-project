import { communityRequest, type Review } from '../api/community';
import type { RecommendationCriteria } from '../api/recommendations';
import type { Taste } from '../pages/TasteReport';
import { customFoodId, recordedMeals } from './diary';

export async function recommendationPreferences(taste: Taste, favorites: readonly string[], prioritizeNew = false) {
  const { reflection } = taste;
  const useHistory = reflection.all && reflection.history;
  const reviews = reflection.all && reflection.ratings ? await communityRequest<Record<string, Review>>('/my-reviews') : {};
  return {
    portionRanking: true,
    favoriteMenuIds: favorites,
    prioritizeFavorites: reflection.all && reflection.favorites,
    eatenMenuIds: useHistory ? [...new Set(recordedMeals().map(entry => entry.menuId).filter(id => id !== customFoodId))] : [],
    prioritizeNew: useHistory && prioritizeNew,
    personalRatings: Object.fromEntries(Object.entries(reviews).map(([id, review]) => [id, review.rating])),
    excludeUnknownAllergens: reflection.allergies,
    taste: {
      allergies: reflection.allergies ? taste.allergies : [],
      excluded: reflection.all && reflection.excluded ? taste.excluded : [],
      liked: reflection.all && reflection.ingredients ? taste.liked : [],
      disliked: reflection.all && reflection.ingredients ? taste.disliked : [],
      tags: reflection.all && reflection.tags ? taste.tags : [],
    },
  } satisfies Partial<RecommendationCriteria>;
}
