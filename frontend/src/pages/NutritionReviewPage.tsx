import { useRef, useState, type FormEvent } from 'react';
import { reviewRequest, type ApprovalReplacement, type IngredientPage, type NutritionCandidate, type ReviewStatus, type SearchPage } from '../api/nutrition';
import { NutritionValues } from '../components/NutritionValues';
import { NutritionBatchPanel } from '../components/NutritionBatchPanel';
import { NutritionEstimateEditor } from '../components/NutritionEstimateEditor';
import { CheeseReferenceEditor } from '../components/CheeseReferenceEditor';
import { menus } from '../data/menus';

const ramenIngredients = [['RAMEN', '라면'], ['RICE_CAKE', '떡'], ['DUMPLING', '만두']] as const;

interface ApprovalInput { confirmed: boolean; relationship: string; reason: string }

function ApprovalComparison({ previous, next }: { previous: NutritionCandidate; next: NutritionCandidate }) {
  return <div className="budget-fields">
    {([['변경 전', previous], ['변경 후', next]] as const).map(([label, item]) => (
      <section key={label}>
        <h5>{label} · {item.foodName}</h5>
        <p className="muted">{item.foodCode}</p>
        <NutritionValues candidate={item} />
      </section>
    ))}
  </div>;
}

function ApprovalConfirmation({ candidate, menuName, busy, previous, onSubmit, onCancel }: {
  candidate: NutritionCandidate; menuName: string; busy: boolean;
  previous?: NutritionCandidate | null;
  onSubmit: (input: ApprovalInput) => void; onCancel: () => void;
}) {
  const [confirmed, setConfirmed] = useState(false);
  const [relationship, setRelationship] = useState('');
  const [reason, setReason] = useState('');
  const evidenceRequired = candidate.evidenceRequired || (!!previous && candidate.confirmationRequired);
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!confirmed || (evidenceRequired && (!relationship.trim() || !reason.trim()))) return;
    onSubmit({ confirmed, relationship: relationship.trim(), reason: reason.trim() });
  }
  return <form className="notice review-fields" onSubmit={submit}>
    <h4>{previous ? '승인 변경 확인' : '참고 영양정보 승인 확인'}</h4>
    <p><strong>{menuName}</strong>에 <strong>{candidate.foodName}</strong>의 참고값을 연결합니다.</p>
    {previous && <ApprovalComparison previous={previous} next={candidate} />}
    <p className="muted">학교 음식의 조리법·원재료·제공량과 다를 수 있습니다. 식약처 원본 기준량을 그대로 표시합니다.</p>
    {evidenceRequired && <>
      <label>실제 메뉴와의 관련성
        <textarea className="chip" required maxLength={1000} value={relationship} disabled={busy}
          onChange={event => setRelationship(event.target.value)} />
      </label>
      <label>승인 근거
        <textarea className="chip" required maxLength={1000} value={reason} disabled={busy}
          onChange={event => setReason(event.target.value)} />
      </label>
    </>}
    <label>
      <input type="checkbox" required checked={confirmed} disabled={busy}
        onChange={event => setConfirmed(event.target.checked)} /> 경고를 확인했고 참고값으로 승인합니다.
    </label>
    <div className="review-actions">
      <button className="chip" type="submit" disabled={busy || !confirmed
        || !!evidenceRequired && (!relationship.trim() || !reason.trim())}>{previous ? '승인 변경 확정' : '승인 확정'}</button>
      <button className="chip" type="button" disabled={busy} onClick={onCancel}>취소</button>
    </div>
  </form>;
}

