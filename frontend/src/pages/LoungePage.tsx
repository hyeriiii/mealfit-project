import { useEffect, useState, type FormEvent } from 'react';
import { ChatError, readChatToken } from '../api/chat';
import { loungeCategories, loungeRequest, type LoungeCategory, type LoungeDetail,
  type LoungeDraft, type LoungeFeed } from '../api/lounge';
import cloud from '../assets/mealfit-cloud.png';

type CategoryFilter = LoungeCategory | '';
const categories = [['', '전체'], ...loungeCategories] as const;
const labels = Object.fromEntries(loungeCategories);
const dateFormat = new Intl.DateTimeFormat('ko-KR', { month: 'numeric', day: 'numeric', hour: 'numeric', minute: '2-digit' });
const blankDraft: LoungeDraft = { category: 'review', title: '', body: '' };

function postLink(id: number) { return '#lounge?post=' + id; }

export function LoungePreview() {
  const [category, setCategory] = useState<CategoryFilter>('');
  return <section className="lounge-preview" aria-labelledby="lounge-heading">
    <div className="lounge-head">
      <h2 id="lounge-heading">학식 라운지</h2>
      <a className="sub-link" href="#lounge">전체보기 <span aria-hidden="true">›</span></a>
    </div>
    <div className="lounge-banner">
      <div><strong>오늘 학식 어땠어요?</strong><p>메뉴 후기부터 학식 소식까지 나눠요.</p></div>
      <img src={cloud} alt="" width={1535} height={1025} loading="lazy" />
    </div>
    <CategoryChips value={category} onChange={setCategory} />
    <PostFeed key={category} category={category} limit={3} />
    <a className="primary lounge-write" href="#lounge?write">학식 이야기 남기기</a>
  </section>;
}

function CategoryChips({ value, onChange }: { value: CategoryFilter; onChange: (value: CategoryFilter) => void }) {
  return <div className="filters lounge-filters" role="group" aria-label="게시글 카테고리">
    {categories.map(([id, label]) => <button key={id} type="button" className="chip"
      aria-pressed={id === value} onClick={() => onChange(id)}>{label}</button>)}
  </div>;
}

function PostFeed({ category, limit }: { category: CategoryFilter; limit: 3 | 15 }) {
  const [feed, setFeed] = useState<LoungeFeed | null>(null);
  const [error, setError] = useState(false);
  const [loadingMore, setLoadingMore] = useState(false);
  const [retry, setRetry] = useState(0);

  function request(before?: number, signal?: AbortSignal) {
    const params = new URLSearchParams({ limit: String(limit) });
    if (category) params.set('category', category);
    if (before !== undefined) params.set('before', String(before));
    return loungeRequest<LoungeFeed>('?' + params, { signal });
  }

  useEffect(() => {
    const controller = new AbortController();
    void request(undefined, controller.signal).then(setFeed)
      .catch(() => { if (!controller.signal.aborted) setError(true); });
    return () => controller.abort();
  }, [retry]);

  async function more() {
    if (loadingMore || feed?.nextBefore == null) return;
    setLoadingMore(true);
    setError(false);
    try {
      const next = await request(feed.nextBefore);
      setFeed({ posts: [...feed.posts, ...next.posts], nextBefore: next.nextBefore });
    } catch { setError(true); }
    finally { setLoadingMore(false); }
  }

  return <div className="lounge-feed">
    {error && <div className="lounge-empty"><p role="alert">게시글을 불러오지 못했어요.</p>
      <button className="chip" type="button" onClick={() => {
        if (feed) void more();
        else { setError(false); setRetry(value => value + 1); }
      }}>다시 시도</button></div>}
    {!feed && !error && <p className="lounge-empty muted" role="status">게시글을 불러오는 중이에요.</p>}
    {feed && (feed.posts.length ? <ul className="lounge-list">
      {feed.posts.map(post => <li key={post.id}>
        <a className="lounge-post-link" href={postLink(post.id)}>
          <span className="lounge-category">{labels[post.category]}</span>
          <strong>{post.title}</strong>
          <p className="lounge-snippet">{post.body}</p>
          <div className="lounge-meta">
            <span>{post.nickname} · <time dateTime={new Date(post.createdAt).toISOString()}>{dateFormat.format(post.createdAt)}</time></span>
            <span>좋아요 {post.likes} · 댓글 {post.comments}</span>
          </div>
        </a>
      </li>)}
    </ul> : <div className="lounge-empty">
      <strong>{category ? '이 카테고리에는 아직 게시글이 없어요.' : '아직 올라온 학식 이야기가 없어요.'}</strong>
      <p className="muted">첫 이야기를 남겨보세요.</p>
    </div>)}
    {limit === 15 && feed?.nextBefore != null && <button className="chip lounge-more" type="button"
      disabled={loadingMore} onClick={() => void more()}>{loadingMore ? '불러오는 중…' : '이전 글 더 보기'}</button>}
  </div>;
}

