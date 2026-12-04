import { useEffect, useRef, useState } from 'react';
import { mealNutrition, estimatedNutrition, type MealNutrition, type NutritionEstimate } from '../api/nutrition';
import type { Menu } from '../types/menu';
import { FavoriteButton, MenuArt, won } from './MenuCatalog';
import { MenuReviews } from "./MenuReviews";
import { EstimateNutrition, MealPortionNutrition } from './NutritionValues';

export function MenuDetail({ menu, saved, onToggle, onRecord, onClose, onExclude, onReviewChange }: {
  onExclude?: () => void; onReviewChange: () => void;
  menu: Menu; saved: boolean; onToggle: () => void; onRecord: () => void; onClose: () => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    const element = dialog.current;
    if (element && !element.open) element.showModal();
  }, []);

  const [nutrition, setNutrition] = useState<MealNutrition | null>(null);
  const [estimate, setEstimate] = useState<NutritionEstimate | null>(null);
  const [loading, setLoading] = useState(true);
  useEffect(() => {
    const request = new AbortController();
    Promise.all([
      mealNutrition(menu.id, request.signal).catch(() => null),
      menu.id === 'ramen-2' || menu.id === 'chinese-7'
        ? estimatedNutrition(menu.id, request.signal).catch(() => null) : Promise.resolve(null),
    ]).then(([approved, calculated]) => {
      if (!request.signal.aborted) {
        setNutrition(approved);
        setEstimate(calculated);
      }
    })
      .finally(() => { if (!request.signal.aborted) setLoading(false); });
    return () => request.abort();
  }, [menu.id]);
  return <dialog ref={dialog} aria-labelledby="meal-name" onClose={onClose}>
    <div className="dialog-head">
      <span>메뉴 상세</span>
      <form method="dialog"><button className="chip" autoFocus>닫기</button></form>
    </div>
    <div className="dialog-body">
      <div className="detail-art">
        <MenuArt menu={menu} />
        <FavoriteButton menu={menu} saved={saved} onToggle={onToggle} />
      </div>
      <h2 id="meal-name">{menu.name}</h2>
      <p className="muted">제1학생회관 · {menu.category}{menu.kind && ' · ' + menu.kind}</p>
      <p className="price">{won(menu.price)}</p>
      <button className="chip diary-detail-action" type="button" onClick={onRecord}>오늘 먹었어요</button>
      <section className="notice">
        {loading ? <p role="status">영양정보 확인 중</p> : nutrition ?
          <MealPortionNutrition portion={nutrition.portion} original={nutrition.original} editable />
          : <h3>영양정보를 불러오지 못했어요</h3>}
      </section>
      {estimate && <details className="notice">
        <summary>{menu.id === 'chinese-7' ? '마라 소스만 계산한 참고값' : '재료별 계산 근거'}</summary>
        <EstimateNutrition estimate={estimate} />
      </details>}
      <p className="muted detail-allergy">알레르기 정보 미확인</p>
      {onExclude && <button className="chip" type="button" onClick={onExclude}>다시 추천받지 않기</button>}
      <MenuReviews menuId={menu.id} onChange={onReviewChange} />
    </div>
  </dialog>;
}
