import { useEffect, useRef, useState } from 'react';
import { MenuCatalog, won } from '../components/MenuCatalog';
import { browseMenus, type MenuPriceRange as Range, type MenuSort as Sort } from '../data/menuBrowse';
import { menus } from '../data/menus';
import { categories, type Category, type Menu } from '../types/menu';

const limits = [4000, 5000, 6000, 7000];
const sorts: Record<Sort, string> = { default: '기본순', low: '가격 낮은순', high: '가격 높은순' };

export function MenuBrowse({ favorites, onSelect, onToggle }: {
  favorites: string[]; onSelect: (menu: Menu) => void; onToggle: (id: string) => void;
}) {
  const [category, setCategory] = useState<Category | '전체'>('전체');
  const [range, setRange] = useState<Range | null>(null);
  const [sort, setSort] = useState<Sort>('default');
  const [sheet, setSheet] = useState<'price' | 'sort' | null>(null);
  const [min, setMin] = useState('');
  const [max, setMax] = useState('');
  const dialog = useRef<HTMLDialogElement>(null);
  const categoryItems = menus.filter(menu => category === '전체' || menu.category === category);
  const candidate = { min: Number(min), max: max === '' ? null : Number(max) };
  const valid = Number.isSafeInteger(candidate.min) && candidate.min >= 0 &&
    (candidate.max === null || Number.isSafeInteger(candidate.max) && candidate.max >= candidate.min);
  const items = browseMenus(categoryItems, range, sort);
  const rangeLabel = range && (range.max === null ? won(range.min) + ' 이상'
    : range.min === 0 ? won(range.max) + ' 이하' : won(range.min) + ' ~ ' + won(range.max));

  useEffect(() => {
    if (sheet && !dialog.current?.open) dialog.current?.showModal();
  }, [sheet]);

  function openPrice() {
    setMin(range?.min ? String(range.min) : '');
    setMax(range?.max == null ? '' : String(range.max));
    setSheet('price');
  }

  return <section className="page">
    <p className="eyebrow">충남대학교 제1학생회관</p>
    <h1>학식 메뉴</h1>
    <div className="browse-chips" aria-label="메뉴 탐색 필터">
      <button type="button" className="chip" aria-haspopup="dialog" onClick={openPrice}>가격 ▾</button>
      {rangeLabel && <button type="button" className="chip browse-active" aria-label={rangeLabel + ' 해제'}
        onClick={() => setRange(null)}>{rangeLabel} ×</button>}
      <button type="button" className={'chip' + (sort === 'default' ? '' : ' browse-active')}
        aria-haspopup="dialog" onClick={() => setSheet('sort')}>{sort === 'default' ? '정렬' : sorts[sort]} ▾</button>
    </div>
    <div className="filters" role="group" aria-label="음식 분류">
      {(['전체', ...categories] as const).map(item => <button type="button" className="chip" key={item}
        aria-pressed={category === item} onClick={() => setCategory(item)}>{item}</button>)}
    </div>
    <div className="catalog-meta">
      <p className="muted" aria-live="polite">{items.length}개 메뉴</p>
      <a className="sub-link" href="#recommendations">맞춤 추천</a>
    </div>
    {items.length ? <MenuCatalog items={items} preserveOrder={sort !== "default"} showGroupHeadings={sort === "default"} favorites={favorites} onSelect={onSelect} onToggle={onToggle} />
      : <div className="empty"><p>조건에 맞는 메뉴가 없어요</p>
        <button type="button" className="chip" onClick={() => { setRange(null); setSort('default'); setCategory('전체'); }}>필터 초기화</button></div>}
    {sheet && <dialog ref={dialog} aria-labelledby="browse-sheet-title" onClose={() => setSheet(null)}>
      <div className="dialog-head"><h2 id="browse-sheet-title">{sheet === 'price' ? '가격' : '정렬'}</h2>
        <form method="dialog"><button className="chip">닫기</button></form></div>
      <div className="dialog-body browse-sheet">
        {sheet === 'price' ? <>
          <div className="filters">
            {[null, ...limits].map(limit => <button type="button" className="chip" key={limit ?? 'all'}
              aria-pressed={!min && max === (limit === null ? '' : String(limit))}
              onClick={() => { setMin(''); setMax(limit === null ? '' : String(limit)); }}>
              {limit === null ? '전체' : won(limit) + ' 이하'}</button>)}
          </div>
          <div className="budget-fields">
            <label>최소 가격 (원)<input type="number" min="0" step="1" value={min} onChange={event => setMin(event.target.value)} /></label>
            <label>최대 가격 (원)<input type="number" min="0" step="1" value={max} onChange={event => setMax(event.target.value)} /></label>
          </div>
          {!valid && <p role="alert">최대 가격은 최소 가격 이상이어야 해요.</p>}
          <button type="button" className="primary" disabled={!valid} onClick={() => {
            setRange(min || max ? candidate : null);
            dialog.current?.close();
          }}>{valid ? '메뉴 ' + browseMenus(categoryItems, candidate).length + '개 보기' : '가격을 확인해 주세요'}</button>
        </> : (Object.keys(sorts) as Sort[]).map(value => <button type="button" className="chip" key={value}
          aria-pressed={sort === value} onClick={() => { setSort(value); dialog.current?.close(); }}>{sorts[value]}</button>)}
      </div>
    </dialog>}
  </section>;
}
