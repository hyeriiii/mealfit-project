import { useEffect, useRef, useState, type FormEvent } from 'react';
import { approvedNutrition, type NutritionCandidate } from '../api/nutrition';
import cloud from '../assets/mealfit-cloud.png';
import { won } from '../components/MenuCatalog';
import {
  analyzeDiary, deleteEntry, entryPrice, foodCostByDate, forDate, isDiaryDate, localDate, mealsOfDay,
  paidAmount, weeklyDiary, readDiary, saveEntry, writeDiary, type DiaryEntry, type IntakeUnit, type MealOfDay,
} from '../data/diary';
import { menus } from '../data/menus';

const byId = new Map(menus.map(menu => [menu.id, menu]));
const formatAmount = new Intl.NumberFormat('ko-KR', { maximumFractionDigits: 2 });
const intakeLabels = { g: 'g', mL: 'mL', serving: '기준 제공량' };

function DiaryForm({ date, initialMenuId, initialMeal, editing, onSave, onCancel }: {
  date: string; initialMenuId?: string; initialMeal: MealOfDay; editing: DiaryEntry | null;
  onSave: (entry: DiaryEntry) => void; onCancel: () => void;
}) {
  const form = useRef<HTMLFormElement>(null);
  useEffect(() => {
    form.current?.focus();
  }, []);
  const [meal, setMeal] = useState<MealOfDay>(editing?.meal ?? initialMeal);
  const [menuId, setMenuId] = useState(editing?.menuId ?? initialMenuId ?? '');
  const submitted = useRef(false);
  const [query, setQuery] = useState('');
  const [payment, setPayment] = useState(editing ? String(paidAmount(editing)) : '');
  const [quantity, setQuantity] = useState(String(editing?.quantity ?? 1));
  const [amount, setAmount] = useState(editing?.intake ? String(editing.intake.amount) : '');
  const [unit, setUnit] = useState<IntakeUnit>(editing?.intake?.unit ?? 'g');
  const [matchesServing, setMatchesServing] = useState(editing?.intake?.unit === 'serving');
  const candidate = byId.get(menuId);

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (submitted.current || !candidate || (amount && unit === 'serving' && !matchesServing)) return;
    submitted.current = true;
    onSave({
      id: editing?.id ?? Array.from(crypto.getRandomValues(new Uint32Array(4)), value => value.toString(16).padStart(8, '0')).join(''), date, meal, menuId, quantity: Number(quantity),
      unitPrice: entryPrice(candidate, editing ?? undefined),
      paidAmount: payment === '' ? entryPrice(candidate, editing ?? undefined) * Number(quantity) : Number(payment),
      intake: amount ? { amount: Number(amount), unit } : null,
    });

  }

  return <form ref={form} tabIndex={-1} className="diary-card diary-form" onSubmit={submit} aria-label={editing ? '식단 기록 수정' : '식단에 추가'}>
    <h2>{editing ? '기록 수정' : '먹은 메뉴 추가'}</h2>
    <div className="diary-fields">
      <label>식사 시간<select value={meal} onChange={event => setMeal(event.target.value as MealOfDay)}>
        {mealsOfDay.map(value => <option key={value}>{value}</option>)}
      </select></label>
      <label>수량<input type="number" min="1" max="999" step="1" required value={quantity}
        onChange={event => setQuantity(event.target.value)} /></label>
    </div>
    <p className="muted">기록 날짜 {date}</p>
    <label>메뉴 검색<input type="search" value={query} onChange={event => setQuery(event.target.value)} /></label>
    <label>메뉴<select required value={candidate ? menuId : ''} onChange={event => {
      setMenuId(event.target.value);
      setPayment('');
      setAmount('');
      setMatchesServing(false);
    }}>
      <option value="">먹은 메뉴 선택</option>
      {menus.filter(menu => menu.id === menuId || menu.name.includes(query.trim())).map(menu => <option key={menu.id} value={menu.id}>{menu.name} · {menu.category} · {won(menu.price)}</option>)}
    </select></label>
    <label>실제 결제 금액 (원)<input type="number" min="0" max={Number.MAX_SAFE_INTEGER} step="1"
      value={payment === '' && candidate ? String(entryPrice(candidate, editing ?? undefined) * Number(quantity)) : payment}
      onChange={event => setPayment(event.target.value)} /></label>
    <div className="diary-fields">
      <label>총 실제 섭취량 (선택)<input type="number" min="0.01" max="100000" step="0.01"
        value={amount} onChange={event => setAmount(event.target.value)} /></label>
      <label>섭취량 단위<select value={unit} onChange={event => {
        setUnit(event.target.value as IntakeUnit);
        setMatchesServing(false);
      }}>
        <option value="g">g</option><option value="mL">mL</option><option value="serving">기준 제공량</option>
      </select></label>
    </div>
    <p className="muted">메뉴 가격이 결제 금액의 기본값이에요. 영양 합계에는 실제 먹은 전체 양을 입력해 주세요.</p>
    {unit === 'serving' && amount && <label className="diary-confirm">
      <input type="checkbox" required checked={matchesServing} onChange={event => setMatchesServing(event.target.checked)} />
      실제 먹은 양이 식약처 자료의 기준 제공량과 일치함을 확인했어요.
    </label>}
    <div className="diary-actions">
      <button className="primary" type="submit">{editing ? '수정 저장' : '기록 추가'}</button>
      <button className="chip" type="button" onClick={onCancel}>취소</button>
    </div>
  </form>;
}

