import { useEffect, useState } from 'react';
import { badges, communityRequest, type CommunityProfile, type Review } from '../api/community';
import { customFoodId, recordedMeals } from '../data/diary';
import { menus } from '../data/menus';
import type { Menu } from '../types/menu';

export const tasteTags = ['매콤한 맛', '담백한 맛', '국물 선호', '바삭한 식감'];
export const reflectionOptions = [
  ['favorites', '찜한 메뉴'], ['history', '먹어본 메뉴'], ['ratings', '내 별점'],
  ['ingredients', '선호·비선호 재료'], ['excluded', '다시 추천받지 않을 메뉴'], ['tags', '입맛 태그'],
] as const;
type ReflectionKey = 'all' | 'allergies' | (typeof reflectionOptions)[number][0];
export type Taste = {
  excluded: string[]; allergies: string[]; liked: string[]; disliked: string[]; tags: string[];
  reflection: Record<ReflectionKey, boolean>;
};
const defaultReflection: Taste['reflection'] = {
  all: true, allergies: true, favorites: true, history: true, ratings: true, ingredients: true, excluded: true, tags: true,
};
export const emptyTaste: Taste = { excluded: [], allergies: [], liked: [], disliked: [], tags: [], reflection: defaultReflection };

export function normalizeTaste(value: unknown): Taste {
  const saved = value as Partial<Taste> | undefined;
  const list = (items: unknown) => Array.isArray(items)
    ? [...new Set(items.filter((item): item is string => typeof item === 'string')
        .map(item => item.trim()).filter(Boolean))] : [];
  const disliked = list(saved?.disliked);
  const reflection = { ...defaultReflection };
  for (const key of Object.keys(reflection) as ReflectionKey[]) {
    if (typeof saved?.reflection?.[key] === 'boolean') reflection[key] = saved.reflection[key];
  }
  return {
    excluded: list(saved?.excluded), allergies: list(saved?.allergies),
    liked: list(saved?.liked).filter(item => !disliked.includes(item)),
    disliked, tags: list(saved?.tags).filter(tag => tasteTags.includes(tag)), reflection,
  };
}