function readLocation() {
  const params = new URLSearchParams(window.location.hash.split('?')[1] ?? '');
  const id = Number(params.get('post'));
  return { id: Number.isSafeInteger(id) && id > 0 ? id : null, write: params.has('write') };
}

export function LoungePage() {
  const [view, setView] = useState(readLocation);
  const [category, setCategory] = useState<CategoryFilter>('');
  useEffect(() => {
    const change = () => setView(readLocation());
    window.addEventListener('hashchange', change);
    return () => window.removeEventListener('hashchange', change);
  }, []);
  return <section className="page lounge-page">
    <a className="sub-link lounge-back" href={view.write || view.id ? '#lounge' : '#home'}>
      {view.write || view.id ? '‹ 학식 라운지' : '‹ 홈'}
    </a>
    {view.write ? <PostEditor initial={category ? { ...blankDraft, category } : blankDraft}
      onCancel={() => { window.location.hash = 'lounge'; }} /> : view.id ? <PostDetail key={view.id} id={view.id} /> : <>
      <div className="lounge-head">
        <h1>학식 라운지</h1>
        <a className="chip" href="#lounge?write">글쓰기</a>
      </div>
      <CategoryChips value={category} onChange={setCategory} />
      <PostFeed key={category} category={category} limit={15} />
    </>}
  </section>;
}

function LoginNote() {
  return <p className="notice">학식 라운지에서 활동하려면 밀핏 계정으로 로그인해 주세요.{' '}
    <a className="sub-link" href={'#chat?return=' + encodeURIComponent(window.location.hash.slice(1))}>로그인·회원가입</a></p>;
}

function PostEditor({ initial, id, onCancel, onSaved }: {
  initial: LoungeDraft; id?: number; onCancel: () => void; onSaved?: () => void;
}) {
  const [draft, setDraft] = useState(initial);
  const [saving, setSaving] = useState(false);
  const [needsLogin, setNeedsLogin] = useState(!readChatToken());
  const [error, setError] = useState(false);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (saving || !draft.title.trim() || !draft.body.trim()) return;
    setSaving(true);
    setError(false);
    try {
      const result = await loungeRequest<{ id: number } | undefined>(id ? '/' + id : '', {
        method: id ? 'PUT' : 'POST', body: JSON.stringify(draft),
      });
      if (result) window.location.hash = postLink(result.id);
      else onSaved?.();
    } catch (reason) {
      if (reason instanceof ChatError && reason.status === 401) setNeedsLogin(true);
      else setError(true);
    } finally { setSaving(false); }
  }

  return <>
    <h1>{id ? '게시글 수정' : '학식 이야기 남기기'}</h1>
    {needsLogin ? <LoginNote /> : <form className="lounge-form" onSubmit={submit}>
      <fieldset className="review-fields" disabled={saving}>
        <p className="muted">작성자 이름은 익명으로 표시돼요.</p>
        <label>카테고리<select value={draft.category} onChange={event =>
          setDraft({ ...draft, category: event.target.value as LoungeCategory })}>
          {loungeCategories.map(([key, label]) => <option key={key} value={key}>{label}</option>)}
        </select></label>
        <label>제목<input required maxLength={80} value={draft.title}
          onChange={event => setDraft({ ...draft, title: event.target.value })} /></label>
        <label>본문<textarea required maxLength={3000} rows={7} value={draft.body}
          onChange={event => setDraft({ ...draft, body: event.target.value })} /></label>
        {error && <p role="alert">게시글을 저장하지 못했어요. 다시 시도해 주세요.</p>}
        <div className="diary-actions">
          <button type="submit" className="primary" disabled={!draft.title.trim() || !draft.body.trim()}>저장</button>
          <button type="button" className="chip" onClick={onCancel}>취소</button>
        </div>
      </fieldset>
    </form>}
  </>;
}

