import { useEffect, useRef, useState } from 'react';
import { getRecommendations, type RecommendationCriteria } from '../api/recommendations';
import { MenuCatalog, won } from '../components/MenuCatalog';
import { browseMenus, type MenuPriceRange as Range, type MenuSort as Sort } from '../data/menuBrowse';
import { menus } from '../data/menus';
import { recommendationPreferences } from '../data/recommendationPreferences';
import { categories, type Budget, type Category, type Menu } from '../types/menu';
import type { Taste } from './TasteReport';

const limits = [4000, 5000, 6000, 7000];
const sorts: Record<Sort, string> = { default: '기본순', low: '가격 낮은순', high: '가격 높은순' };

export function MenuBrowse({ budget, favorites, goal = 'BALANCED', taste, onSelect, onToggle }: {
  budget: Budget | null;
  goal?: RecommendationCriteria['goal'];
  taste: Taste;
  favorites: string[]; onSelect: (menu: Menu) => void; onToggle: (id: string) => void;
}) {
  const [category, setCategory] = useState<Category | '전체'>('전체');
  const [range, setRange] = useState<Range | null>(null);
  const [sort, setSort] = useState<Sort>('default');
  const [sheet, setSheet] = useState(false);
  const [draftSort, setDraftSort] = useState<Sort>('default');
  const [draftRecommended, setDraftRecommended] = useState(false);
  const [recommended, setRecommended] = useState<Menu[] | null>(null);
  const [pending, setPending] = useState(false);
  const [error, setError] = useState(false);
  const [min, setMin] = useState('');
  const [max, setMax] = useState('');
  const dialog = useRef<HTMLDialogElement>(null);
  const categoryItems = (recommended ?? menus).filter(menu => category === '전체' || menu.category === category);
  const candidate = { min: Number(min), max: max === '' ? null : Number(max) };
  const valid = Number.isSafeInteger(candidate.min) && candidate.min >= 0 &&
    (candidate.max === null || Number.isSafeInteger(candidate.max) && candidate.max >= candidate.min) &&
    (!draftRecommended || Math.max(candidate.min, candidate.max ?? 0) <= 2147483647);
  const items = browseMenus(categoryItems, range, sort);
  const rangeLabel = range && (range.max === null ? won(range.min) + ' 이상'
    : range.min === 0 ? won(range.max) + ' 이하' : won(range.min) + ' ~ ' + won(range.max));

  useEffect(() => {
    if (sheet && !dialog.current?.open) dialog.current?.showModal();
  }, [sheet]);

  function openFilters() {
    setMin(range?.min ? String(range.min) : '');
    setMax(range?.max == null ? '' : String(range.max));
    setDraftSort(sort);
    setDraftRecommended(recommended !== null);
    setError(false);
    setSheet(true);
  }

  async function applyFilters() {
    if (!valid || pending) return;
    setError(false);
    setPending(true);
    try {
      if (draftRecommended) {
        const groups = await getRecommendations({
          minBudget: min ? candidate.min : null, maxBudget: candidate.max, goal, preferredMenuIds: [],
          ...await recommendationPreferences(taste, favorites),
        });
        setRecommended(groups.flatMap(group => group.items.flatMap(item => {
          const menu = menus.find(entry => entry.id === item.menuId);
          return menu ? [{ ...menu, price: item.price }] : [];
        })));
      } else {
        setRecommended(null);
      }
      setRange(min || max ? candidate : null);
      setSort(draftSort);
      dialog.current?.close();
    } catch {
      setError(true);
    } finally {
      setPending(false);
    }
  }

  return <section className="page">
    <p className="eyebrow">충남대학교 제1학생회관</p>
    <h1>학식 메뉴</h1>
    <div className="browse-chips" aria-label="메뉴 탐색 필터">
      <button type="button" className="chip" aria-haspopup="dialog" onClick={openFilters}>맞춤 필터 · 가격 및 정렬 ▾</button>
      {recommended && <button type="button" className="chip browse-active"
        onClick={() => setRecommended(null)}>맞춤 추천 ×</button>}
      {rangeLabel && <button type="button" className="chip browse-active"
        aria-label={rangeLabel + (recommended ? ' 수정' : ' 해제')}
        onClick={recommended ? openFilters : () => setRange(null)}>{rangeLabel}{recommended ? '' : ' ×'}</button>}
      {sort !== 'default' && <button type="button" className="chip browse-active"
        aria-label={sorts[sort] + ' 해제'} onClick={() => setSort('default')}>{sorts[sort]} ×</button>}
    </div>
    <div className="filters" role="group" aria-label="음식 분류">
      {(['전체', ...categories] as const).map(item => <button type="button" className="chip" key={item}
        aria-pressed={category === item} onClick={() => setCategory(item)}>{item}</button>)}
    </div>
    <div className="catalog-meta">
      <p className="muted" aria-live="polite">{items.length}개 메뉴</p>
    </div>
    {items.length ? <MenuCatalog items={items} preserveOrder={recommended !== null || sort !== "default"}
      showGroupHeadings={recommended === null && sort === "default"} favorites={favorites} onSelect={onSelect} onToggle={onToggle} />
      : <div className="empty"><p>조건에 맞는 메뉴가 없어요</p>
        <button type="button" className="chip" onClick={() => {
          setRecommended(null); setRange(null); setSort('default'); setCategory('전체');
        }}>필터 초기화</button></div>}
    {sheet && <dialog ref={dialog} aria-labelledby="browse-sheet-title" onClose={() => setSheet(false)}
      onCancel={event => { if (pending) event.preventDefault(); }}>
      <div className="dialog-head"><h2 id="browse-sheet-title">맞춤 필터</h2>
        <form method="dialog"><button className="chip" disabled={pending}>닫기</button></form></div>
      <fieldset className="dialog-body browse-sheet" disabled={pending}>
        <label className="mealfit-switch">
          <span><strong>맞춤 추천 메뉴만 보기</strong><small>내 식사 목표와 기록 반영 설정을 사용해요.</small></span>
          <input type="checkbox" role="switch" checked={draftRecommended}
            onChange={event => setDraftRecommended(event.target.checked)} />
        </label>
        <fieldset className="review-fields">
          <legend>가격</legend>
          <div className="filters">
            {[null, ...limits].map(limit => <button type="button" className="chip" key={limit ?? 'all'}
              aria-pressed={!min && max === (limit === null ? '' : String(limit))}
              onClick={() => { setMin(''); setMax(limit === null ? '' : String(limit)); }}>
              {limit === null ? '전체' : won(limit) + ' 이하'}</button>)}
            {budget && <button type="button" className="chip"
              onClick={() => { setMin(String(budget.min)); setMax(String(budget.max)); }}>내 예산 사용</button>}
          </div>
          <div className="budget-fields">
            <label>최소 가격 (원)<input type="number" min="0" step="1" value={min} onChange={event => setMin(event.target.value)} /></label>
            <label>최대 가격 (원)<input type="number" min="0" step="1" value={max} onChange={event => setMax(event.target.value)} /></label>
          </div>
        </fieldset>
        <label>정렬
          <select value={draftSort} onChange={event => setDraftSort(event.target.value as Sort)}>
            {(Object.keys(sorts) as Sort[]).map(value => <option key={value} value={value}>{sorts[value]}</option>)}
          </select>
        </label>
        {!valid && <p role="alert">최소·최대 가격 범위를 확인해 주세요.</p>}
        {error && <p role="alert">맞춤 추천을 불러오지 못했어요. 다시 시도해 주세요.</p>}
        <button type="button" className="primary" disabled={!valid} onClick={() => void applyFilters()}>
          {pending ? '메뉴 찾는 중…' : '필터 적용'}
        </button>
      </fieldset>
    </dialog>}
  </section>;
}
