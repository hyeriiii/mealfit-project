import type { NutritionCandidate, NutritionEstimate } from '../api/nutrition';

type NutritionFields = Pick<NutritionCandidate, 'servingSize' | 'energyKcal' | 'carbohydrateG' | 'proteinG' | 'fatG' | 'sodiumMg'>;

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
        <div key={label}><dt>{prefix}{label}</dt><dd>{value == null ? '정보 없음' : value + ' ' + unit}</dd></div>
      ))}
    </dl>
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
