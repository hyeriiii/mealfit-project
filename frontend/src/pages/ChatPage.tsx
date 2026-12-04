import { useEffect, useRef, useState, type FormEvent } from 'react';
import { ChatError, chatRequest, chatSessionKey, readChatToken, type ChatAccount, type ChatMessage, type ChatSession } from '../api/chat';

const time = new Intl.DateTimeFormat('ko-KR', { month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit' });

export function ChatPage() {
  const [token, setToken] = useState(readChatToken);
  const [account, setAccount] = useState<ChatAccount | null>(null);
  const [checking, setChecking] = useState(!!token);
  const [retry, setRetry] = useState(0);
  const [connectionError, setConnectionError] = useState(false);
  const [registering, setRegistering] = useState(false);
  const [pending, setPending] = useState(false);
  const [error, setError] = useState('');

  function saveSession(session: ChatSession | null) {
    try {
      if (session) sessionStorage.setItem(chatSessionKey, session.token);
      else sessionStorage.removeItem(chatSessionKey);
    } catch {
      // The signed-in session can still work in memory until the page is refreshed.
    }
    setToken(session?.token ?? null);
    setAccount(session?.account ?? null);
    setChecking(false);
  }

  useEffect(() => {
    if (!token || account) return;
    const request = new AbortController();
    setChecking(true);
    setConnectionError(false);
    void chatRequest<ChatAccount>('/sessions/current', { signal: request.signal }, token)
      .then(value => { if (!request.signal.aborted) setAccount(value); })
      .catch(reason => {
        if (request.signal.aborted) return;
        if (reason instanceof ChatError && reason.status === 401) saveSession(null);
        else setConnectionError(true);
      })
      .finally(() => { if (!request.signal.aborted) setChecking(false); });
    return () => request.abort();
  }, [token, retry]);

  async function authenticate(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (pending) return;
    const values = Object.fromEntries(new FormData(event.currentTarget));
    setPending(true);
    setError('');
    try {
      saveSession(await chatRequest<ChatSession>(registering ? '/accounts' : '/sessions', {
        method: 'POST', body: JSON.stringify(values),
      }));
      const destination = new URLSearchParams(window.location.hash.split('?')[1] ?? '').get('return');
      if (destination && /^lounge(?:\?(?:write|post=[1-9]\d*))?$/.test(destination)) {
        window.location.hash = destination;
      }
    } catch (reason) {
      const code = reason instanceof ChatError ? reason.status : 0;
      setError(code === 409 ? '이미 사용 중인 아이디예요.' : code === 401 ? '아이디 또는 비밀번호를 확인해 주세요.'
        : code === 400 ? '입력한 정보를 확인해 주세요.' : code === 429 ? '잠시 뒤에 다시 시도해 주세요.'
        : '서버에 연결하지 못했어요. 다시 시도해 주세요.');
    } finally {
      setPending(false);
    }
  }

  if (token && account) return <ChatRoom token={token} account={account} onSignOut={() => saveSession(null)} />;

  return <section className="page chat-page">
    <h1>채팅</h1>
    {checking ? <p role="status">로그인 확인 중…</p> : connectionError ?
      <div className="notice">
        <p role="alert">로그인 상태를 확인하지 못했어요.</p>
        <button className="chip" type="button" onClick={() => setRetry(value => value + 1)}>다시 연결</button>
      </div> :
      <form className="diary-card budget-form chat-auth" onSubmit={authenticate}>
        <h2>{registering ? '계정 만들기' : '로그인'}</h2>
        <fieldset className="review-fields" disabled={pending}>
          <label>아이디<input name="username" required minLength={3} maxLength={24} pattern="[a-zA-Z0-9_]+"
            autoComplete="username" autoCapitalize="none" spellCheck={false} /></label>
          {registering && <label>채팅 닉네임<input name="displayName" required maxLength={24} autoComplete="nickname" /></label>}
          <label>비밀번호<input name="password" type="password" required minLength={8} maxLength={128}
            autoComplete={registering ? 'new-password' : 'current-password'} /></label>
          {registering && <p className="muted">아이디는 영문·숫자·밑줄 3~24자, 비밀번호는 8자 이상으로 입력해 주세요.</p>}
          {error && <p role="alert" className="form-error">{error}</p>}
          <button className="primary" type="submit">{registering ? '가입하기' : '로그인'}</button>
          <button className="chip" type="button" onClick={() => { setRegistering(value => !value); setError(''); }}>
            {registering ? '로그인으로 돌아가기' : '회원가입'}
          </button>
        </fieldset>
      </form>}
  </section>;
}

function ChatRoom({ token, account, onSignOut }: {
  token: string; account: ChatAccount; onSignOut: () => void;
}) {
  const [messages, setMessages] = useState<ChatMessage[] | null>(null);
  const [text, setText] = useState('');
  const [error, setError] = useState('');
  const [syncError, setSyncError] = useState(false);
  const [pending, setPending] = useState(false);
  const list = useRef<HTMLOListElement>(null);
  const follow = useRef(true);
  const outgoing = useRef<{ text: string; clientId: string } | null>(null);

  function merge(incoming: ChatMessage[]) {
    setMessages(previous => {
      const byId = new Map((previous ?? []).map(message => [message.id, message]));
      incoming.forEach(message => byId.set(message.id, message));
      return [...byId.values()].sort((a, b) => a.id - b.id).slice(-100);
    });
  }

  useEffect(() => {
    const request = new AbortController();
    let timer: number;
    async function poll() {
      try {
        const result = await chatRequest<ChatMessage[]>('/chat/messages', { signal: request.signal }, token);
        if (!request.signal.aborted) { merge(result); setSyncError(false); }
      } catch (reason) {
        if (request.signal.aborted) return;
        if (reason instanceof ChatError && reason.status === 401) {
          onSignOut();
          return;
        }
        setSyncError(true);
      }
      if (!request.signal.aborted) timer = window.setTimeout(poll, 2000);
    }
    void poll();
    return () => { request.abort(); window.clearTimeout(timer); };
  }, [token]);

  useEffect(() => {
    if (follow.current && list.current) list.current.scrollTop = list.current.scrollHeight;
  }, [messages]);

  async function send(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (pending || !text.trim()) return;
    setPending(true);
    setError('');
    try {
      const value = text.trim();
      if (outgoing.current?.text !== value) {
        const clientId = Array.from(crypto.getRandomValues(new Uint8Array(16)),
          byte => byte.toString(16).padStart(2, '0')).join('');
        outgoing.current = { text: value, clientId };
      }
      const message = await chatRequest<ChatMessage>('/chat/messages', {
        method: 'POST', body: JSON.stringify(outgoing.current),
      }, token);
      follow.current = true;
      merge([message]);
      outgoing.current = null;
      setText('');
    } catch (reason) {
      if (reason instanceof ChatError && reason.status === 401) onSignOut();
      else setError('메시지를 보내지 못했어요. 다시 시도해 주세요.');
    } finally {
      setPending(false);
    }
  }

  async function logout() {
    setError('');
    try {
      await chatRequest<void>('/sessions/current', { method: 'DELETE' }, token);
      onSignOut();
    } catch (reason) {
      if (reason instanceof ChatError && reason.status === 401) onSignOut();
      else setError('로그아웃하지 못했어요. 다시 시도해 주세요.');
    }
  }

  return <section className="page chat-page">
    <div className="diary-card-head">
      <div><h1>공용 채팅방</h1><p className="muted">{account.displayName} 님으로 로그인 중</p></div>
      <button type="button" className="chip" onClick={() => void logout()}>로그아웃</button>
    </div>
    <p className="muted">메시지는 채팅방에 로그인한 모든 사람에게 보여요.</p>
    {syncError && <p className="notice" role="status">연결을 복구하는 중이에요.</p>}
    <ol className="chat-messages diary-card" ref={list} aria-label="최근 메시지" onScroll={event => {
      const element = event.currentTarget;
      follow.current = element.scrollHeight - element.scrollTop - element.clientHeight < 32;
    }}>
      {messages?.length ? messages.map(message => <li key={message.id} className={message.authorId === account.id ? 'own-message' : ''}>
        <div className="chat-message-meta">
          <strong>{message.authorId === account.id ? '나' : message.displayName}</strong>
          <time dateTime={new Date(message.sentAt).toISOString()}>{time.format(message.sentAt)}</time>
        </div>
        <p>{message.text}</p>
      </li>) : <li className="muted">{messages ? '첫 메시지를 보내 보세요.' : '메시지를 불러오는 중이에요.'}</li>}
    </ol>
    <form className="chat-compose" onSubmit={send}>
      <textarea aria-label="메시지" placeholder="메시지 입력" rows={2} maxLength={500} value={text}
        disabled={pending} onChange={event => setText(event.target.value)} />
      <button className="primary" type="submit" disabled={pending || !text.trim()}>보내기</button>
    </form>
    {error && <p role="alert" className="form-error">{error}</p>}
  </section>;
}
