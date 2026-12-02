import { useState, type FormEvent } from 'react';
import { reviewRequest, type NutritionCandidate } from '../api/nutrition';
import { cheeseNutrients, cheeseNumber, readCheeseCsv, type CheeseRow } from '../api/cheeseImport';

const fields = [['foodName', '식품명'], ['foodCode', '식품코드'], ['manufacturer', '제조사'],
  ['servingSize', '원본 기준량 (예 100g)']] as const;

export function CheeseReferenceEditor({ token, onRegistered }: {
  token: string; onRegistered: (candidates: NutritionCandidate[]) => void;
}) {
  const [mode, setMode] = useState<'csv' | 'manual'>('csv');
  const [rows, setRows] = useState<CheeseRow[]>([]);
  const [selectedCode, setSelectedCode] = useState('');
  const [values, setValues] = useState<Record<string, string>>({});
  const [source, setSource] = useState('');
  const [sourceUrl, setSourceUrl] = useState('');
  const [verified, setVerified] = useState(false);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState('');
  const selected = rows.find(row => row.foodCode === selectedCode);

  async function loadFile(file?: File) {
    setRows([]);
    setSelectedCode('');
    setVerified(false);
    setMessage('');
    if (!file) return;
    try {
      if (file.size > 75 * 1024 * 1024) throw new Error('75MB 이하의 CSV를 선택해 주세요.');
      const parsed = readCheeseCsv(new TextDecoder('utf-8', { fatal: true }).decode(await file.arrayBuffer()));
      setRows(parsed);
      setMessage(parsed.length ? '등록할 치즈 단품 1건을 선택해 주세요.' : '등록할 수 있는 치즈 단품 행을 찾지 못했어요.');
    } catch (error) {
      setMessage(error instanceof Error ? 'UTF-8 CSV를 확인해 주세요. ' + error.message : '파일을 읽지 못했어요.');
    }
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!verified || busy) return;
    const row = mode === 'csv' ? selected : {
      foodName: values.foodName ?? '', foodCode: values.foodCode ?? '', manufacturer: values.manufacturer ?? '',
      servingSize: values.servingSize ?? '', energyKcal: cheeseNumber(values.energyKcal ?? ''),
      carbohydrateG: cheeseNumber(values.carbohydrateG ?? ''), proteinG: cheeseNumber(values.proteinG ?? ''),
      fatG: cheeseNumber(values.fatG ?? ''), sodiumMg: cheeseNumber(values.sodiumMg ?? ''),
    };
    if (!row) return;
    setBusy(true);
    setMessage('');
    try {
      const candidates = await reviewRequest<NutritionCandidate[]>('korean-7', token, '/official-cheese', {
        method: 'POST', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ verified, rows: [{ ...row, source, sourceUrl }] }),
      });
      onRegistered(candidates);
      setVerified(false);
      setMessage('검토 목록을 갱신했어요. 기존 식품코드와 승인 기록은 그대로 유지돼요.');
    } catch (error) {
      setMessage(error instanceof Error ? error.message : '등록하지 못했어요.');
    } finally { setBusy(false); }
  }

  return <form className="notice review-fields" onSubmit={submit}>
    <h3>공식 치즈 참고 자료 등록</h3>
    <p className="muted">K-FIND 다운로드에서 치즈 단품 행을 확인하세요. Excel 파일은 UTF-8 CSV로 저장한 뒤 가져올 수 있어요.</p>
    <label>등록 방식<select value={mode} onChange={event => { setMode(event.target.value as typeof mode); setVerified(false); }}>
      <option value="csv">공식 CSV에서 선택</option><option value="manual">공식 행 직접 입력</option>
    </select></label>
    {mode === 'csv' ? <>
      <label>공식 CSV<input type="file" accept=".csv,text/csv" disabled={busy}
        onChange={event => void loadFile(event.target.files?.[0])} /></label>
      {rows.length > 0 && <label>등록할 치즈 단품<select required value={selectedCode} onChange={event => {
        setSelectedCode(event.target.value);
        setSource(rows.find(row => row.foodCode === event.target.value)?.source ?? '');
        setVerified(false);
      }}>
        <option value="">후보 선택</option>
        {rows.map(row => <option key={row.foodCode} value={row.foodCode}>{row.foodName} · {row.foodCode}</option>)}
      </select></label>}
      {selected && <div className="muted">
        <p>{selected.foodName} · {selected.manufacturer || '제조사 정보 없음'} · {selected.servingSize}</p>
        {cheeseNutrients.map(([key, label]) => <p key={key}>{label} · {selected[key] ?? '정보 없음'}</p>)}
      </div>}
    </> : <>
      {fields.map(([key, label]) => <label key={key}>{label}
        <input required={key !== 'manufacturer'} value={values[key] ?? ''} onChange={event => {
          setValues(current => ({ ...current, [key]: event.target.value })); setVerified(false);
        }} />
      </label>)}
      {cheeseNutrients.map(([key, label]) => <label key={key}>{label}
        <input type="number" min="0" step="any" value={values[key] ?? ''} onChange={event => {
          setValues(current => ({ ...current, [key]: event.target.value })); setVerified(false);
        }} />
      </label>)}
    </>}
    <label>공식 출처명<input required value={source} onChange={event => { setSource(event.target.value); setVerified(false); }} /></label>
    <label>공식 출처 URL<input type="url" required value={sourceUrl}
      onChange={event => { setSourceUrl(event.target.value); setVerified(false); }} /></label>
    <label><input type="checkbox" required checked={verified} onChange={event => setVerified(event.target.checked)} />
      {' '}공식 원본의 식품코드·기준량·값을 대조했습니다.</label>
    <button className="chip" type="submit" disabled={!token || busy || !verified || mode === 'csv' && !selected}>검토 후보로 등록</button>
    {message && <p role="status">{message}</p>}
  </form>;
}
