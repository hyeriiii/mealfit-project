import { useState, type FormEvent } from 'react';
import { getRecommendations, goals, recommendationError, type RecommendationCriteria, type RecommendationGroup } from '../api/recommendations';
import { MenuCatalog, won } from '../components/MenuCatalog';
import { useCounts } from '../components/CommunityCounts';
import { MealPortionNutrition } from '../components/NutritionValues';
import { recommendationPreferences } from '../data/recommendationPreferences';
import { menus } from '../data/menus';
import { reflectionOptions, type Taste } from "./TasteReport";
import type { Budget, Menu } from '../types/menu';

const meals = menus.filter(menu => !menu.kind);
const byId = new Map(meals.map(menu => [menu.id, menu]));
const maxBudgetAmount = 2147483647;
const sliderMax = 15000;
const goalHelp: Record<RecommendationCriteria['goal'], string> = {
  BALANCED: '탄수화물·단백질·지방의 균형을 보고 싶어요.',
  WEIGHT_MANAGEMENT: '열량이 비교적 낮은 메뉴를 찾고 있어요.',
  HIGH_PROTEIN: '단백질이 많은 메뉴를 찾고 있어요.',
  LOW_SODIUM: '나트륨이 적은 메뉴를 찾고 있어요.',
  HEARTY: '열량이 비교적 높은 메뉴를 찾고 있어요.',
  NONE: '예산과 메뉴 취향으로 고르고 싶어요.',
};

