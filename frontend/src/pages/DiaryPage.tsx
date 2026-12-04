import { useEffect, useRef, useState, type FormEvent } from 'react';
import { mealNutrition, type MealNutrition } from '../api/nutrition';
import cloud from '../assets/mealfit-cloud.png';
import { won } from '../components/MenuCatalog';
import { NutritionValues } from '../components/NutritionValues';
import {
  analyzeDiary, customFoodId, deleteEntry, entryPrice, foodCostByDate, forDate, isDiaryDate, localDate, mealsOfDay,
  paidAmount, portionAtIntake, weeklyDiary, readDiary, saveEntry, writeDiary, type DiaryEntry, type IntakeUnit, type MealOfDay,
} from '../data/diary';
import { menus } from '../data/menus';

const byId = new Map(menus.map(menu => [menu.id, menu]));
const formatAmount = new Intl.NumberFormat('ko-KR', { maximumFractionDigits: 2 });
const intakeLabels = { g: 'g', mL: 'mL', serving: '기준 제공량', portion: '예상 1인분 단위' };

function diaryFoodName(entry: DiaryEntry) {
  return entry.customName ?? byId.get(entry.menuId)?.name ?? '보관된 메뉴';
}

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
  const [custom, setCustom] = useState(editing?.menuId === customFoodId);
  const [customName, setCustomName] = useState(editing?.customName ?? '');
  const submitted = useRef(false);
  const [query, setQuery] = useState('');
  const [payment, setPayment] = useState(editing ? String(paidAmount(editing)) : '');
  const [quantity, setQuantity] = useState(String(editing?.quantity ?? 1));
  const [amount, setAmount] = useState(editing?.intake ? String(editing.intake.amount) : '');
  const [unit, setUnit] = useState<IntakeUnit>(editing?.intake?.unit ?? 'g');
  const [matchesServing, setMatchesServing] = useState(editing?.intake?.unit === 'serving');
  const candidate = byId.get(menuId);
  const [servingInfo, setServingInfo] = useState<{ menuId: string; data: MealNutrition } | null>(null);
  useEffect(() => {
    if (!menuId || custom) return;
    const request = new AbortController();
    const timeout = window.setTimeout(() => request.abort(), 8000);
    void mealNutrition(menuId, request.signal).then(data => {
      if (!request.signal.aborted) setServingInfo({ menuId, data });
    }).catch(() => {}).finally(() => window.clearTimeout(timeout));
    return () => {
      window.clearTimeout(timeout);
      request.abort();
    };
  }, [menuId, custom]);
  const portion = !custom && servingInfo?.menuId === menuId ? servingInfo.data.portion : null;
  const preview = portionAtIntake(portion, { amount: Number(amount), unit });

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (submitted.current || (custom ? !customName.trim() : !candidate)
      || (!custom && amount && unit === 'serving' && !matchesServing)) return;
    const unitPrice = !custom && candidate ? entryPrice(candidate, editing ?? undefined) : 0;
    submitted.current = true;
    onSave({
      id: editing?.id ?? Array.from(crypto.getRandomValues(new Uint32Array(4)), value => value.toString(16).padStart(8, '0')).join(''),
      date, meal, menuId: custom ? customFoodId : menuId, quantity: Number(quantity),
      ...(custom ? { customName: customName.trim() } : {}),
      unitPrice,
      paidAmount: payment === '' ? unitPrice * Number(quantity) : Number(payment),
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
    <div className="filters" role="group" aria-label="음식 입력 방법">
      {[false, true].map(value => <button key={String(value)} className="chip" type="button" aria-pressed={custom === value}
        onClick={() => {
          if (custom === value) return;
          setCustom(value);
          setPayment('');
          setAmount('');
          setUnit('g');
          setMatchesServing(false);
        }}>{value ? '다른 음식 직접 입력' : '학식 메뉴'}</button>)}
    </div>
    {custom ? <label>음식 이름<input value={customName} required maxLength={100} placeholder="예: 집밥, 샌드위치"
      onChange={event => {
        event.target.setCustomValidity(event.target.value.trim() ? '' : '음식 이름을 입력해 주세요.');
        setCustomName(event.target.value);
      }} /></label> : <>
    <label>메뉴 검색<input type="search" value={query} onChange={event => setQuery(event.target.value)} /></label>
    <label>메뉴<select required value={candidate ? menuId : ''} onChange={event => {
      setMenuId(event.target.value);
      setPayment('');
      setAmount('');
      setUnit('g');
      setMatchesServing(false);
    }}>
      <option value="">먹은 메뉴 선택</option>
      {menus.filter(menu => menu.id === menuId || menu.name.includes(query.trim())).map(menu => <option key={menu.id} value={menu.id}>{menu.name} · {menu.category} · {won(menu.price)}</option>)}
    </select></label></>}
    <label>실제 결제 금액 (원)<input type="number" min="0" max={Number.MAX_SAFE_INTEGER} step="1"
      value={!custom && payment === '' && candidate ? String(entryPrice(candidate, editing ?? undefined) * Number(quantity)) : payment}
      onChange={event => setPayment(event.target.value)} /></label>
    <div className="diary-fields">
      <label>총 실제 섭취량 (선택)<input type="number" min="0.01" max="100000" step="0.01"
        value={amount} onChange={event => setAmount(event.target.value)} /></label>
      <label>섭취량 단위<select value={unit} onChange={event => {
        setUnit(event.target.value as IntakeUnit);
        setMatchesServing(false);
      }}>
        <option value="g">g</option><option value="mL">mL</option>
        {(custom || unit === 'serving') && <option value="serving">{custom ? '인분' : '원본 기준 제공량'}</option>}
        {(portion?.values || unit === 'portion') && <option value="portion">예상 1인분 단위</option>}
      </select></label>
    </div>
    <p className="muted">{custom ? '결제 금액과 섭취량은 선택이에요. 직접 입력한 음식은 영양 합계에서 제외돼요.'
      : '메뉴 가격이 결제 금액의 기본값이에요. 영양 합계에는 실제 먹은 전체 양을 입력해 주세요.'}</p>
    {portion?.values && <div className="diary-portion">
      <button className="chip" type="button" onClick={() => { setAmount('1'); setUnit('portion'); }}>
        예상 1인분 적용 · {portion.grams}g
      </button>
      {portion.scope && <p className="muted">계산 범위 · {portion.scope}</p>}
      {portion.componentOnly && <p className="muted">위 음식만 먹은 양을 1인분 단위로 입력하면 영양 합계에 반영돼요.</p>}
      {portion.note && <p className="muted">{portion.note}</p>}
      {preview && <NutritionValues candidate={{
        ...preview, servingSize: unit === 'portion' ? formatAmount.format(Number(amount)) + '인분'
          : formatAmount.format(Number(amount)) + 'g',
      }} />}
    </div>}
    {!custom && unit === 'serving' && amount && <label className="diary-confirm">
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
    key: string; values: Map<string, MealNutrition>; failed: boolean;
  } | null>(null);
  const [retry, setRetry] = useState(0);
  const daily = forDate(entries, date);
  const cost = foodCostByDate(entries);
  const week = weeklyDiary(entries);
  const totalSpent = entries.reduce((sum, entry) => sum + paidAmount(entry), 0);
  const menuCounts = new Map<string, { name: string; count: number }>();
  for (const entry of entries) {
    const key = entry.customName ? customFoodId + ':' + entry.customName : entry.menuId;
    const previous = menuCounts.get(key);
    menuCounts.set(key, { name: diaryFoodName(entry), count: (previous?.count ?? 0) + 1 });
  }
  const mostRecorded = [...menuCounts].sort((first, second) => second[1].count - first[1].count);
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
    Promise.allSettled(ids.split(',').map(async id => [id, await mealNutrition(id, request.signal)] as const))
      .then(results => {
        if (!active) return;
        const values = new Map<string, MealNutrition>();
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
    <header className="diary-heading">
      <h1>식단 리포트</h1>
      <div className="diary-calendar">
        <button className="chip" type="button" aria-label="이전 날짜" onClick={() => stepDate(-1)}>‹</button>
        <input aria-label="기록 날짜" type="date" value={date} onChange={event => changeDate(event.target.value)} />
        <button className="chip" type="button" aria-label="다음 날짜" onClick={() => stepDate(1)}>›</button>
      </div>
    </header>
    <section className="diary-card diary-dashboard" aria-labelledby="diary-dashboard-title">
      <div className="diary-card-head">
        <h2 id="diary-dashboard-title">하루 영양 분석</h2>
        <span className="diary-tag">섭취량 환산 추정</span>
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
      <p className="muted">예상 제공량 영양을 기록한 섭취량에 맞춰 계산해요. 찌개처럼 일부만 확인된 메뉴는 표시된 음식만 반영해요.</p>
      {!pending && daily.length > analysis.counted &&
        <p className="notice">영양정보 미확인 {daily.length - analysis.counted}건은 합계에서 제외했어요.</p>}
      {!pending && approval?.key === ids && approval.failed && <div className="diary-actions">
        <p role="status">일부 영양정보를 불러오지 못했어요.</p>
        <button className="chip" type="button" onClick={() => { setApproval(null); setRetry(value => value + 1); }}>다시 확인</button>
      </div>}
    </section>
    <section className="diary-card diary-cost">
      <h2>전체 식사 기록</h2>
      <dl className="diary-summary">
        <div><dt>누적 식비</dt><dd>{won(totalSpent)}</dd></div>
        <div><dt>기록한 메뉴</dt><dd>{entries.length}건</dd></div>
      </dl>
      {mostRecorded.length > 0 && <details>
        <summary className="sub-link">메뉴별 기록 횟수</summary>
        <ul className="diary-graph">
          {mostRecorded.map(([id, { name, count }]) => <li key={id}>
            <div><span>{name}</span><strong>{count}회</strong></div>
          </li>)}
        </ul>
      </details>}
    </section>
    <section className="diary-card diary-cost">
      <div className="diary-card-head"><h2>이번 주 기록한 식비</h2><strong>{won(week.total)}</strong></div>
      <p className="muted">기록한 끼니 {week.meals}끼 · 월요일부터 일요일까지</p>
      {week.records.length > 0 && <details>
        <summary className="sub-link">날짜별 기록 보기</summary>
        <ul className="diary-graph">
          {week.records.map(entry => <li key={entry.id}>
            <div><span>{entry.date} · {entry.meal} · {diaryFoodName(entry)}</span>
              <strong>{won(paidAmount(entry))}</strong></div>
          </li>)}
        </ul>
      </details>}
    </section>
    <p className="diary-guide">각 식사의 + 버튼으로 먹은 메뉴를 기록해 보세요.</p>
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
          const nutrition = approval?.key === ids ? approval.values.get(entry.menuId) : null;
          const basis = entry.intake?.unit === 'serving' ? nutrition?.original?.servingSize
            : nutrition?.portion.values ? nutrition.portion.grams + 'g' : null;
          return <article className="diary-record" key={entry.id}>
            <div><strong>{diaryFoodName(entry)} × {entry.quantity}</strong>
              <span>{won(paidAmount(entry))}</span></div>
            <p className="muted">섭취량 {entry.intake ? formatAmount.format(entry.intake.amount) + ' '
              + (entry.customName && entry.intake.unit === 'serving' ? '인분' : intakeLabels[entry.intake.unit]) : '미입력'}
              {basis && ' · 영양 기준량 ' + basis}</p>
            {counted && nutrition?.portion.scope && <p className="muted">계산 범위 · {nutrition.portion.scope}</p>}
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
