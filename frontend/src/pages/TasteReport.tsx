import { useEffect, useState } from 'react';
import { badges, communityRequest, type CommunityProfile } from '../api/community';
import { menus } from '../data/menus';

export const tasteTags = ['매콤한 맛', '담백한 맛', '국물 선호', '바삭한 식감'];
export type Taste = { excluded: string[]; allergies: string[]; liked: string[]; disliked: string[]; tags: string[] };
export const emptyTaste: Taste = { excluded: [], allergies: [], liked: [], disliked: [], tags: [] };

export function normalizeTaste(value: unknown): Taste {
  const saved = value as Partial<Taste> | undefined;
  const list = (items: unknown) => Array.isArray(items)
    ? [...new Set(items.filter((item): item is string => typeof item === 'string')
        .map(item => item.trim()).filter(Boolean))] : [];
  const disliked = list(saved?.disliked);
  return {
    excluded: list(saved?.excluded), allergies: list(saved?.allergies),
    liked: list(saved?.liked).filter(item => !disliked.includes(item)),
    disliked, tags: list(saved?.tags).filter(tag => tasteTags.includes(tag)),
  };
}

export function TasteReport({ taste, onSave, favorites }: {
  taste: Taste; onSave: (taste: Taste) => void; favorites: readonly string[];
}) {
  const [draft, setDraft] = useState({
    allergies: taste.allergies.join(', '), liked: taste.liked.join(', '), disliked: taste.disliked.join(', '),
  });
  const [tags, setTags] = useState(taste.tags);
  const [profile, setProfile] = useState<CommunityProfile | null>(null);
  const [status, setStatus] = useState('');
  const [badgeError, setBadgeError] = useState(false);
  const [badgeBusy, setBadgeBusy] = useState(false);
  useEffect(() => {
    communityRequest<CommunityProfile>('/profile').then(setProfile).catch(() => setBadgeError(true));
  }, []);

  return <section className="page">
    <h1>미식 리포트</h1>
    <section className="diary-card">
      <h2>활동 배지</h2>
      <p className="muted">{profile?.nickname} · 이 브라우저의 활동을 기준으로 집계해요.</p>
      {badges.map(([id, label, condition]) =>
        <p key={id}>{label} · {condition}{profile && (profile.earned.includes(id) ? ' · 획득' : ' · 미획득')}</p>)}
      {profile && <label>대표 배지 <select value={profile.badge ?? ''} disabled={badgeBusy} onChange={async event => {
        setBadgeBusy(true);
        setBadgeError(false);
        try { setProfile(await communityRequest('/badge', 'PUT', { badge: event.target.value || null })); }
        catch { setBadgeError(true); }
        finally { setBadgeBusy(false); }
      }}>
        <option value="">선택 안 함</option>
        {badges.filter(([id]) => profile.earned.includes(id)).map(([id, label]) => <option key={id} value={id}>{label}</option>)}
      </select></label>}
      {badgeError && <p role="alert">배지 정보를 불러오거나 저장하지 못했어요.</p>}
    </section>
    <section className="notice">
      <h2>찜한 음식</h2>
      <p>{menus.filter(menu => favorites.includes(menu.id)).map(menu => menu.name).join(', ') || '아직 찜한 메뉴가 없어요.'}</p>
      <a className="sub-link" href="#favorites">내 찜 보기</a>
    </section>
    <section className="notice">
      <h2>다시 추천받지 않을 메뉴</h2>
      {menus.filter(menu => taste.excluded.includes(menu.id)).map(menu => <div className="diary-actions" key={menu.id}>
        <span>{menu.name}</span><button className="chip" onClick={() =>
          onSave({ ...taste, excluded: taste.excluded.filter(id => id !== menu.id) })}>제외 해제</button>
      </div>)}
      {!menus.some(menu => taste.excluded.includes(menu.id)) && <p>제외한 메뉴가 없어요.</p>}
    </section>
    <form className="budget-form" onSubmit={event => {
      event.preventDefault();
      const parts = (value: string) => value.split(',');
      const next = normalizeTaste({ ...taste, tags, allergies: parts(draft.allergies),
        liked: parts(draft.liked), disliked: parts(draft.disliked) });
      onSave(next);
      setDraft({ allergies: next.allergies.join(', '), liked: next.liked.join(', '), disliked: next.disliked.join(', ') });
      setStatus('취향을 저장했어요. 중복 재료는 비선호로 처리했어요.');
    }}>
      <fieldset className="review-fields">
        <legend>내 취향</legend>
        <p className="muted">쉼표로 구분해 입력해 주세요. 학교 메뉴에서 확인된 성분만 추천에 사용해요.</p>
        {([['allergies', '알레르기'], ['liked', '선호 재료'], ['disliked', '비선호 재료']] as const).map(([key, label]) =>
          <label key={key}>{label}<input maxLength={300} value={draft[key]}
            onChange={event => setDraft({ ...draft, [key]: event.target.value })} /></label>)}
        <div className="filters" role="group" aria-label="입맛 태그">
          {tasteTags.map(tag => <button key={tag} className="chip" type="button" aria-pressed={tags.includes(tag)}
            onClick={() => setTags(current => current.includes(tag) ? current.filter(item => item !== tag) : [...current, tag])}>{tag}</button>)}
        </div>
        <button className="primary" type="submit">취향 저장</button>
        {status && <p role="status">{status}</p>}
      </fieldset>
    </form>
  </section>;
}
