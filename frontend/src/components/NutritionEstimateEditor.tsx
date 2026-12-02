import { useState, type FormEvent } from 'react';
import { reviewRequest, type IngredientPage, type NutritionCandidate, type NutritionEstimate } from '../api/nutrition';
import { EstimateNutrition } from './NutritionValues';

export function NutritionEstimateEditor({ menuId, token, searches, sauces }: {
  menuId: string; token: string; searches: Record<string, IngredientPage>; sauces: NutritionCandidate[];
}) {
  const [entries, setEntries] = useState<Record<string, { foodCode: string; product: string; grams: string }>>({});
  const [confirmed, setConfirmed] = useState(false);
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState<NutritionEstimate | null>(null);
  const [error, setError] = useState('');
  const rows = menuId === 'ramen-2'
    ? [['RAMEN', '라면'], ['RICE_CAKE', '떡'], ['DUMPLING', '만두']].map(([role, label]) => ({
      role, label, candidates: searches[role]?.candidates ?? [], pageNo: searches[role]?.pageNo ?? 1,
    }))
    : [{ role: 'SAUCE', label: '마라소스', candidates: sauces.filter(c => !c.unsuitable && c.reviewStatus !== 'REJECTED'), pageNo: 1 }];

  function edit(role: string, field: 'foodCode' | 'product' | 'grams', value: string) {
    setEntries(current => ({
      ...current,
      [role]: { ...(current[role] ?? { foodCode: '', product: '', grams: '' }), [field]: value },
    }));
    setConfirmed(false);
    setResult(null);
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!confirmed || busy) return;
    setBusy(true);
    setError('');
    try {
      const ingredients = rows.map(({ role, pageNo }) => ({
        role, pageNo, ...entries[role], grams: Number(entries[role]?.grams),
      }));
      setResult(await reviewRequest<NutritionEstimate>(menuId, token, '/estimate', {
        method: 'PUT', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ confirmed, ingredients }),
      }));
    } catch {
      setError('공식 후보, 확인된 제품과 중량을 다시 확인해 주세요. g 기준의 후보만 계산할 수 있어요.');
    } finally { setBusy(false); }
  }

  return <form className="notice review-fields" onSubmit={submit}>
    <h2>재료 기반 추정 영양정보</h2>
    <p className="muted">실제로 사용한 제품과 먹는 부분의 중량을 확인한 뒤 입력해 주세요. 공식 후보와 입력 중량의 조리 상태가 같아야 합니다.</p>
    {rows.map(({ role, label, candidates }) => <fieldset key={role} disabled={busy}>
      <legend>{label}</legend>
      <label>공식 식품 후보
        <select required value={entries[role]?.foodCode ?? ''} onChange={event => edit(role, 'foodCode', event.target.value)}>
          <option value="">공식 후보에서 선택</option>
          {candidates.filter(candidate => /^\s*\d+(?:\.\d+)?\s*g\s*$/i.test(candidate.servingSize ?? ''))
            .map(candidate => <option key={candidate.foodCode} value={candidate.foodCode}>
              {candidate.foodName} · {candidate.foodCode} · {candidate.servingSize}
            </option>)}
        </select>
      </label>
      <label>실제 제품 또는 재료명
        <input required maxLength={150} value={entries[role]?.product ?? ''} onChange={event => edit(role, 'product', event.target.value)} />
      </label>
      <label>실제 사용량 (g)
        <input required type="number" min="0.01" max="5000" step="any" value={entries[role]?.grams ?? ''}
          onChange={event => edit(role, 'grams', event.target.value)} />
      </label>
    </fieldset>)}
    <label><input type="checkbox" required checked={confirmed} disabled={busy}
      onChange={event => setConfirmed(event.target.checked)} /> 실제 제품·중량과 공식 후보의 조리 상태를 확인했습니다.</label>
    <button className="chip" type="submit" disabled={!token || !confirmed || busy}>추정값 계산 및 저장</button>
    {error && <p role="alert">{error}</p>}
    {result && <><p role="status">추정값을 저장했습니다.</p><EstimateNutrition estimate={result} /></>}
  </form>;
}