export function DiaryPage({ initialMenuId }: { initialMenuId?: string }) {
  const [date, setDate] = useState(() => localDate());
  const [initial] = useState(() => {
    try { return { entries: readDiary(localStorage), error: false }; }
    catch { return { entries: [] as DiaryEntry[], error: true }; }
  });
  const [entries, setEntries] = useState(initial.entries);
  const [storageError, setStorageError] = useState(initial.error);
  const [addingTo, setAddingTo] = useState<MealOfDay | null>(null);
  const [suggestedMenu, setSuggestedMenu] = useState(initialMenuId);
  const quickRecord = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    if (suggestedMenu && !quickRecord.current?.open) quickRecord.current?.showModal();
  }, [suggestedMenu]);
  const [editing, setEditing] = useState<DiaryEntry | null>(null);
  const [message, setMessage] = useState('');
  const [approval, setApproval] = useState<{
    key: string; values: Map<string, NutritionCandidate | null>; failed: boolean;
  } | null>(null);
  const [retry, setRetry] = useState(0);
  const daily = forDate(entries, date);
  const cost = foodCostByDate(entries);
  const week = weeklyDiary(entries);
  const recent = [...cost].sort(([a], [b]) => b.localeCompare(a)).slice(0, 7);
  const maxCost = Math.max(1, ...recent.map(([, value]) => value));
  const ids = [...new Set(daily.map(entry => entry.menuId).filter(id => byId.has(id)))].sort().join(',');
  const analysis = analyzeDiary(daily, approval?.key === ids ? approval.values : new Map());
  const pending = !!ids && approval?.key !== ids;

  useEffect(() => {
    if (!ids) return;
    const request = new AbortController();
    let active = true;
    const timeout = window.setTimeout(() => request.abort(), 8000);
    Promise.allSettled(ids.split(',').map(async id => [id, await approvedNutrition(id, request.signal)] as const))
      .then(results => {
        if (!active) return;
        const values = new Map<string, NutritionCandidate | null>();
        for (const result of results) if (result.status === 'fulfilled') values.set(...result.value);
        setApproval({ key: ids, values, failed: results.some(result => result.status === 'rejected') });
      })
      .finally(() => window.clearTimeout(timeout));
    return () => {
      active = false;
      window.clearTimeout(timeout);
      request.abort();
    };
  }, [ids, retry]);

  function persist(next: DiaryEntry[], notice: string) {
    try {
      writeDiary(localStorage, next);
      setStorageError(false);
      setMessage(notice);
    } catch {
      setStorageError(true);
      setMessage('화면에는 반영했지만 저장하지 못했어요.');
    }
    setEntries(next);
    closeEditor();
  }

  function closeEditor() {
    setEditing(null);
    setAddingTo(null);
    setSuggestedMenu(undefined);
  }

  function changeDate(next: string) {
    if (!isDiaryDate(next)) return;
    setDate(next);
    closeEditor();
    setMessage('');
  }

  function stepDate(offset: number) {
    const day = new Date(date + 'T12:00:00');
    day.setDate(day.getDate() + offset);
    changeDate(localDate(day));
  }

  const [energy, carbs, protein, fat, sodium] = analysis.totals;
  const calorieMeals = new Set(analysis.rows.filter(row => row.values[0] !== null).map(row => row.entry.meal)).size;
  const macros = [carbs, protein, fat];
  const grams = macros.reduce((sum, item) => sum + (item.value ?? 0), 0);
  const showMacroShares = !pending && grams > 0 && macros.every(item =>
    item.value !== null && item.count === daily.length);
  const showEnergyShares = !pending && energy.value !== null && energy.value > 0 && energy.count === daily.length;
  let arcOffset = 0;
  const energySegments = showEnergyShares ? mealsOfDay.map((meal, index) => {
    const amount = analysis.rows.reduce((sum, row) => row.entry.meal === meal ? sum + (row.values[0] ?? 0) : sum, 0);
    const share = 100 * amount / (energy.value ?? 1);
    const offset = arcOffset;
    arcOffset += share;
    return { index, meal, share, offset };
  }).filter(segment => segment.share > 0) : [];

  return <section className="page diary-page">
    {suggestedMenu && <dialog ref={quickRecord} aria-label="오늘 먹었어요" onClose={closeEditor}>
      <div className="dialog-head"><strong>오늘 먹었어요</strong>
        <form method="dialog"><button className="chip">닫기</button></form>
      </div>
      <div className="dialog-body">
        <DiaryForm date={date} initialMeal="점심" initialMenuId={suggestedMenu} editing={null}
          onCancel={closeEditor} onSave={entry => persist(saveEntry(entries, entry), '식단에 추가했어요.')} />
      </div>
    </dialog>}
    <section className="diary-card diary-cost">
      <div className="diary-card-head"><h2>이번 주 기록한 학식비</h2><strong>{won(week.total)}</strong></div>
      <p className="muted">기록한 끼니 {week.meals}끼 · 월요일부터 일요일까지</p>
      {week.records.length > 0 && <details>
        <summary className="sub-link">날짜별 기록 보기</summary>
        <ul className="diary-graph">
          {week.records.map(entry => <li key={entry.id}>
            <div><span>{entry.date} · {entry.meal} · {byId.get(entry.menuId)?.name ?? '보관된 메뉴'}</span>
              <strong>{won(paidAmount(entry))}</strong></div>
          </li>)}
        </ul>
      </details>}
    </section>
    <header className="diary-heading">
      <h1>오늘의 식단</h1>
      <div className="diary-calendar">
        <button className="chip" type="button" aria-label="이전 날짜" onClick={() => stepDate(-1)}>‹</button>
        <input aria-label="기록 날짜" type="date" value={date} onChange={event => changeDate(event.target.value)} />
        <button className="chip" type="button" aria-label="다음 날짜" onClick={() => stepDate(1)}>›</button>
      </div>
    </header>
    <section className="diary-card diary-dashboard" aria-labelledby="diary-dashboard-title">
      <div className="diary-card-head">
        <h2 id="diary-dashboard-title">하루 영양 분석</h2>
        <span className="diary-tag">식약처 참고값</span>
      </div>
      <div className="diary-energy">
        <span>확인된 열량</span>
        <strong>{pending ? '확인 중' : energy.value === null ? '정보 없음' : formatAmount.format(energy.value) + ' kcal'}</strong>
        {!pending && energy.value !== null && energy.count < daily.length &&
          <small className="muted">열량을 계산할 수 있는 {calorieMeals}끼 · {energy.count} / {daily.length}개 메뉴 기준</small>}
      </div>
      <div className="diary-orbit">
        <svg viewBox="0 0 260 154" aria-hidden="true">
          <path className="diary-track" d="M14 140 A116 116 0 0 1 246 140" />
          {energySegments.map(({ index, meal, share, offset }) =>
            <path key={meal} className={'diary-segment diary-tone-' + index}
              d="M14 140 A116 116 0 0 1 246 140" pathLength="100"
              strokeDasharray={'0 ' + offset + ' ' + share + ' 100'} />)}
        </svg>
        <img src={cloud} alt="밥을 먹는 분홍 구름" width={1535} height={1025} />
      </div>
      {showEnergyShares && <p className="diary-ring-caption muted">열량의 식사별 비중
        {energySegments.map(({ index, meal }) => <span key={meal}><i className={'diary-tone-' + index} />{meal}</span>)}
      </p>}
      <ul className="diary-macros">
        {macros.map((item, index) => <li key={item.key}>
          <span>{item.label}</span>
          <strong>{pending ? '확인 중' : item.value === null ? '미확인' : formatAmount.format(item.value) + ' g'}</strong>
          {showMacroShares && <div className="diary-bar" aria-hidden="true">
            <span className={'diary-tone-' + index} style={{ width: 100 * (item.value ?? 0) / grams + '%' }} />
          </div>}
          {!pending && item.value !== null && item.count < daily.length &&
            <small className="muted">{item.count} / {daily.length}건</small>}
        </li>)}
      </ul>
      {showMacroShares && <p className="muted">막대는 세 영양소의 합계 중 각 영양소의 중량 비중이에요.</p>}
      <p className="muted">나트륨 {pending ? '확인 중' : sodium.value === null ? '미확인' :
        formatAmount.format(sodium.value) + ' mg' + (sodium.count < daily.length ? ' · ' + sodium.count + ' / ' + daily.length + '건 반영' : '')}</p>
      <p className="diary-coverage">영양 분석 반영 {pending ? '확인 중' : analysis.counted + ' / ' + daily.length + '건'}</p>
      <p className="muted">승인 참고값과 실제 섭취량의 기준이 맞는 기록만 계산해요. 실제 배식 측정값은 아니에요.</p>
      {!pending && daily.length > analysis.counted &&
        <p className="notice">영양정보 미확인 {daily.length - analysis.counted}건은 합계에서 제외했어요.</p>}
      {!pending && approval?.key === ids && approval.failed && <div className="diary-actions">
        <p role="status">일부 영양정보를 불러오지 못했어요.</p>
        <button className="chip" type="button" onClick={() => { setApproval(null); setRetry(value => value + 1); }}>다시 확인</button>
      </div>}
    </section>
    <p className="diary-guide"><strong>구름의 기록 팁</strong> 각 식사의 + 버튼으로 먹은 메뉴를 기록해 보세요.</p>
    {storageError && <p role="alert" className="notice">브라우저의 식단 저장소를 사용하지 못했어요. 새로고침하면 저장되지 않은 기록이 사라질 수 있어요.</p>}
    {!!message && <p className="muted" role="status">{message}</p>}
    {mealsOfDay.map(meal => {
      const rows = analysis.rows.filter(row => row.entry.meal === meal);
      return <section className="diary-card" key={meal}>
        <div className="diary-card-head">
          <h2>{meal}</h2>
          <button className="diary-add" type="button" aria-label={meal + ' 메뉴 추가'} onClick={() => {
            closeEditor();
            setAddingTo(meal);
          }}>+</button>
        </div>
        {rows.length === 0 && <p className="muted">기록한 메뉴가 없어요.</p>}
        {rows.map(({ entry, counted, values }) => {
          const menu = byId.get(entry.menuId);
          const basis = approval?.key === ids ? approval.values.get(entry.menuId)?.servingSize : null;
          return <article className="diary-record" key={entry.id}>
            <div><strong>{menu?.name ?? '현재 선택할 수 없는 메뉴'} × {entry.quantity}</strong>
              <span>{won(paidAmount(entry))}</span></div>
            <p className="muted">섭취량 {entry.intake ? formatAmount.format(entry.intake.amount) + ' ' + intakeLabels[entry.intake.unit] : '미입력'}
              {basis && ' · 영양 기준량 ' + basis}</p>
            <p className="muted">{pending ? '영양정보 확인 중' : !counted ? '영양정보 미확인'
              : values.some(value => value === null) ? '일부 영양성분만 합계에 반영' : '영양 합계에 반영'}</p>
            <div className="diary-actions">
              <button className="chip" type="button" onClick={() => { closeEditor(); setEditing(entry); }}>수정</button>
              <button className="chip" type="button" onClick={() =>
                persist(deleteEntry(entries, entry.id), '기록을 삭제했어요.')}>삭제</button>
            </div>
          </article>;
        })}
        {(addingTo === meal || editing?.meal === meal) &&
          <DiaryForm key={editing?.id ?? 'new'} date={date} initialMeal={meal}
            editing={editing} onCancel={closeEditor}
            onSave={entry => persist(saveEntry(entries, entry), editing ? '기록을 수정했어요.' : '식단에 추가했어요.')} />}
      </section>;
    })}
    <section className="diary-card diary-cost">
      <div className="diary-card-head"><h2>{date === localDate() ? '오늘의 총식비' : '선택한 날의 총식비'}</h2>
        <strong>{won(cost.get(date) ?? 0)}</strong></div>
      <p className="muted">기록한 메뉴 {daily.length}건</p>
    </section>
    <section className="diary-card">
      <h2>날짜별 식비</h2>
      <p className="muted">최근 기록한 7일의 식비를 비교해요.</p>
      {recent.length === 0 && <p className="muted">비교할 기록이 없어요.</p>}
      <ul className="diary-graph">
        {recent.map(([day, value]) => <li key={day}>
          <div><span>{day}{day === date && ' · 선택한 날짜'}</span><strong>{won(value)}</strong></div>
          <div className="diary-bar" aria-hidden="true"><span className="diary-tone-1" style={{ width: 100 * value / maxCost + '%' }} /></div>
        </li>)}
      </ul>
    </section>
  </section>;
}