export function RecommendationPage({ favorites, onSelect, onToggle, onRecord, taste, onTasteChange,
  onExclude, goal = "BALANCED", onGoalChange, savedBudget }: {
  favorites: readonly string[];
  taste: Taste;
  savedBudget: Budget | null;
  onTasteChange: (taste: Taste) => void;
  goal?: RecommendationCriteria['goal'];
  onGoalChange: (goal: RecommendationCriteria['goal']) => void;
  onExclude: (id: string) => void;
  onSelect: (menu: Menu) => void;
  onRecord: (menu: Menu) => void;
  onToggle: (id: string) => void;
}) {
  const [min, setMin] = useState(() => String(savedBudget && savedBudget.max <= maxBudgetAmount ? savedBudget.min : 4000));
  const [max, setMax] = useState(() => String(savedBudget && savedBudget.max <= maxBudgetAmount ? savedBudget.max : 7000));
  const [preferred, setPreferred] = useState<string[]>([]);
  const [prioritizeNew, setPrioritizeNew] = useState(false);
  const [useCommunitySignals, setUseCommunitySignals] = useState(true);
  const [useKnn, setUseKnn] = useState(true);
  const [requestedKnn, setRequestedKnn] = useState(false);
  const counts = useCounts();
  const [dismissed, setDismissed] = useState<string[]>([]);
  const [groups, setGroups] = useState<RecommendationGroup[] | null>(null);
  const visibleGroups = groups?.map(group => ({
    ...group, items: group.items.filter(item => !dismissed.includes(item.menuId)
      && (!(taste.reflection.all && taste.reflection.excluded) || !taste.excluded.includes(item.menuId))),
  })).filter(group => group.items.length > 0);
  const [pending, setPending] = useState(false);
  const [error, setError] = useState('');
  const { reflection } = taste;
  const enabled = reflectionOptions.filter(([key]) => reflection[key]).length;
  const useHistory = reflection.all && reflection.history;
  const allergies = reflection.allergies ? taste.allergies : [];
  const minBudget = min === '' ? null : Number(min);
  const maxBudget = max === '' ? null : Number(max);
  const validAmount = (value: number | null) => value === null
    || (Number.isSafeInteger(value) && value >= 0 && value <= maxBudgetAmount);
  const validBudget = validAmount(minBudget) && validAmount(maxBudget)
    && (minBudget === null || maxBudget === null || minBudget <= maxBudget);
  const budgetLabel = minBudget === null && maxBudget === null ? '제한 없음'
    : maxBudget === null ? won(minBudget ?? 0) + ' 이상'
    : minBudget === null ? won(maxBudget) + ' 이하' : won(minBudget) + ' ~ ' + won(maxBudget);
  const lower = Math.min(sliderMax, Math.max(0, minBudget ?? 0));
  const upper = Math.min(sliderMax, Math.max(lower, maxBudget ?? sliderMax));

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (pending || !validBudget) return;
    setPending(true);
    setError('');
    setGroups(null);
    setDismissed([]);
    try {
      setGroups(await getRecommendations({
        minBudget, maxBudget, goal, preferredMenuIds: preferred, resultLimit: 3,
        ...await recommendationPreferences(taste, favorites, prioritizeNew),
        useCommunitySignals,
        useKnn,
      }));
      setRequestedKnn(useKnn);
    } catch {
      setError(recommendationError);
    } finally {
      setPending(false);
    }
  }

  return <section className="page recommend-page">
    <div className="home-card recommend-card">
    <p className="eyebrow">충남대학교 제1학생회관</p>
    <h1>밀핏이랑 식사 정하기</h1>
    <form className="budget-form" onSubmit={submit}>
      <fieldset className="review-fields" disabled={pending}>
        <fieldset className="review-fields recommend-section">
          <legend>한 끼 예산</legend>
          <p className="recommend-budget-label">{validBudget ? budgetLabel : '예산 범위를 확인해 주세요'}</p>
          <div className="budget-fields">
            <label>최소 금액 (원)<input type="number" min="0" max={maxBudgetAmount} step="1" inputMode="numeric"
              value={min} onChange={event => setMin(event.target.value)} placeholder="제한 없음" /></label>
            <label>최대 금액 (원)<input type="number" min="0" max={maxBudgetAmount} step="1" inputMode="numeric"
              value={max} onChange={event => setMax(event.target.value)} placeholder="제한 없음" /></label>
          </div>
          <div className="recommend-range">
            <div aria-hidden="true" className="recommend-range-track">
              <span style={{ left: lower / sliderMax * 100 + '%', right: (1 - upper / sliderMax) * 100 + '%' }} />
            </div>
            <input type="range" min="0" max={sliderMax} step="100" value={lower}
              aria-label="최소 예산 조절" aria-valuetext={won(lower)}
              onChange={event => setMin(String(Math.min(Number(event.target.value), maxBudget ?? sliderMax)))} />
            <input type="range" min="0" max={sliderMax} step="100" value={upper}
              aria-label="최대 예산 조절" aria-valuetext={won(upper)}
              onChange={event => setMax(String(Math.max(Number(event.target.value), minBudget ?? 0)))} />
          </div>
          <p className="recommend-range-label muted"><span>0원</span><span>{won(sliderMax)}</span></p>
        </fieldset>
        <fieldset className="review-fields recommend-section">
          <legend>오늘의 식사 목표</legend>
          <div className="recommend-goals">
            {goals.map(([key, label]) => <button className="chip" type="button" key={key} aria-pressed={goal === key}
              autoFocus={goal === key && window.location.hash.endsWith('?edit=goal')}
              onClick={() => onGoalChange(key)}>{label}</button>)}
          </div>
          <details className="recommend-preferences">
            <summary>어떤 목표가 좋을지 모르겠어요</summary>
            <p className="muted">지금 원하는 식사에 가까운 설명을 골라보세요.</p>
            <div className="mealfit-goal-help">
              {goals.map(([key]) => <button type="button" className="chip" key={key}
                aria-pressed={goal === key} onClick={() => onGoalChange(key)}>{goalHelp[key]}</button>)}
            </div>
          </details>
          <p className="muted">식단 목표는 비교 가능한 1인분 영양정보가 있는 메뉴에 적용해요.</p>
        </fieldset>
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
        <fieldset className="review-fields recommend-section">
          <legend>추천에 반영할 항목</legend>
          <label className="mealfit-switch">
            <span><strong>비슷한 학식 AI 추천</strong><small>선호·찜·별점·식사 기록에 있는 메뉴와 비교해요.</small></span>
            <input type="checkbox" role="switch" checked={useKnn}
              onChange={event => setUseKnn(event.target.checked)} />
          </label>
          <label className="mealfit-switch">
            <span><strong>내 식사 기록 반영</strong><small>{reflection.all ? enabled + '개 항목 반영 중' : '반영 꺼짐'}</small></span>
            <input type="checkbox" role="switch" checked={reflection.all}
              onChange={event => onTasteChange({ ...taste, reflection: { ...reflection, all: event.target.checked } })} />
          </label>
          <a className="sub-link" href="#home/recommendations/preferences">내 식사 기록 반영 설정</a>
          <label className="mealfit-switch">
            <span><strong>새 메뉴 위주 추천</strong><small>{useHistory ? '먹어본 기록에 없는 메뉴를 우선해요.' : '먹어본 메뉴 반영을 켜면 사용할 수 있어요.'}</small></span>
            <input type="checkbox" role="switch" disabled={!useHistory} checked={useHistory && prioritizeNew}
              onChange={event => setPrioritizeNew(event.target.checked)} />
          </label>
          <label className="mealfit-switch">
            <span><strong>학생들의 별점과 찜 수 참고</strong><small>다른 추천 기준이 같을 때 참여 수를 함께 고려해요.</small></span>
            <input type="checkbox" role="switch" checked={useCommunitySignals}
              onChange={event => setUseCommunitySignals(event.target.checked)} />
          </label>
          <p className="notice">{!reflection.allergies ? '알레르기 제외 꺼짐' : allergies.length
            ? '알레르기 제외 적용 중 · 정보 미확인 메뉴도 제외' : '알레르기 미설정'}{' '}
            <a className="sub-link" href="#home/recommendations/preferences?edit=allergies">설정 보기</a></p>
        </fieldset>
        <button className="primary" type="submit" disabled={!validBudget}>{pending ? '추천 확인 중…' : '맞춤 메뉴 추천받기'}</button>
      </fieldset>
      {error && <div className="notice">
        <p role="alert">{error}</p>
        <button className="chip" type="submit" disabled={pending}>다시 시도</button>
      </div>}
    </form>
    </div>
    {visibleGroups && <div aria-live="polite">
      <h2 className="review-heading">추천 결과</h2>
      {requestedKnn && !!visibleGroups.length && !visibleGroups.some(group => group.items.some(item => item.ai)) &&
        <p className="muted">비슷한 메뉴를 비교할 자료가 부족해 기존 설정을 기준으로 추천했어요.</p>}
      <p className="muted">비교 가능한 메뉴에 예상 1인분 영양을 반영해요. 배식량과 조리법에 따라 실제 값은 달라질 수 있어요.</p>
      {visibleGroups.length === 0 && <p className="empty">{allergies.length
        ? '설정한 예산과 알레르기 조건에 맞는 메뉴가 없어요. 현재 학식의 알레르기 정보는 식당에서 확인해 주세요.'
        : '현재 조건에 맞는 일반 식사가 없어요.'}</p>}
      {visibleGroups.map(group => {
        const entries = new Map(group.items.map(item => [item.menuId, item]));
        const items = group.items.flatMap(item => {
          const menu = byId.get(item.menuId);
          return menu ? [{ ...menu, price: item.price }] : [];
        });
        return <section className="menu-group" key={group.basis ?? 'budget'}>
          <h2>{group.basis ? group.basis + ' 영양 기준 반영' : '예산·선호 기준'}</h2>
          <MenuCatalog items={items} favorites={favorites} onSelect={onSelect} onToggle={onToggle} preserveOrder
            showGroupHeadings={false} renderDetails={menu => {
              const entry = entries.get(menu.id);
              if (!entry) return null;
              const stats = counts[menu.id];
              return <div className="recommend-details">
                <button className="chip" type="button" onClick={() => onRecord(menu)}>먹었어요</button>
                <p className="muted">{entry.reasons[0]}</p>
                {entry.ai && <p className="muted"><strong className="diary-tag">AI 추천</strong> {entry.ai.reason}</p>}
                <p className="muted">알레르기 정보 미확인</p>
                {stats && <p className="muted">
                  {stats.average === null ? '별점 없음' : '별점 ' + stats.average.toFixed(1) + ' · 리뷰 ' + stats.reviewCount + '개'}
                  {' · 찜 ' + stats.hearts + '개'}
                </p>}
                <button className="chip" type="button" onClick={() => {
                  onExclude(menu.id);
                  setDismissed(current => [...current, menu.id]);
                }}>다시 추천받지 않기</button>
                <details><summary className="muted">추천 기준 더 보기</summary><p className="muted">{entry.reasons.slice(1).join(' ')}</p></details>
                <MealPortionNutrition portion={entry.portion} original={entry.nutrition} />
              </div>;
            }} />
        </section>;
      })}
    </div>}
  </section>;
}