export function NutritionReviewPage() {
  const [menuId, setMenuId] = useState(menus[0].id);
  const [searchTerm, setSearchTerm] = useState(menus[0].name);
  const [token, setToken] = useState('');
  const [pageNo, setPageNo] = useState(1);
  const [candidates, setCandidates] = useState<NutritionCandidate[]>([]);
  const [result, setResult] = useState<SearchPage | null>(null);
  const [ingredientResult, setIngredientResult] = useState<IngredientPage | null>(null);
  const [ingredientSearches, setIngredientSearches] = useState<Record<string, IngredientPage>>({});
  const [message, setMessage] = useState('');
  const [busy, setBusy] = useState(false);
  const [loaded, setLoaded] = useState(false);
  const [selections, setSelections] = useState<Record<string, string>>({});
  const [revision, setRevision] = useState(0);
  const [confirmFoodCode, setConfirmFoodCode] = useState<string | null>(null);
  const [replacementPrevious, setReplacementPrevious] = useState<NutritionCandidate | null>(null);
  const [history, setHistory] = useState<ApprovalReplacement[] | null>(null);
  const approved = candidates.find(candidate => candidate.reviewStatus === 'APPROVED');
  const menuName = menus.find(menu => menu.id === menuId)?.name ?? menuId;
  const candidateSection = useRef<HTMLDivElement>(null);

  async function run(action: () => Promise<void>) {
    setBusy(true);
    setMessage('');
    try { await action(); } catch (error) {
      setMessage(error instanceof Error ? error.message : '요청에 실패했어요.');
    } finally { setBusy(false); }
  }

  function search(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    void run(async () => {
      const params = new URLSearchParams({ pageNo: String(pageNo), term: searchTerm.trim() });
      const found = await reviewRequest<SearchPage>(menuId, token, '/search?' + params, { method: 'POST' });
      setResult(found);
      setCandidates(found.candidates);
      setLoaded(true);
      setRevision(value => value + 1);
    });
  }

  function load(id = menuId) {
    void run(async () => {
      setCandidates(await reviewRequest<NutritionCandidate[]>(id, token));
      setConfirmFoodCode(null);
      setReplacementPrevious(null);
      setHistory(null);
      setResult(null);
      setLoaded(true);
    });
  }

  function decide(foodCode: string, status: ReviewStatus, approval?: ApprovalInput, previousFoodCode?: string) {
    void run(async () => {
      setCandidates(await reviewRequest<NutritionCandidate[]>(menuId, token, previousFoodCode ? '/replacement' : '/decision', {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(previousFoodCode ? { foodCode, previousFoodCode, ...approval }
          : { foodCode, status, ...approval }),
      }));
      setConfirmFoodCode(null);
      setReplacementPrevious(null);
      setHistory(null);
      setMessage(previousFoodCode ? '승인값을 변경하고 이전 값을 이력에 보존했어요.' : { APPROVED: '승인했습니다.', REJECTED: '거절했습니다.',
        PENDING_REVIEW: '거절을 취소했습니다. 다시 검토할 수 있어요.' }[status]);
      setSelections(current => {
        const next = { ...current };
        delete next[menuId];
        return next;
      });
      setRevision(value => value + 1);
    });
  }

  function loadHistory() {
    void run(async () => { setHistory(await reviewRequest<ApprovalReplacement[]>(menuId, token, '/history')); });
  }

  function clearResults() {
    setCandidates([]);
    setResult(null);
    setIngredientResult(null);
    setIngredientSearches({});
    setConfirmFoodCode(null);
    setReplacementPrevious(null);
    setHistory(null);
    setLoaded(false);
    setMessage('');
  }

  function searchIngredient(ingredient: (typeof ramenIngredients)[number][0]) {
    setIngredientResult(null);
    void run(async () => {
      const found = await reviewRequest<IngredientPage>(menuId, token,
        '/ingredients/' + ingredient + '/search', { method: 'POST' });
      setIngredientResult(found);
      setIngredientSearches(current => ({ ...current, [ingredient]: found }));
    });
  }

  function selectMenu(id: string) {
    const menu = menus.find(item => item.id === id);
    if (!menu) return;
    setMenuId(id);
    setSearchTerm(id === 'korean-7' ? '모짜렐라치즈' : menu.name);
    setPageNo(1);
    clearResults();
  }

  return <section className="page">
    <h1>영양성분 검토</h1>
    <form className="budget-form" onSubmit={search}>
      <fieldset disabled={busy} className="review-fields">
        <label>로컬 관리자 토큰
          <input type="password" autoComplete="off" required value={token}
            onChange={event => { setToken(event.target.value); clearResults(); setSelections({}); }} />
        </label>
        <label>학식 메뉴
          <select value={menuId} onChange={event => selectMenu(event.target.value)}>
            {menus.map(menu => <option value={menu.id} key={menu.id}>{menu.category} · {menu.name}</option>)}
          </select>
        </label>
        <label>식약처 검색어
          <input type="text" value={searchTerm} maxLength={100} required
            onChange={event => { setSearchTerm(event.target.value); setPageNo(1); }} />
        </label>
        <label>검색 페이지
          <input required type="number" min="1" step="1" value={pageNo} onChange={event => setPageNo(event.target.valueAsNumber || 1)} />
        </label>
        <div className="review-actions">
          <button className="chip" type="submit" disabled={!searchTerm.trim()}>식약처 후보 검색</button>
          <button className="chip" type="button" disabled={!token} onClick={() => load()}>저장된 후보</button>
        </div>
      </fieldset>
    </form>
    {busy && <p role="status">처리 중이에요.</p>}
    {message && <p className="notice" role="status">{message}</p>}
    {menuId === 'ramen-2' && <section className="notice">
      <h2>떡만두라면 재료별 참고 검색</h2>
      <p className="muted">제품과 실제 중량이 확인될 때까지 아래 값은 재료별 참고 자료로만 표시돼요.</p>
      <div className="review-actions">
        {ramenIngredients.map(([id, label]) => <button key={id} type="button" className="chip"
          disabled={!token || busy} onClick={() => searchIngredient(id)}>{label} 검색</button>)}
      </div>
      {ingredientResult && <div>
        <h3>{ingredientResult.ingredient} 후보 · 검색어 {ingredientResult.searchTerm}</h3>
        {!ingredientResult.candidates.length && <p className="muted">검토할 재료 후보가 없어요.</p>}
        {ingredientResult.candidates.map(candidate => <article key={candidate.foodCode}>
          <h4>{candidate.foodName} · {candidate.foodCode}</h4>
          <NutritionValues candidate={candidate} />
          <p className="muted">{candidate.source}</p>
        </article>)}
      </div>}
    </section>}
    {result && <p className="muted">검색어 {result.searchTerm} · {result.pageNo}페이지 · 후보 {result.returnedCount}건{result.totalCount != null && ' · 식약처 검색 결과 전체 ' + result.totalCount + '건'}</p>}
    {loaded && menuId === 'korean-1' && <aside className="notice">
      <h2>기존 화면의 비빔밥 참고값</h2>
      <p className="muted">검토용 비교 자료 · 공개 승인 기록과 별개</p>
      <p>100g 기준 · 142 kcal · 탄수화물 18.84 g · 단백질 6.86 g · 지방 4.32 g · 나트륨 232 mg</p>
    </aside>}
    <div ref={candidateSection}>
    {loaded && <h2 className="review-heading">저장된 후보 {candidates.length}건</h2>}
    {loaded && <button type="button" className="chip" disabled={busy} onClick={loadHistory}>승인 변경 이력 보기</button>}
    {history && <section className="notice">
      <h3>승인 변경 이력</h3>
      {!history.length && <p className="muted">승인 변경 이력이 없어요.</p>}
      {[...history].reverse().map(item => <article key={item.replacedAt}>
        <p className="muted">{new Date(item.replacedAt).toLocaleString('ko-KR')}</p>
        <ApprovalComparison previous={item.previous} next={item.next} />
        {item.next.approvalEvidence && <p className="muted">승인 근거 · {item.next.approvalEvidence.reason}</p>}
      </article>)}
    </section>}
    {replacementPrevious && <div className="notice">
      <p><strong>{replacementPrevious.foodName}</strong> 대신 적용할 후보를 선택해 주세요. 확정 전까지 현재 승인값이 유지돼요.</p>
      <button type="button" className="chip" disabled={busy}
        onClick={() => { setReplacementPrevious(null); setConfirmFoodCode(null); }}>승인 변경 취소</button>
    </div>}
    {loaded && candidates.length === 0 && <p className="muted">저장된 영양정보 후보가 없어요.</p>}
    {candidates.length > 1 && <details className="notice">
      <summary>후보 영양성분 비교</summary>
      <div className="review-table-wrap">
        <table className="review-table">
          <thead><tr>{['식품코드', '기준량', 'kcal', '탄수화물(g)', '단백질(g)', '지방(g)', '나트륨(mg)']
            .map(label => <th key={label} scope="col">{label}</th>)}</tr></thead>
          <tbody>{candidates.map(candidate => <tr key={candidate.foodCode}>
            <th scope="row">{candidate.foodCode}</th>
            {[candidate.servingSize, candidate.energyKcal, candidate.carbohydrateG, candidate.proteinG,
              candidate.fatG, candidate.sodiumMg].map((value, index) => <td key={index}>{value ?? '정보 없음'}</td>)}
          </tr>)}</tbody>
        </table>
      </div>
    </details>}
    {candidates.map(candidate => <article className="notice" key={candidate.foodCode}>
      <h3>{candidate.foodName}</h3>
      <p className="muted">{candidate.foodCode} · {candidate.exactMatch ? '정확히 일치' : '유사명'} · {candidate.reviewStatus}</p>
      <p className="muted">{candidate.searchTerm ? '식약처 검색어 · ' + candidate.searchTerm : '이전 기록 · 검색어 미기록'}</p>
      {menuId === 'korean-7' && <p className="muted">제조사 · {candidate.provenance?.manufacturer || '정보 없음'} · 출처 · {candidate.source}
        {candidate.provenance?.sourceUrl && <> · <a className="sub-link" href={candidate.provenance.sourceUrl}
          target="_blank" rel="noreferrer">공식 원본 보기</a></>}
      </p>}
      {candidate.unsuitable && <p className="muted"><strong>부적합 후보</strong> · {candidate.suitabilityReason}</p>}
      {candidate.confirmationRequired && !candidate.unsuitable && <p className="muted">
        <strong>주의 필요</strong> · {candidate.compositionWarning ?? '식품명이나 기준량을 확인해 주세요.'}
      </p>}
      <NutritionValues candidate={candidate} />
      {candidate.approvalEvidence && <div className="muted">
        <p>실제 메뉴와의 관련성 · {candidate.approvalEvidence.relationship}</p>
        <p>승인 근거 · {candidate.approvalEvidence.reason}</p>
      </div>}
      <div className="review-actions">
        <label>
          <input type="checkbox" checked={selections[menuId] === candidate.foodCode}
            disabled={busy || candidate.confirmationRequired || !!approved}
            onChange={event => {
              const checked = event.target.checked;
              setSelections(current => {
                const next = { ...current };
                if (checked) next[menuId] = candidate.foodCode;
                else delete next[menuId];
                return next;
              });
            }} /> 일괄 승인에 선택
        </label>
        {candidate.reviewStatus === 'APPROVED' ? <button type="button" className="chip" disabled={busy}
          onClick={() => { setReplacementPrevious(candidate); setConfirmFoodCode(null); }}>승인 변경</button>
          : replacementPrevious ? <button type="button" className="chip" disabled={busy}
            onClick={() => setConfirmFoodCode(candidate.foodCode)}>이 후보로 변경</button>
          : !approved && <button type="button" className="chip" disabled={busy}
            onClick={() => candidate.confirmationRequired ? setConfirmFoodCode(candidate.foodCode)
              : decide(candidate.foodCode, 'APPROVED')}>승인</button>}
        <button type="button" className="chip" disabled={busy || candidate.reviewStatus === 'REJECTED'}
          onClick={() => decide(candidate.foodCode, 'REJECTED')}>거절</button>
        {candidate.reviewStatus === 'REJECTED' && <button type="button" className="chip" disabled={busy}
          onClick={() => decide(candidate.foodCode, 'PENDING_REVIEW')}>거절 취소</button>}
      </div>
      {confirmFoodCode === candidate.foodCode && <ApprovalConfirmation key={candidate.foodCode}
        candidate={candidate} previous={replacementPrevious} menuName={menuName} busy={busy}
        onSubmit={input => decide(candidate.foodCode, 'APPROVED', input, replacementPrevious?.foodCode)}
        onCancel={() => setConfirmFoodCode(null)} />}
    </article>)}
    </div>
    {token && (menuId === 'ramen-2' || menuId === 'chinese-7') &&
      <NutritionEstimateEditor key={menuId} menuId={menuId} token={token} searches={ingredientSearches} sauces={candidates} />}
    {token && menuId === 'korean-7' && <CheeseReferenceEditor token={token} onRegistered={items => {
      setCandidates(items);
      setLoaded(true);
      setRevision(value => value + 1);
    }} />}
    <NutritionBatchPanel token={token} selections={selections} revision={revision}
      onSelectMenu={id => {
        if (busy) return;
        selectMenu(id);
        load(id);
        candidateSection.current?.scrollIntoView({ block: 'start' });
      }}
      onApproved={() => { setSelections({}); if (loaded) load(); }}
      onClear={() => setSelections({})} />
  </section>;
}
