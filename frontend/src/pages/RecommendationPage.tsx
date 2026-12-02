import { useState, type FormEvent } from 'react';
import { getRecommendations, goals, recommendationError, type RecommendationCriteria, type RecommendationGroup } from '../api/recommendations';
import { MenuCatalog, won } from '../components/MenuCatalog';
import { NutritionValues } from '../components/NutritionValues';
import { menus } from '../data/menus';
import type { Taste } from "./TasteReport";
import type { Menu } from '../types/menu';

const meals = menus.filter(menu => !menu.kind);
const byId = new Map(meals.map(menu => [menu.id, menu]));

export function RecommendationPage({ favorites, onSelect, onToggle, onRecord, taste, onExclude, goal = "BALANCED", onGoalChange, budgetMax }: {
  favorites: readonly string[];
  taste: Taste;
  budgetMax?: number;
  goal?: RecommendationCriteria['goal'];
  onGoalChange: (goal: RecommendationCriteria['goal']) => void;
  onExclude: (id: string) => void;
  onSelect: (menu: Menu) => void;
  onRecord: (menu: Menu) => void;
  onToggle: (id: string) => void;
}) {
  const [budget, setBudget] = useState(() => budgetMax !== undefined && budgetMax <= 2147483647 ? String(budgetMax) : '7000');
  const [preferred, setPreferred] = useState<string[]>([]);
  const [prioritizeFavorites, setPrioritizeFavorites] = useState(true);
  const [appliedBudget, setAppliedBudget] = useState<number | null>(null);
  const [groups, setGroups] = useState<RecommendationGroup[] | null>(null);
  const visibleGroups = groups?.map(group => ({
    ...group, items: group.items.filter(item => !taste.excluded.includes(item.menuId)),
  })).filter(group => group.items.length > 0);
  const [pending, setPending] = useState(false);
  const [error, setError] = useState('');

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (pending) return;
    setPending(true);
    setError('');
    setGroups(null);
    try {
      setAppliedBudget(budget ? Number(budget) : null);
      setGroups(await getRecommendations({
        maxBudget: budget ? Number(budget) : null, goal, preferredMenuIds: preferred,
        favoriteMenuIds: favorites, prioritizeFavorites, taste,
      }));
    } catch {
      setError(recommendationError);
    } finally {
      setPending(false);
    }
  }

  return <section className="page recommend-page">
    <div className="home-card recommend-card">
    <p className="eyebrow">충남대학교 제1학생회관</p>
    <h1>맞춤 학식 추천</h1>
    <form className="budget-form" onSubmit={submit}>
      <fieldset className="review-fields" disabled={pending}>
        <div className="budget-fields">
          <label>한 끼 예산
            <select value={budget} onChange={event => setBudget(event.target.value)}>
              {[...new Set([4000, 5000, 6000, 7000, ...(budgetMax !== undefined && budgetMax <= 2147483647 ? [budgetMax] : [])])].sort((a, b) => a - b).map(limit => <option key={limit} value={limit}>{won(limit)}</option>)}
              <option value="">제한 없음</option>
            </select>
          </label>
          <label>식단 목표
            <select autoFocus={window.location.hash.endsWith("?edit=goal")} value={goal} onChange={event => onGoalChange(event.target.value as RecommendationCriteria['goal'])}>
              {goals.map(([key, label]) => <option value={key} key={key}>{label}</option>)}
            </select>
          </label>
        </div>
        <details className="recommend-preferences">
          <summary>선호 메뉴 선택{preferred.length > 0 && ' · ' + preferred.length + '개'}</summary>
          <div className="preference-list">
            {meals.map(menu => <label key={menu.id}>
              <input type="checkbox" checked={preferred.includes(menu.id)} onChange={event => {
                const checked = event.target.checked;
                setPreferred(current => checked ? [...current, menu.id] : current.filter(id => id !== menu.id));
              }} /> {menu.name}
            </label>)}
          </div>
        </details>
        <label className="recommend-toggle">
          <input type="checkbox" checked={prioritizeFavorites} onChange={event => setPrioritizeFavorites(event.target.checked)} />
          즐겨찾기 메뉴 우선 고려
        </label>
        <button className="primary" type="submit">{pending ? '추천 확인 중…' : '메뉴 추천받기'}</button>
      </fieldset>
      {error && <div className="notice">
        <p role="alert">{error}</p>
        <button className="chip" type="submit" disabled={pending}>다시 시도</button>
      </div>}
    </form>
    </div>
    {visibleGroups && <div aria-live="polite">
      <h2 className="review-heading">추천 결과</h2>
      <p className="muted">같은 기준량의 참고값끼리만 비교해요. 실제 학식 1인분의 영양성분은 확인되지 않았어요.</p>
      {visibleGroups.length === 0 && <p className="empty">현재 조건에 맞는 일반 식사가 없어요.</p>}
      {visibleGroups.map(group => {
        const entries = new Map(group.items.map(item => [item.menuId, item]));
        const items = group.items.flatMap(item => {
          const menu = byId.get(item.menuId);
          return menu ? [{ ...menu, price: item.price }] : [];
        });
        return <section className="menu-group" key={group.basis ?? 'budget'}>
          <h2>{group.basis ? group.basis + ' 기준 영양정보 반영' : '예산·선호 기준'}</h2>
          <MenuCatalog items={items} favorites={favorites} onSelect={onSelect} onToggle={onToggle}
            showGroupHeadings={false} renderDetails={menu => {
              const entry = entries.get(menu.id);
              if (!entry) return null;
              return <div className="recommend-details">
                <button className="chip" type="button" onClick={() => onRecord(menu)}>먹었어요</button>
                <p className="muted">{appliedBudget !== null ? entry.reasons[0]?.replace('설정한 예산 이내예요.', won(appliedBudget) + ' 예산 안에 들어요.') : entry.reasons[0]}</p>
                <p className="muted">알레르기 정보 미확인</p>
                <button className="chip" type="button" onClick={() => onExclude(menu.id)}>다시 추천받지 않기</button>
                <details><summary className="muted">추천 기준 더 보기</summary><p className="muted">{entry.reasons.slice(1).join(' ')}</p></details>
                {entry.nutrition ? <>
                  <h3>{entry.nutrition.exactMatch && !entry.nutrition.referenceOnly ? '식약처 참고 영양정보' : '유사 메뉴 기준 · 식약처 참고 영양정보'}</h3>
                  {(!entry.nutrition.exactMatch || entry.nutrition.referenceOnly) && <p className="muted">식약처 원본 식품명 · {entry.nutrition.foodName}</p>}
                  <NutritionValues candidate={entry.nutrition} />
                  <p className="muted">{entry.nutrition.source}</p>
                </> : <p className="muted">영양정보 확인 불가</p>}
              </div>;
            }} />
        </section>;
      })}
    </div>}
  </section>;
}
