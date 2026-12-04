import { useState } from 'react';
import type { MealPortion, NutritionCandidate, NutritionEstimate } from '../api/nutrition';
import { portionAtIntake } from '../data/diary';

type NutritionFields = Pick<NutritionCandidate, 'servingSize' | 'energyKcal' | 'carbohydrateG' | 'proteinG' | 'fatG' | 'sodiumMg'>;
const amountFormat = new Intl.NumberFormat('ko-KR', { maximumFractionDigits: 2 });

export function NutritionValues({ candidate }: { candidate: NutritionFields }) {
  const prefix = /^100\s*g$/i.test(candidate.servingSize?.trim() ?? '') ? '100g당 ' : '';
  const fields = [
    ['열량', candidate.energyKcal, 'kcal'],
    ['탄수화물', candidate.carbohydrateG, 'g'],
    ['단백질', candidate.proteinG, 'g'],
    ['지방', candidate.fatG, 'g'],
    ['나트륨', candidate.sodiumMg, 'mg'],
  ] as const;

  return <>
    <p className="muted">{candidate.servingSize ? '기준량 ' + candidate.servingSize : '기준량 정보 없음'}</p>
    <dl className="nutrition">
      {fields.map(([label, value, unit]) => (
        <div key={label}><dt>{prefix}{label}</dt><dd>{value == null ? '정보 없음' : amountFormat.format(value) + ' ' + unit}</dd></div>
      ))}
    </dl>
  </>;
}

export function MealPortionNutrition({ portion, original, editable = false }: {
  portion: MealPortion | null; original: NutritionCandidate | null; editable?: boolean;
}) {
  const [amount, setAmount] = useState('');
  const basisLabel = portion?.basis === 'OFFICIAL' ? '공식 제공량' : '예상 1인분';
  const hasPortion = !!portion?.values && !!portion.grams;
  const grams = amount === '' ? portion?.grams : Number(amount);
  const values = hasPortion && grams ? portionAtIntake(portion, { amount: grams, unit: 'g' }, true) : null;
  return <>
    <h3>{hasPortion ? basisLabel + ' 영양정보' : '1인분 영양정보 미확인'}</h3>
    {portion?.scope && <p className="muted">계산 범위 · {portion.scope}</p>}
    {portion?.grams != null && <p className="muted">{basisLabel} {amountFormat.format(portion.grams)}g
      {portion.basis !== 'OFFICIAL' && ' · 추정 중량'}</p>}
    {hasPortion && editable && <label className="portion-amount">{portion.componentOnly ? '표시된 음식만 먹은 중량 (g)' : '실제 섭취량 (g)'}
      <input type="number" min="0.01" max="100000" step="0.01" inputMode="decimal"
        placeholder={String(portion.grams)} value={amount} onChange={event => setAmount(event.target.value)} />
    </label>}
    {values && <NutritionValues candidate={{ ...values, servingSize: amountFormat.format(grams ?? 0) + 'g' }} />}
    {hasPortion && !values && <p className="muted">섭취 중량을 확인해 주세요.</p>}
    {portion?.source && <p className="muted">제공량 근거 · {portion.sourceUrl
      ? <a className="sub-link" href={portion.sourceUrl} target="_blank" rel="noreferrer">{portion.source}</a>
      : portion.source}</p>}
    {portion?.note && <p className="muted">{portion.note}</p>}
    {original && <details className="portion-original">
      <summary>{/^100\s*g$/i.test(original.servingSize?.trim() ?? '') ? '100g당 원본 영양정보' : '원본 영양정보'}</summary>
      <p className="muted">{original.foodName} · {original.source}</p>
      <NutritionValues candidate={original} />
    </details>}
  </>;
}

export function EstimateNutrition({ estimate }: { estimate: NutritionEstimate }) {
  return <>
    <h3>재료 기반 추정 영양정보</h3>
    <NutritionValues candidate={{ ...estimate, servingSize: estimate.servingGrams + 'g (확인된 입력 중량 합계)' }} />
    <p className="muted">재료별 공식 기준량에 실제 중량을 적용해 합산한 값입니다. 식당 배식의 실측값은 아닙니다.</p>
    <ul className="muted">{estimate.ingredients.map(item => <li key={item.role}>
      {item.product} · {item.grams}g · {item.source.foodName} ({item.source.foodCode}, {item.source.servingSize}, {item.source.source})
    </li>)}</ul>
  </>;
}