export function TasteReport({ taste, onSave, favorites, onSelect, onToggle, reviewDialogOpen }: {
  taste: Taste; onSave: (taste: Taste) => void; favorites: readonly string[];
  onSelect: (menu: Menu) => void; onToggle: (id: string) => void;
  reviewDialogOpen: boolean;
}) {
  const [draft, setDraft] = useState({
    allergies: taste.allergies.join(', '), liked: taste.liked.join(', '), disliked: taste.disliked.join(', '),
  });
  const [tags, setTags] = useState(taste.tags);
  const [profile, setProfile] = useState<CommunityProfile | null>(null);
  const [status, setStatus] = useState('');
  const [badgeError, setBadgeError] = useState(false);
  const [badgeBusy, setBadgeBusy] = useState(false);
  const [myReviews, setMyReviews] = useState<Record<string, Review> | null>(null);
  const [reviewError, setReviewError] = useState(false);
  const [ratingsOpen, setRatingsOpen] = useState(false);
  const [history] = useState(() => recordedMeals().filter(entry => entry.menuId !== customFoodId));
  const eaten = menus.filter(menu => history.some(entry => entry.menuId === menu.id));
  const saved = menus.filter(menu => favorites.includes(menu.id));
  const excluded = menus.filter(menu => taste.excluded.includes(menu.id));
  useEffect(() => {
    communityRequest<CommunityProfile>('/profile').then(setProfile).catch(() => setBadgeError(true));
  }, []);

  function loadReviews() {
    setReviewError(false);
    void communityRequest<Record<string, Review>>('/my-reviews').then(setMyReviews).catch(() => setReviewError(true));
  }

  useEffect(() => {
    if (ratingsOpen && !reviewDialogOpen) loadReviews();
  }, [ratingsOpen, reviewDialogOpen]);

  function setReflection(key: ReflectionKey, enabled: boolean) {
    onSave({ ...taste, reflection: { ...taste.reflection, [key]: enabled } });
  }

  return <section className="page preferences-page">
    <h1>내 식사 기록 반영</h1>
    <label className="diary-card mealfit-switch">
      <span><strong>내 식사 기록 반영</strong><small>항목별 설정과 기록은 저장돼요.</small></span>
      <input type="checkbox" role="switch" checked={taste.reflection.all}
        onChange={event => setReflection('all', event.target.checked)} />
    </label>
    <form className="diary-card budget-form" onSubmit={event => {
      event.preventDefault();
      const next = normalizeTaste({ ...taste, allergies: draft.allergies.split(',') });
      onSave(next);
      setDraft(current => ({ ...current, allergies: next.allergies.join(', ') }));
      setStatus('알레르기 설정을 저장했어요.');
    }}>
      <label className="mealfit-switch"><strong>알레르기 제외</strong>
        <input type="checkbox" role="switch" checked={taste.reflection.allergies}
          onChange={event => setReflection('allergies', event.target.checked)} />
      </label>
      <p className="muted">식사 기록 반영과 별도로 적용해요. 알레르기를 설정하면 정보가 없는 메뉴도 제외해요. 배식 전 식당에서 알레르기 정보를 확인해 주세요.</p>
      <label>알레르기 재료 (쉼표로 구분)<input autoFocus={window.location.hash.endsWith('?edit=allergies')} maxLength={300} value={draft.allergies}
        onChange={event => setDraft({ ...draft, allergies: event.target.value })} /></label>
      <button className="chip" type="submit">알레르기 저장</button>
    </form>
    {reflectionOptions.map(([key, label]) => <section className="diary-card" key={key}>
      <label className="mealfit-switch"><strong>{label}</strong>
        <input type="checkbox" role="switch" checked={taste.reflection[key]} disabled={!taste.reflection.all}
          onChange={event => setReflection(key, event.target.checked)} />
      </label>
      {key === 'favorites' && <details><summary>{saved.length}개 · 확인·수정</summary>
        {saved.map(menu => <div className="diary-actions" key={menu.id}>
          <button className="chip" onClick={() => onSelect(menu)}>{menu.name}</button>
          <button className="chip" onClick={() => onToggle(menu.id)}>찜 해제</button>
        </div>)}
      </details>}
      {key === 'history' && <details><summary>{history.length}건 · 확인</summary>
        {eaten.map(menu => <p key={menu.id}>{menu.name} · {history.filter(entry => entry.menuId === menu.id).length}회</p>)}
        <a className="sub-link" href="#diary">식단 리포트에서 기록 수정</a>
      </details>}
      {key === 'ratings' && <details onToggle={event => setRatingsOpen(event.currentTarget.open)}>
        <summary>내 별점 확인·수정</summary>
        {reviewError ? <button className="chip" onClick={loadReviews}>별점 다시 불러오기</button>
          : myReviews ? (menus.filter(menu => myReviews[menu.id]).map(menu => <p key={menu.id}>
            <button className="chip" onClick={() => onSelect(menu)}>{menu.name} · 별점 {myReviews[menu.id].rating}</button>
          </p>)) : <p className="muted">별점을 불러오는 중이에요.</p>}
        {myReviews && !menus.some(menu => myReviews[menu.id]) && <p className="muted">남긴 별점이 없어요.</p>}
      </details>}
      {key === 'excluded' && <details><summary>{excluded.length}개 · 확인·수정</summary>
        {excluded.map(menu => <div className="diary-actions" key={menu.id}>
          <span>{menu.name}</span><button className="chip" onClick={() =>
            onSave({ ...taste, excluded: taste.excluded.filter(id => id !== menu.id) })}>제외 해제</button>
        </div>)}
        <label>제외할 메뉴 추가<select value="" onChange={event => {
          if (event.target.value) onSave({ ...taste, excluded: [...taste.excluded, event.target.value] });
        }}>
          <option value="">메뉴 선택</option>
          {menus.filter(menu => !menu.kind && !taste.excluded.includes(menu.id)).map(menu =>
            <option key={menu.id} value={menu.id}>{menu.name}</option>)}
        </select></label>
      </details>}
      {key === 'ingredients' && <details><summary>선호·비선호 재료 수정</summary>
        <form className="budget-form" onSubmit={event => {
          event.preventDefault();
          const next = normalizeTaste({ ...taste, liked: draft.liked.split(','), disliked: draft.disliked.split(',') });
          onSave(next);
          setDraft(current => ({ ...current, liked: next.liked.join(', '), disliked: next.disliked.join(', ') }));
          setStatus('재료 설정을 저장했어요.');
        }}>
          <p className="muted">쉼표로 구분해 입력해 주세요. 메뉴에서 확인된 재료를 추천에 반영해요.</p>
          {([['liked', '선호 재료'], ['disliked', '비선호 재료']] as const).map(([field, name]) =>
            <label key={field}>{name}<input maxLength={300} value={draft[field]}
              onChange={event => setDraft({ ...draft, [field]: event.target.value })} /></label>)}
          <button className="chip" type="submit">재료 저장</button>
        </form>
      </details>}
      {key === 'tags' && <details><summary>입맛 태그 수정</summary>
        <div className="filters" role="group" aria-label="입맛 태그">
          {tasteTags.map(tag => <button key={tag} className="chip" type="button" aria-pressed={tags.includes(tag)}
            onClick={() => {
              const next = tags.includes(tag) ? tags.filter(item => item !== tag) : [...tags, tag];
              setTags(next);
              onSave({ ...taste, tags: next });
            }}>{tag}</button>)}
        </div>
      </details>}
    </section>)}
    {status && <p role="status">{status}</p>}
    <details className="diary-card">
      <summary>활동 배지</summary>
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
    </details>
  </section>;
}