function PostDetail({ id }: { id: number }) {
  const [detail, setDetail] = useState<LoungeDetail | null>(null);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [needsLogin, setNeedsLogin] = useState(false);
  const [editing, setEditing] = useState(false);
  const [pending, setPending] = useState(false);
  const [comment, setComment] = useState('');
  const [reporting, setReporting] = useState(false);
  const [reason, setReason] = useState('');
  const [retry, setRetry] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    void loungeRequest<LoungeDetail>('/' + id, { signal: controller.signal }).then(setDetail).catch(reason => {
      if (!controller.signal.aborted) setError(reason instanceof ChatError && reason.status === 404
        ? '게시글을 찾을 수 없어요.' : '게시글을 불러오지 못했어요.');
    });
    return () => controller.abort();
  }, [id, retry]);

  async function change(suffix: string, options: RequestInit, done?: () => void) {
    if (pending) return;
    if (!readChatToken()) { setNeedsLogin(true); return; }
    setPending(true);
    setNeedsLogin(false);
    setError('');
    setNotice('');
    try {
      await loungeRequest<void>('/' + id + suffix, options);
      done?.();
      if (options.method !== 'DELETE' && suffix !== '/report') setRetry(value => value + 1);
    } catch (reason) {
      if (reason instanceof ChatError && reason.status === 401) setNeedsLogin(true);
      else setError('요청을 처리하지 못했어요. 다시 시도해 주세요.');
    } finally { setPending(false); }
  }

  if (!detail) return error ? <div className="lounge-empty">
    <p role="alert">{error}</p><button type="button" className="chip" onClick={() => {
      setError(''); setRetry(value => value + 1);
    }}>다시 시도</button>
  </div> : <p className="muted" role="status">게시글을 불러오는 중이에요.</p>;
  const { post, comments } = detail;
  if (editing) return <PostEditor id={id} initial={post} onCancel={() => setEditing(false)}
    onSaved={() => { setEditing(false); setNotice('게시글을 수정했어요.'); setRetry(value => value + 1); }} />;

  return <>
    <article className="lounge-detail">
      <span className="lounge-category">{labels[post.category]}</span>
      <h1>{post.title}</h1>
      <p className="lounge-meta">{post.nickname} · <time dateTime={new Date(post.createdAt).toISOString()}>
        {dateFormat.format(post.createdAt)}</time></p>
      <p className="lounge-body">{post.body}</p>
      <div className="diary-actions">
        <button type="button" className="chip" aria-pressed={post.liked} disabled={pending}
          onClick={() => void change('/like', { method: 'PUT', body: JSON.stringify({ liked: !post.liked }) })}>
          좋아요 {post.likes}</button>
        {post.mine && <>
          <button type="button" className="chip" disabled={pending} onClick={() => setEditing(true)}>수정</button>
          <button type="button" className="chip" disabled={pending} onClick={() => {
            if (window.confirm('이 게시글을 삭제할까요?')) void change('', { method: 'DELETE' }, () => {
              window.location.hash = 'lounge';
            });
          }}>삭제</button>
        </>}
        {!post.mine && <button type="button" className="chip" aria-expanded={reporting} disabled={pending}
          onClick={() => readChatToken() ? setReporting(value => !value) : setNeedsLogin(true)}>신고</button>}
      </div>
      {reporting && <form className="lounge-form lounge-inline-form" onSubmit={event => {
        event.preventDefault();
        if (!reason.trim()) return;
        void change('/report', { method: 'POST', body: JSON.stringify({ reason }) }, () => {
          setReason(''); setReporting(false); setNotice('신고를 접수했어요.');
        });
      }}>
        <label>신고 사유<textarea required maxLength={300} rows={3} value={reason}
          onChange={event => setReason(event.target.value)} /></label>
        <button type="submit" className="chip" disabled={pending || !reason.trim()}>신고 보내기</button>
      </form>}
    </article>
    {needsLogin && <LoginNote />}
    {notice && <p className="muted" role="status">{notice}</p>}
    {error && <p className="form-error" role="alert">{error}</p>}
    <section className="lounge-detail" aria-label="댓글">
      <h2>댓글 {post.comments}</h2>
      {comments.length ? <ul className="lounge-comments">{comments.map(item => <li key={item.id}>
        <div className="lounge-meta"><strong>{item.mine ? '나' : item.author ? '익명 · 글쓴이' : '익명'}</strong>
          <time dateTime={new Date(item.createdAt).toISOString()}>{dateFormat.format(item.createdAt)}</time></div>
        <p className="lounge-body">{item.body}</p>
      </li>)}</ul> : <p className="muted">아직 댓글이 없어요.</p>}
      <form className="lounge-form lounge-inline-form" onSubmit={event => {
        event.preventDefault();
        if (!comment.trim()) return;
        void change('/comments', { method: 'POST', body: JSON.stringify({ body: comment }) }, () => setComment(''));
      }}>
        <label>익명 댓글<textarea required maxLength={500} rows={3} value={comment}
          onChange={event => setComment(event.target.value)} /></label>
        <button type="submit" className="chip" disabled={pending || !comment.trim()}>댓글 남기기</button>
      </form>
    </section>
  </>;
}
