import { useState, type FormEvent } from 'react';
import type { Budget } from '../types/menu';

export function BudgetPage({ budget, onSave, onClear }: {
  budget: Budget | null;
  onSave: (budget: Budget) => void;
  onClear: () => void;
}) {
  const [min, setMin] = useState(String(budget?.min ?? 2500));
  const [max, setMax] = useState(String(budget?.max ?? 7500));
  const [error, setError] = useState('');

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const values = { min: Number(min), max: Number(max) };
    if (!min || !max || !Number.isSafeInteger(values.min) || !Number.isSafeInteger(values.max)
      || values.min < 0 || values.max < values.min) {
      setError('0원 이상을 입력하고 최대 예산을 최소 예산 이상으로 설정해 주세요.');
      return;
    }
    onSave(values);
  }

  return <section className="page">
    <h1>예산 설정</h1>
    <p className="muted">저장한 최대 예산을 맞춤 추천의 기본값으로 사용해요. 메뉴 목록의 가격 필터는 따로 설정할 수 있어요.</p>
    <form className="budget-form" onSubmit={submit}>
      <div className="budget-fields">
        <label>최소 예산 (원)
          <input type="number" inputMode="numeric" min="0" step="1" required value={min}
            onChange={event => { setMin(event.target.value); setError(''); }} />
        </label>
        <label>최대 예산 (원)
          <input type="number" inputMode="numeric" min="0" step="1" required value={max}
            onChange={event => { setMax(event.target.value); setError(''); }} />
        </label>
      </div>
      {error && <p className="form-error" role="alert">{error}</p>}
      <button className="primary" type="submit">예산 저장</button>
      {budget && <button className="chip" type="button" onClick={onClear}>예산 필터 해제</button>}
    </form>
  </section>;
}
