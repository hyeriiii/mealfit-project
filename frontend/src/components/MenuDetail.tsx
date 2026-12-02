import { useEffect, useRef, useState } from 'react';
import { approvedNutrition, estimatedNutrition, type NutritionCandidate, type NutritionEstimate } from '../api/nutrition';
import type { Menu } from '../types/menu';
import { FavoriteButton, MenuArt, won } from './MenuCatalog';
import { MenuReviews } from "./MenuReviews";
import { EstimateNutrition, NutritionValues } from './NutritionValues';

export function MenuDetail({ menu, saved, onToggle, onRecord, onClose, onExclude, onReviewChange }: {
  onExclude?: () => void; onReviewChange: () => void;
  menu: Menu; saved: boolean; onToggle: () => void; onRecord: () => void; onClose: () => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    const element = dialog.current;
    if (element && !element.open) element.showModal();
  }, []);

  const [nutrition, setNutrition] = useState<NutritionCandidate | null>(null);
  const [estimate, setEstimate] = useState<NutritionEstimate | null>(null);
  const [loading, setLoading] = useState(true);
  useEffect(() => {
    const request = new AbortController();
    Promise.all([
      approvedNutrition(menu.id, request.signal).catch(() => null),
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
        {loading ? <p role="status">영양정보 확인 중</p> : nutrition ? <>
          <h3>{menu.id === 'korean-7' && /모[짜차]렐[라러]|슈레드/.test(nutrition.foodName)
            ? '모짜렐라 치즈 참고 영양정보'
            : nutrition.exactMatch && !nutrition.referenceOnly ? '식약처 참고 영양정보' : '유사 식품 참고 영양정보'}</h3>
          {(!nutrition.exactMatch || nutrition.referenceOnly) && <p className="muted">식약처 원본 식품명 · {nutrition.foodName}</p>}
          <NutritionValues candidate={nutrition} />
          <p className="muted">{nutrition.source} · 제1학생회관 배식 실측값이 아닙니다.</p>
          {menu.id === 'korean-7' && <p className="muted">학교 사용 제품과 실제 토핑 중량은 미확인입니다.</p>}
        </> : estimate ? <EstimateNutrition estimate={estimate} /> : <h3>영양정보 확인 불가</h3>}
      </section>
      {nutrition && estimate && menu.id === 'chinese-7' &&
        <section className="notice"><EstimateNutrition estimate={estimate} /></section>}
      <p className="muted detail-allergy">알레르기 정보 미확인</p>
      {onExclude && <button className="chip" type="button" onClick={onExclude}>다시 추천받지 않기</button>}
      <MenuReviews menuId={menu.id} onChange={onReviewChange} />
    </div>
  </dialog>;
}
