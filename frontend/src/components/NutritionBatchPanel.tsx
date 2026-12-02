import { useEffect, useState } from 'react';
import { batchReviewRequest, type ReviewProgress } from '../api/nutrition';
import { won } from './MenuCatalog';

const stateLabel = { UNSEARCHED: '미검색', SEARCHING: '검색 중', COMPLETE: '검색 완료', FAILED: '실패' };
const matchLabel = { EXACT_MATCH: '정확히 일치', SIMILAR_MATCH: '유사명', NO_MATCH: '영양정보 없음', REVIEW_REQUIRED: '검토 필요' };
const foodGroupLabel = { SAUCE: '소스', TOPPING: '토핑', DAIRY_CHEESE: '유제품·치즈 토핑', RICE: '밥', PREPARED_DISH: '완성 음식', SIDE_DISH: '추가 메뉴' };

export function NutritionBatchPanel({ token, selections, revision, onSelectMenu, onApproved, onClear }: {
  token: string;
  selections: Record<string, string>;
  revision: number;
  onSelectMenu: (id: string) => void;
  onApproved: () => void;
  onClear: () => void;
}) {
  const [progress, setProgress] = useState<ReviewProgress | null>(null);
  const [message, setMessage] = useState('');
  const [busy, setBusy] = useState(false);
  const [confirming, setConfirming] = useState(false);
  const [unapprovedOnly, setUnapprovedOnly] = useState(true);
  const unapproved = progress?.rows.filter(row => !row.approvedFoodCode);
  const selectedCount = Object.keys(selections).length;
  const running = progress?.running === true;

  useEffect(() => {
    if (!token || !running) return;
    const controller = new AbortController();
    async function poll() {
      try {
        const result = await batchReviewRequest<ReviewProgress>(token, '', { signal: controller.signal });
        if (!controller.signal.aborted) setProgress(result);
      } catch {
        if (!controller.signal.aborted) {
          setMessage('진행 상태를 확인하지 못했어요. 현황을 다시 불러와 주세요.');
          setProgress(null);
        }
      }
    }
    const timer = window.setTimeout(() => void poll(), 1200);
    return () => { clearTimeout(timer); controller.abort(); };
  }, [token, progress, running]);

  useEffect(() => {
    setProgress(null);
    setConfirming(false);
    setMessage('');
  }, [token]);

  useEffect(() => {
    if (!revision || !token) return;
    const controller = new AbortController();
    void batchReviewRequest<ReviewProgress>(token, '', { signal: controller.signal })
      .then(result => { if (!controller.signal.aborted) setProgress(result); })
      .catch(() => {});
    return () => controller.abort();
  }, [revision, token]);

  async function request(action: 'load' | 'search' | 'unapproved' | 'approve') {
    setBusy(true);
    setMessage('');
    try {
      const selected = Object.entries(selections).map(([menuId, foodCode]) => ({ menuId, foodCode }));
      const result = await batchReviewRequest<ReviewProgress>(token, {
        load: '', search: '/search', unapproved: '/search-unapproved', approve: '/approvals',
      }[action], action === 'search' || action === 'unapproved' ? { method: 'POST' } : action === 'approve' ? {
        method: 'PUT', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ selections: selected }),
      } : {});
      setProgress(result);
      if (action === 'approve') {
        setConfirming(false);
        setMessage(selected.length + '개 메뉴의 선택 후보를 승인했어요.');
        onApproved();
      }
    } catch (error) {
      setMessage(error instanceof Error ? error.message : '요청에 실패했어요.');
    } finally {
      setBusy(false);
    }
  }

  return <section className="menu-group">
    <h2>전체 메뉴 검색 현황</h2>
    <p className="muted">자동 검색은 학교 메뉴명부터 검색하고, 후보가 없으면 대체 검색어의 첫 페이지를 확인해요.</p>
    <a className="sub-link" href="https://various.foodsafetykorea.go.kr/nutrient/general/down/list.do"
      target="_blank" rel="noreferrer">공식 K-FIND 자료 확인</a>
    <div className="review-actions">
      <button className="chip" type="button" disabled={!token || busy} onClick={() => void request('load')}>현황 불러오기</button>
      <button className="chip" type="button" disabled={!token || busy || running}
        onClick={() => void request('search')}>{running ? '전체 검색 중…' : '미검색·실패 메뉴 검색'}</button>
      <button className="chip" type="button" disabled={!token || busy || running}
        onClick={() => void request('unapproved')}>미승인 메뉴 추가 검색</button>
      <button className="chip" type="button" disabled={!token || busy || !selectedCount}
        onClick={() => setConfirming(true)}>선택 {selectedCount}건 일괄 승인</button>
    </div>
    {confirming && selectedCount > 0 && <div className="notice">
      <p>선택한 {selectedCount}개 메뉴의 후보를 승인할까요?</p>
      <ul className="muted">
        {Object.entries(selections).map(([id, code]) => (
          <li key={id}>{progress?.rows.find(row => row.menuId === id)?.name ?? id} · {code}</li>
        ))}
      </ul>
      <div className="review-actions">
        <button className="chip" type="button" disabled={busy} onClick={() => void request('approve')}>선택 후보 승인 확정</button>
        <button className="chip" type="button" disabled={busy} onClick={() => setConfirming(false)}>취소</button>
        <button className="chip" type="button" disabled={busy} onClick={() => { onClear(); setConfirming(false); }}>선택 비우기</button>
      </div>
    </div>}
    {message && <p className="notice" role="status">{message}</p>}
    {progress && <label className="muted">
      <input type="checkbox" checked={unapprovedOnly} onChange={event => setUnapprovedOnly(event.target.checked)} />
      {' '}미승인 메뉴만 보기 ({unapproved?.length ?? 0}개)
    </label>}
    {progress && <div className="review-table-wrap">
      <table className="review-table">
        <thead><tr><th scope="col">메뉴</th><th scope="col">가격</th><th scope="col">검색 상태</th>
          <th scope="col">후보 수</th><th scope="col">승인 여부</th></tr></thead>
        <tbody>{(unapprovedOnly ? unapproved ?? [] : progress.rows).map(row => <tr key={row.menuId}>
          <th scope="row"><button type="button" className="sub-link" onClick={() => onSelectMenu(row.menuId)}>{row.name}</button>
            <div className="muted">{foodGroupLabel[row.foodGroup] ?? (row.extra ? '토핑·추가 메뉴' : '일반 식사')}</div></th>
          <td>{won(row.price)}</td>
          <td>{stateLabel[row.state]}{row.match && <div>{matchLabel[row.match]}</div>}
            {row.searchTerms?.length > 0 && <div className="muted">확인한 검색어 · {row.searchTerms.join(' / ')}</div>}
            {!row.approvedFoodCode && row.targetedTerms?.length > 0 &&
              <div className="muted">추가 검색어 · {row.targetedTerms.join(' / ')}</div>}
            {row.error && <div>{row.error}</div>}</td>
          <td>{row.candidateCount}{row.suitableCount < row.candidateCount && <div>검토 가능 {row.suitableCount}</div>}</td>
          <td>{row.approvedFoodCode ? '승인' : '미승인'}{selections[row.menuId] && <div>일괄 승인에 선택</div>}</td>
        </tr>)}</tbody>
      </table>
    </div>}
  </section>;
}
