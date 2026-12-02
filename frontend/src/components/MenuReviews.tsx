import { useEffect, useState, type FormEvent } from 'react';
import { badges, communityRequest, type CommunityDetail } from '../api/community';

export function MenuReviews({ menuId, onChange }: { menuId: string; onChange: () => void }) {
  const [detail, setDetail] = useState<CommunityDetail | null>(null);
  const [rating, setRating] = useState('5');
  const [comment, setComment] = useState('');
  const [busy, setBusy] = useState(true);
  const [error, setError] = useState(false);
  const path = '/menus/' + encodeURIComponent(menuId);

  function show(value: CommunityDetail) {
    setDetail(value);
    setRating(String(value.mine?.rating ?? 5));
    setComment(value.mine?.comment ?? '');
  }

  useEffect(() => {
    let active = true;
    communityRequest<CommunityDetail>(path).then(value => { if (active) show(value); })
      .catch(() => { if (active) setError(true); })
      .finally(() => { if (active) setBusy(false); });
    return () => { active = false; };
  }, [path]);

  async function mutate(method: 'PUT' | 'DELETE') {
    setBusy(true);
    setError(false);
    try {
      show(await communityRequest<CommunityDetail>(path + '/review', method,
        method === 'PUT' ? { rating: Number(rating), comment } : undefined));
      onChange();
    } catch { setError(true); }
    finally { setBusy(false); }
  }

  return <section className="notice" aria-label="메뉴 리뷰">
    <h3>메뉴 리뷰</h3>
    {error && <p role="alert">리뷰를 불러오거나 저장하지 못했어요.</p>}
    {busy && <p className="muted" role="status">리뷰 확인 중</p>}
    {detail && <>
      <p>{detail.stats.average === null ? '첫 리뷰를 남겨보세요' :
        '평균 ' + detail.stats.average.toFixed(1) + '점 · 리뷰 ' + detail.stats.reviewCount + '개'}</p>
      <ul>{detail.reviews.map(review => <li className="community-review" key={review.nickname}>
        <strong>{review.nickname}</strong>{' · '}{review.rating}점
        {review.badge && <span className="diary-tag">{badges.find(([id]) => id === review.badge)?.[1]}</span>}
        {review.comment && <p>{review.comment}</p>}
      </li>)}</ul>
      <form className="budget-form" onSubmit={(event: FormEvent<HTMLFormElement>) => {
        event.preventDefault();
        void mutate('PUT');
      }}>
        <fieldset className="review-fields" disabled={busy}>
          <label>별점<select value={rating} onChange={event => setRating(event.target.value)}>
            {[1, 2, 3, 4, 5].map(value => <option key={value} value={value}>{value}점</option>)}
          </select></label>
          <label>한줄평 (선택)<input maxLength={140} value={comment} onChange={event => setComment(event.target.value)} /></label>
          <div className="diary-actions">
            <button type="submit" className="chip">{detail.mine ? '내 리뷰 수정' : '리뷰 남기기'}</button>
            {detail.mine && <button type="button" className="chip" onClick={() => void mutate('DELETE')}>내 리뷰 삭제</button>}
          </div>
        </fieldset>
      </form>
    </>}
  </section>;
}
